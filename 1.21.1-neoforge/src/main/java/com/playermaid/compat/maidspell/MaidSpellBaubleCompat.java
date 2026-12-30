package com.playermaid.compat.maidspell;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.compat.curios.CuriosCompat;
import com.github.yimeng261.maidspell.compat.curios.DreamCrystalCurios;
import com.github.yimeng261.maidspell.dimension.TheRetreatDimension;
import com.github.yimeng261.maidspell.effect.MaidSpellEffects;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.item.bauble.dreamCatCrystal.DreamCatCrystalBauble;
import com.github.yimeng261.maidspell.item.bauble.transmogNecklace.TransmogNecklace;
import com.github.yimeng261.maidspell.utils.IdMatcher;
import com.playermaid.PlayerMaidMod;
import com.playermaid.attachment.MaidBaubleData;
import com.playermaid.attachment.MaidRelationData;
import com.playermaid.attachment.ModAttachments;
import com.playermaid.client.MaidSpellClientCache;
import com.playermaid.diary.DiaryManager;
import com.playermaid.event.PlayerMaidEvents;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.network.SyncMaidSpellStatePayload;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.task.PlayerMaidTask;
import com.playermaid.task.PlayerMaidTaskExecutor;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Adapts all 18 (14 core + 4 special) Touhou Little Maid: Spell baubles for contracted player maids.
 * Loaded ONLY when {@link MaidSpellCompat#isLoaded()} is {@code true}.
 */
public final class MaidSpellBaubleCompat {

    private static final ResourceLocation ROCK_CRYSTAL_MOD_ID =
            ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "maidspell_rock_crystal_kb");
    private static final ResourceLocation DREAM_CAT_HP_MOD_ID =
            ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "maidspell_dream_cat_max_hp");
    private static final ResourceLocation DREAM_CAT_ATTACK_SPEED_MOD_ID =
            ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "maidspell_dream_cat_attack_speed");
    private static final ResourceLocation DREAM_CAT_NEARBY_DAMAGE_MOD_ID =
            ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "maidspell_dream_cat_nearby_dmg");

    private static final ResourceLocation IRONS_THUNDERSTORM_ID =
            ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "thunderstorm");
    private static final ResourceLocation IRONS_FORTIFY_ID =
            ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "fortify");

    private static final double FOX_LEAF_SHARE_RANGE = 16.0D;
    private static final double FOX_LEAF_SHARE_RANGE_SQR = FOX_LEAF_SHARE_RANGE * FOX_LEAF_SHARE_RANGE;

    private static final double ROCK_CRYSTAL_KB_BONUS = 0.6D;
    private static final float BLEEDING_HEART_LIFESTEAL = 0.15F;
    private static final float SPRING_RING_MAX_BONUS = 0.50F;
    private static final long SOUL_BOOK_IMMUNITY_TICKS = 10L; // 0.5s
    private static final float SOUL_BOOK_MAX_DAMAGE_RATIO = 0.20F;
    private static final long CERCIS_INTERVAL_TICKS = 100L;
    private static final int CERCIS_HIT_THRESHOLD = 3;
    private static final double STARANCHOR_STUN_RADIUS = 3.0D;
    private static final int STARANCHOR_STUN_TICKS = 120; // 6s

    private static final float FLOW_CORE_HEAL_RATIO = 0.15F;
    private static final float FLOW_CORE_DAMAGE_MULT = 0.85F;

    private static final float DREAM_CAT_DAMAGE_MULT = 0.70F;
    private static final float DREAM_CAT_DAMAGE_CAP = 40.0F;
    private static final double DREAM_CAT_SPLASH_RADIUS = 5.0D;
    private static final float DREAM_CAT_SPLASH_RATIO = 0.10F;
    private static final long DREAM_CAT_REVIVE_WINDOW_TICKS = 2400L; // 120s
    private static final long DREAM_CAT_REVIVE_INVULN_TICKS = 300L;  // 15s
    private static final double DREAM_CAT_AURA_RANGE = 20.0D;
    private static final double DREAM_CAT_AURA_RANGE_SQR = DREAM_CAT_AURA_RANGE * DREAM_CAT_AURA_RANGE;
    private static final long DREAM_CAT_AURA_DURATION_TICKS = 40L;   // 2s
    private static final long DREAM_CAT_RETREAT_EXIT_GRACE_TICKS = 40L; // 2s

    private static final List<Holder<MobEffect>> POSITIVE_EFFECT_POOL = List.of(
            MobEffects.MOVEMENT_SPEED,
            MobEffects.DAMAGE_BOOST,
            MobEffects.REGENERATION,
            MobEffects.DAMAGE_RESISTANCE,
            MobEffects.DIG_SPEED,
            MobEffects.SATURATION,
            MobEffects.ABSORPTION,
            MobEffects.FIRE_RESISTANCE,
            MobEffects.JUMP,
            MobEffects.LUCK
    );

    /**
     * Re-entrancy lock preventing infinite recursion on reflected/shared/bonus true damage.
     */
    private static final ThreadLocal<Boolean> IN_BAUBLE_DAMAGE = ThreadLocal.withInitial(() -> Boolean.FALSE);

    /**
     * Re-entrancy lock preventing recursive duration extension inside Hairpin's MobEffectEvent.Added.
     */
    private static final ThreadLocal<Boolean> IN_HAIRPIN_EFFECT = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static final class CercisCounter {
        int hits;
        long lastTriggerTick;
    }

    private record SyncedStateKey(int haloStyle, boolean waterWalk, boolean lavaWalk) {
    }

    private record IronsAttributeEntry(Holder<Attribute> attribute, ResourceLocation modifierId) {
    }

    private record FallbackMaidBoost(WeakReference<EntityMaid> maidRef, long expireAt) {
    }

    private static final Map<UUID, CercisCounter> CERCIS_STATE = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> SOUL_BOOK_LAST_HURT = new ConcurrentHashMap<>();
    private static final Map<UUID, Float> WOUND_RIME_CAPS = new ConcurrentHashMap<>();
    private static final Map<UUID, Deque<Long>> DREAM_CAT_REVIVES = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> DREAM_CAT_INVULN_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, SyncedStateKey> LAST_SYNCED_STATE = new ConcurrentHashMap<>();
    private static final Set<UUID> DREAM_CAT_CURIOS_ACTIVE = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Long> DREAM_CAT_NEARBY_PLAYER_BOOST = new ConcurrentHashMap<>();
    private static final Map<UUID, FallbackMaidBoost> DREAM_CAT_FALLBACK_ENTITY_BOOST = new ConcurrentHashMap<>();

    @Nullable
    private static volatile List<Holder<MobEffect>> cachedDreamCatBeneficialEffects;
    @Nullable
    private static volatile List<IronsAttributeEntry> cachedIronsAttributes;
    private static volatile boolean maidBoostMethodResolved = false;
    @Nullable
    private static volatile Method maidBoostMethod;

    private static boolean eventsRegistered = false;

    private MaidSpellBaubleCompat() {
    }

    static void registerEvents() {
        if (eventsRegistered) {
            return;
        }
        eventsRegistered = true;
        NeoForge.EVENT_BUS.register(new BaubleEventHandler());
    }

    static boolean hasEnderPocket(Player maid) {
        return maid != null
                && MaidRelationManager.getRelation(maid).hasMaster()
                && hasBauble(maid, MaidSpellItems.ENDER_POCKET.get());
    }

    static boolean canRemoteOpenInventory(Player viewer, Player maid) {
        return viewer != null
                && maid != null
                && !viewer.getUUID().equals(maid.getUUID())
                && maid.isAlive()
                && MaidRelationManager.isSuperiorMaster(viewer, maid)
                && hasBauble(maid, MaidSpellItems.ENDER_POCKET.get());
    }

    /**
     * Computes live Dream Cat Crystal HUD telemetry (equipped state, current revive chance %,
     * remaining post-revive invulnerability seconds, and seconds until oldest decay entry expires).
     */
    static MaidSpellCompat.DreamCatHudStatus getDreamCatHudStatus(ServerPlayer maid) {
        if (!isContractedMaidIgnoringHealth(maid) || !hasBauble(maid, MaidSpellItems.DREAM_CAT_CRYSTAL.get())) {
            return MaidSpellCompat.DreamCatHudStatus.UNEQUIPPED;
        }
        long owNow = overworldGameTime(maid);
        Deque<Long> history = DREAM_CAT_REVIVES.get(maid.getUUID());
        int recentCount = 0;
        int recoverSeconds = 0;
        if (history != null) {
            synchronized (history) {
                pruneReviveHistory(history, owNow);
                recentCount = history.size();
                if (!history.isEmpty() && recentCount > 0) {
                    long oldest = history.peekFirst();
                    long remainingTicks = Math.max(0L, DREAM_CAT_REVIVE_WINDOW_TICKS - (owNow - oldest));
                    recoverSeconds = (int) Math.ceil(remainingTicks / 20.0D);
                }
            }
        }
        int chancePercent = Math.max(0, 100 - recentCount * 10);
        if (chancePercent >= 100) {
            recoverSeconds = 0;
        }
        int invulnSeconds = 0;
        Long invulnUntil = DREAM_CAT_INVULN_UNTIL.get(maid.getUUID());
        if (invulnUntil != null) {
            if (owNow < invulnUntil) {
                invulnSeconds = (int) Math.ceil((invulnUntil - owNow) / 20.0D);
            } else {
                DREAM_CAT_INVULN_UNTIL.remove(maid.getUUID(), invulnUntil);
            }
        }
        return new MaidSpellCompat.DreamCatHudStatus(true, chancePercent, invulnSeconds, recoverSeconds);
    }

    private static long overworldGameTime(ServerPlayer player) {
        return player.server.overworld().getGameTime();
    }

    private static void pruneReviveHistory(Deque<Long> history, long owNow) {
        while (!history.isEmpty() && owNow - history.peekFirst() >= DREAM_CAT_REVIVE_WINDOW_TICKS) {
            history.pollFirst();
        }
    }

    private static boolean isVoidDamage(DamageSource source) {
        return source.is(DamageTypes.FELL_OUT_OF_WORLD)
                || (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && (source.getMsgId().contains("outOfWorld") || source.getMsgId().contains("void")));
    }

    private static void rescueFromVoid(ServerPlayer maid) {
        maid.stopRiding();
        ServerPlayer master = getOnlineMaster(maid);
        if (master != null && master != maid && master.isAlive() && master.level() == maid.level()
                && master.getY() >= master.serverLevel().getMinBuildHeight()) {
            maid.teleportTo(
                    master.serverLevel(),
                    master.getX(),
                    master.getY(),
                    master.getZ(),
                    Set.of(),
                    maid.getYRot(),
                    maid.getXRot()
            );
        } else {
            BlockPos respawnPos = maid.getRespawnPosition();
            ServerLevel respawnLevel = maid.server.getLevel(maid.getRespawnDimension());
            if (respawnPos != null && respawnLevel != null) {
                maid.teleportTo(
                        respawnLevel,
                        respawnPos.getX() + 0.5D,
                        respawnPos.getY() + 1.0D,
                        respawnPos.getZ() + 0.5D,
                        Set.of(),
                        maid.getYRot(),
                        maid.getXRot()
                );
            } else {
                ServerLevel targetLevel = maid.serverLevel();
                BlockPos spawn = targetLevel.getSharedSpawnPos();
                int surfaceY = targetLevel.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn.getX(), spawn.getZ());
                int safeY = Math.max(targetLevel.getMinBuildHeight() + 64, surfaceY);
                maid.teleportTo(
                        targetLevel,
                        spawn.getX() + 0.5D,
                        safeY + 1.0D,
                        spawn.getZ() + 0.5D,
                        Set.of(),
                        maid.getYRot(),
                        maid.getXRot()
                );
            }
        }
        maid.setDeltaMovement(Vec3.ZERO);
        maid.hurtMarked = true;
        maid.resetFallDistance();
    }

    /**
     * Hooked from {@link PlayerMaidTaskExecutor}'s FEED task when a player maid feeds her master.
     * Implements Bauble #13: Fragrant Ingenuity (with Dream Cat Crystal synergy).
     */
    static void onMaidFeedMaster(ServerPlayer maid, ServerPlayer master) {
        if (!isActiveMaid(maid) || !master.isAlive()) {
            return;
        }
        if (!hasBauble(maid, MaidSpellItems.FRAGRANT_INGENUITY.get())) {
            return;
        }
        boolean hasDreamCat = hasBauble(maid, MaidSpellItems.DREAM_CAT_CRYSTAL.get());
        RandomSource random = maid.getRandom();

        if (hasDreamCat) {
            List<Holder<MobEffect>> chosen = pickDistinctEffects(random, 2);
            for (Holder<MobEffect> effect : chosen) {
                int amplifier = 1 + random.nextInt(4); // Level II ~ V (amplifier 1..4)
                master.addEffect(new MobEffectInstance(effect, 2400, amplifier)); // 120s
            }
        } else {
            List<Holder<MobEffect>> chosen = pickDistinctEffects(random, 1);
            for (Holder<MobEffect> effect : chosen) {
                master.addEffect(new MobEffectInstance(effect, 600, 0)); // 30s
            }
        }

        int fragrantBonus = getFragrantFavorabilityGain();
        if (fragrantBonus > 0) {
            FavorabilityManager.applyFragrantBonus(maid, fragrantBonus);
        }
    }

    private static int getFragrantFavorabilityGain() {
        try {
            return Config.fragrantIngenuityFavorabilityGain;
        } catch (Throwable ignored) {
            return 2;
        }
    }

    static void onRelationCleared(ServerPlayer maid) {
        removeTransientAttributes(maid);
        updateDreamCatCuriosSlots(maid, false, false);
        clearForPlayer(maid.getUUID());
        syncStateForPlayer(maid, true);
    }

    static void clearForPlayer(UUID uuid) {
        CERCIS_STATE.remove(uuid);
        SOUL_BOOK_LAST_HURT.remove(uuid);
        DREAM_CAT_REVIVES.remove(uuid);
        DREAM_CAT_INVULN_UNTIL.remove(uuid);
        LAST_SYNCED_STATE.remove(uuid);
        DREAM_CAT_CURIOS_ACTIVE.remove(uuid);
        DREAM_CAT_NEARBY_PLAYER_BOOST.remove(uuid);
    }

    static void clearAll() {
        CERCIS_STATE.clear();
        SOUL_BOOK_LAST_HURT.clear();
        WOUND_RIME_CAPS.clear();
        DREAM_CAT_REVIVES.clear();
        DREAM_CAT_INVULN_UNTIL.clear();
        LAST_SYNCED_STATE.clear();
        DREAM_CAT_CURIOS_ACTIVE.clear();
        DREAM_CAT_NEARBY_PLAYER_BOOST.clear();
        DREAM_CAT_FALLBACK_ENTITY_BOOST.clear();
        cachedDreamCatBeneficialEffects = null;
        cachedIronsAttributes = null;
    }

    static void syncStateForPlayer(ServerPlayer player, boolean force) {
        SyncedStateKey current = computeSyncedState(player);
        SyncedStateKey prev = LAST_SYNCED_STATE.get(player.getUUID());
        if (!force && current.equals(prev)) {
            return;
        }
        LAST_SYNCED_STATE.put(player.getUUID(), current);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                player,
                new SyncMaidSpellStatePayload(
                        player.getId(),
                        current.haloStyle(),
                        current.waterWalk(),
                        current.lavaWalk()
                )
        );
    }

    static void syncStateToViewer(ServerPlayer target, ServerPlayer viewer) {
        SyncedStateKey current = computeSyncedState(target);
        PacketDistributor.sendToPlayer(
                viewer,
                new SyncMaidSpellStatePayload(
                        target.getId(),
                        current.haloStyle(),
                        current.waterWalk(),
                        current.lavaWalk()
                )
        );
    }

    private static SyncedStateKey computeSyncedState(ServerPlayer player) {
        int haloStyle = resolveHaloStyle(player);
        boolean waterWalk = hasEffectiveFoxLeaf(player, MaidSpellItems.FLOATING_FOX_LEAF.get());
        boolean lavaWalk = hasEffectiveFoxLeaf(player, MaidSpellItems.MOLTEN_FOX_LEAF.get());
        return new SyncedStateKey(haloStyle, waterWalk, lavaWalk);
    }

    private static int resolveHaloStyle(Player player) {
        MaidRelationData relation = MaidRelationManager.getRelation(player);
        if (!relation.hasMaster()) {
            return -1;
        }
        // Priority: Dream Cat Crystal > Transmog Necklace
        if (hasBauble(player, MaidSpellItems.DREAM_CAT_CRYSTAL.get())) {
            return MaidSpellClientCache.DREAM_HALO_OFFSET + resolveDreamHaloIndex(relation.task());
        }
        ItemStack stack = findBauble(player, MaidSpellItems.TRANSMOG_NECKLACE.get());
        if (stack.isEmpty()) {
            return -1;
        }
        return TransmogNecklace.getSelectedStyle(stack).getSerializedIndex();
    }

    private static int resolveDreamHaloIndex(PlayerMaidTask task) {
        if (task == PlayerMaidTask.ATTACK) {
            return 1;
        }
        if (task == PlayerMaidTask.BOW_ATTACK
                || task == PlayerMaidTask.CROSSBOW_ATTACK
                || task == PlayerMaidTask.DANMAKU_ATTACK
                || task == PlayerMaidTask.TRIDENT_ATTACK
                || task == PlayerMaidTask.GUN_ATTACK) {
            return 2;
        }
        return 0;
    }

    /**
     * Returns true if {@code player} is either an active maid wearing {@code leafItem},
     * or a master within 16 blocks (same dimension) of an owned player maid wearing {@code leafItem}.
     */
    private static boolean hasEffectiveFoxLeaf(ServerPlayer player, Item leafItem) {
        if (!player.isAlive() || player.isSpectator()) {
            return false;
        }
        if (isActiveMaid(player) && hasBauble(player, leafItem)) {
            return true;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (other == player || !other.isAlive() || other.isSpectator()) {
                continue;
            }
            if (other.level() != player.level()) {
                continue;
            }
            if (other.distanceToSqr(player) > FOX_LEAF_SHARE_RANGE_SQR) {
                continue;
            }
            if (MaidRelationManager.getRelation(other).isMaster(player) && hasBauble(other, leafItem)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Smooth fluid surface support shared between server and client ticks (Baubles #10 & #11).
     */
    static void applyFluidSurfaceWalk(Player player, TagKey<Fluid> fluidTag) {
        if (!player.isAlive() || player.isSpectator() || player.isShiftKeyDown()) {
            return;
        }
        Level level = player.level();
        BlockPos feetPos = player.blockPosition();
        FluidState aboveFluid = level.getFluidState(feetPos.above());
        if (aboveFluid.is(fluidTag)) {
            return; // Fully submerged; let normal swimming/diving work
        }

        FluidState feetFluid = level.getFluidState(feetPos);
        BlockPos belowPos = BlockPos.containing(player.getX(), player.getY() - 0.12D, player.getZ());
        FluidState belowFluid = level.getFluidState(belowPos);

        double surfaceY;
        if (feetFluid.is(fluidTag)) {
            surfaceY = feetPos.getY() + feetFluid.getHeight(level, feetPos);
        } else if (belowFluid.is(fluidTag)) {
            surfaceY = belowPos.getY() + belowFluid.getHeight(level, belowPos);
        } else {
            return;
        }

        double y = player.getY();
        if (y >= surfaceY - 0.45D && y <= surfaceY + 0.25D) {
            Vec3 vel = player.getDeltaMovement();
            if (vel.y < 0.0D) {
                player.setDeltaMovement(vel.x, 0.0D, vel.z);
            }
            if (y < surfaceY - 0.02D) {
                player.setPos(player.getX(), surfaceY, player.getZ());
            }
            player.setOnGround(true);
            player.resetFallDistance();
        }
    }

    private static void updateTransientAttributes(ServerPlayer player, boolean activeMaid) {
        // Bauble #4: Rock Crystal (+0.6 Knockback Resistance)
        AttributeInstance kbAttr = player.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kbAttr != null) {
            boolean wantKb = activeMaid && hasBauble(player, MaidSpellItems.ROCK_CRYSTAL.get());
            boolean hasKb = kbAttr.hasModifier(ROCK_CRYSTAL_MOD_ID);
            if (wantKb && !hasKb) {
                kbAttr.addTransientModifier(new AttributeModifier(
                        ROCK_CRYSTAL_MOD_ID,
                        ROCK_CRYSTAL_KB_BONUS,
                        AttributeModifier.Operation.ADD_VALUE
                ));
            } else if (!wantKb && hasKb) {
                kbAttr.removeModifier(ROCK_CRYSTAL_MOD_ID);
            }
        }

        boolean wantDreamCat = activeMaid && hasBauble(player, MaidSpellItems.DREAM_CAT_CRYSTAL.get());

        // Bauble #17: Dream Cat Crystal (+50% Max Health, permanent so health persists across relog)
        AttributeInstance hpAttr = player.getAttribute(Attributes.MAX_HEALTH);
        if (hpAttr != null) {
            boolean hasHp = hpAttr.hasModifier(DREAM_CAT_HP_MOD_ID);
            if (wantDreamCat && !hasHp) {
                hpAttr.addPermanentModifier(new AttributeModifier(
                        DREAM_CAT_HP_MOD_ID,
                        0.5D,
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
                ));
            } else if (!wantDreamCat && hasHp) {
                hpAttr.removeModifier(DREAM_CAT_HP_MOD_ID);
                if (player.getHealth() > player.getMaxHealth()) {
                    player.setHealth(player.getMaxHealth());
                }
            }
        }

        // Bauble #17: Dream Cat Crystal (+100% Attack Speed)
        AttributeInstance atkSpeedAttr = player.getAttribute(Attributes.ATTACK_SPEED);
        if (atkSpeedAttr != null) {
            boolean hasAtkSpeed = atkSpeedAttr.hasModifier(DREAM_CAT_ATTACK_SPEED_MOD_ID);
            if (wantDreamCat && !hasAtkSpeed) {
                atkSpeedAttr.addTransientModifier(new AttributeModifier(
                        DREAM_CAT_ATTACK_SPEED_MOD_ID,
                        1.0D,
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
                ));
            } else if (!wantDreamCat && hasAtkSpeed) {
                atkSpeedAttr.removeModifier(DREAM_CAT_ATTACK_SPEED_MOD_ID);
            }
        }

        // Bauble #17: Dream Cat Crystal (Iron's Spellbooks all attributes +100%)
        for (IronsAttributeEntry entry : getIronsAttributes()) {
            AttributeInstance attr = player.getAttribute(entry.attribute());
            if (attr == null) {
                continue;
            }
            boolean hasMod = attr.hasModifier(entry.modifierId());
            if (wantDreamCat && !hasMod) {
                attr.addTransientModifier(new AttributeModifier(
                        entry.modifierId(),
                        1.0D,
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
                ));
            } else if (!wantDreamCat && hasMod) {
                attr.removeModifier(entry.modifierId());
            }
        }

        // Bauble #17: Curios extra slot (+1 per slot type when Curios is installed)
        updateDreamCatCuriosSlots(player, wantDreamCat, false);

        // Bauble #17: Nearby friendly maid aura (+50% Attack Damage) expiry cleanup
        long owNow = overworldGameTime(player);
        Long boostUntil = DREAM_CAT_NEARBY_PLAYER_BOOST.get(player.getUUID());
        AttributeInstance atkDmgAttr = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (boostUntil != null && (!activeMaid || owNow >= boostUntil)) {
            DREAM_CAT_NEARBY_PLAYER_BOOST.remove(player.getUUID(), boostUntil);
            if (atkDmgAttr != null && atkDmgAttr.hasModifier(DREAM_CAT_NEARBY_DAMAGE_MOD_ID)) {
                atkDmgAttr.removeModifier(DREAM_CAT_NEARBY_DAMAGE_MOD_ID);
            }
        } else if (boostUntil == null && atkDmgAttr != null && atkDmgAttr.hasModifier(DREAM_CAT_NEARBY_DAMAGE_MOD_ID)) {
            atkDmgAttr.removeModifier(DREAM_CAT_NEARBY_DAMAGE_MOD_ID);
        }
    }

    private static void removeTransientAttributes(ServerPlayer player) {
        AttributeInstance kbAttr = player.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kbAttr != null && kbAttr.hasModifier(ROCK_CRYSTAL_MOD_ID)) {
            kbAttr.removeModifier(ROCK_CRYSTAL_MOD_ID);
        }
        AttributeInstance hpAttr = player.getAttribute(Attributes.MAX_HEALTH);
        if (hpAttr != null && hpAttr.hasModifier(DREAM_CAT_HP_MOD_ID)) {
            hpAttr.removeModifier(DREAM_CAT_HP_MOD_ID);
            if (player.getHealth() > player.getMaxHealth()) {
                player.setHealth(player.getMaxHealth());
            }
        }
        AttributeInstance atkSpeedAttr = player.getAttribute(Attributes.ATTACK_SPEED);
        if (atkSpeedAttr != null && atkSpeedAttr.hasModifier(DREAM_CAT_ATTACK_SPEED_MOD_ID)) {
            atkSpeedAttr.removeModifier(DREAM_CAT_ATTACK_SPEED_MOD_ID);
        }
        AttributeInstance atkDmgAttr = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (atkDmgAttr != null && atkDmgAttr.hasModifier(DREAM_CAT_NEARBY_DAMAGE_MOD_ID)) {
            atkDmgAttr.removeModifier(DREAM_CAT_NEARBY_DAMAGE_MOD_ID);
        }
        for (IronsAttributeEntry entry : getIronsAttributes()) {
            AttributeInstance attr = player.getAttribute(entry.attribute());
            if (attr != null && attr.hasModifier(entry.modifierId())) {
                attr.removeModifier(entry.modifierId());
            }
        }
    }

    private static List<IronsAttributeEntry> getIronsAttributes() {
        List<IronsAttributeEntry> cached = cachedIronsAttributes;
        if (cached != null) {
            return cached;
        }
        List<IronsAttributeEntry> built = new ArrayList<>();
        BuiltInRegistries.ATTRIBUTE.holders().forEach(holder -> {
            ResourceLocation key = holder.key().location();
            if ("irons_spellbooks".equals(key.getNamespace())) {
                ResourceLocation modId = ResourceLocation.fromNamespaceAndPath(
                        PlayerMaidMod.MODID,
                        "maidspell_dream_cat_iss_" + key.getPath()
                );
                built.add(new IronsAttributeEntry(holder, modId));
            }
        });
        cachedIronsAttributes = built;
        return built;
    }

    private static List<Holder<MobEffect>> getDreamCatBeneficialEffects() {
        List<Holder<MobEffect>> cached = cachedDreamCatBeneficialEffects;
        if (cached != null) {
            return cached;
        }
        List<Holder<MobEffect>> built = new ArrayList<>();
        boolean useWhitelist = false;
        IdMatcher whitelist = IdMatcher.empty();
        IdMatcher blacklist = IdMatcher.empty();
        try {
            useWhitelist = Config.dreamCrystalUseEffectWhitelist;
            if (Config.dreamCrystalEffectWhitelist != null) {
                whitelist = IdMatcher.from(Config.dreamCrystalEffectWhitelist);
            }
            if (Config.dreamCrystalEffectBlacklist != null) {
                blacklist = IdMatcher.from(Config.dreamCrystalEffectBlacklist);
            }
        } catch (Throwable ignored) {
        }

        final boolean finalUseWhitelist = useWhitelist;
        final IdMatcher finalWhitelist = whitelist;
        final IdMatcher finalBlacklist = blacklist;

        BuiltInRegistries.MOB_EFFECT.holders().forEach(holder -> {
            if (holder.value().getCategory() != MobEffectCategory.BENEFICIAL) {
                return;
            }
            String id = holder.key().location().toString();
            try {
                if (finalUseWhitelist) {
                    if (!finalWhitelist.matches(id)) {
                        return;
                    }
                } else if (finalBlacklist.matches(id)) {
                    return;
                }
            } catch (Throwable ignored) {
            }
            built.add(holder);
        });

        if (built.isEmpty()) {
            built.addAll(POSITIVE_EFFECT_POOL);
        }
        cachedDreamCatBeneficialEffects = built;
        return built;
    }

    private static void applyDreamCatRandomBeneficialEffects(ServerPlayer player) {
        List<Holder<MobEffect>> pool = new ArrayList<>(getDreamCatBeneficialEffects());
        RandomSource random = player.getRandom();
        for (int i = 0; i < 2 && !pool.isEmpty(); i++) {
            Holder<MobEffect> holder = pool.remove(random.nextInt(pool.size()));
            int duration = 600 + random.nextInt(601); // 30~60s
            int amp = 1 + random.nextInt(9);          // Lv.2~10 (amplifier 1..9)
            if (holder.is(MobEffects.DAMAGE_RESISTANCE)
                    || holder.value() == MobEffects.DAMAGE_RESISTANCE.value()) {
                amp = Math.min(amp, 3);               // Cap Resistance at Lv.4 (amplifier <= 3)
            }
            player.addEffect(new MobEffectInstance(holder, duration, amp, false, true));
        }
    }

    private static void updateDreamCatCuriosSlots(ServerPlayer player, boolean wantExtra, boolean forceRefresh) {
        try {
            if (!CuriosCompat.isLoaded()) {
                return;
            }
            UUID uuid = player.getUUID();
            if (wantExtra) {
                if (forceRefresh || DREAM_CAT_CURIOS_ACTIVE.add(uuid)) {
                    DREAM_CAT_CURIOS_ACTIVE.add(uuid);
                    DreamCrystalCurios.setExtraSlots(player, true);
                }
            } else {
                if (DREAM_CAT_CURIOS_ACTIVE.remove(uuid)) {
                    DreamCrystalCurios.setExtraSlots(player, false);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void applyDreamCatNearbyMaidAura(ServerPlayer sourcePlayer) {
        long owNow = overworldGameTime(sourcePlayer);
        long expireAt = owNow + DREAM_CAT_AURA_DURATION_TICKS;
        ServerLevel level = sourcePlayer.serverLevel();
        AABB box = sourcePlayer.getBoundingBox().inflate(DREAM_CAT_AURA_RANGE);

        // 1. Nearby TLM EntityMaid: invoke native DreamCatCrystalBauble.applyOrRefreshMaidBoost (+50% dmg & 1/3 spell CD)
        List<EntityMaid> nearbyMaids = level.getEntitiesOfClass(EntityMaid.class, box, Entity::isAlive);
        for (EntityMaid maid : nearbyMaids) {
            if (!invokeNativeMaidBoost(maid, expireAt)) {
                applyFallbackEntityMaidBoost(maid, expireAt);
            }
        }

        // Sweep any fallback EntityMaid boosts that expired
        if (!DREAM_CAT_FALLBACK_ENTITY_BOOST.isEmpty()) {
            Iterator<Map.Entry<UUID, FallbackMaidBoost>> it = DREAM_CAT_FALLBACK_ENTITY_BOOST.entrySet().iterator();
            while (it.hasNext()) {
                FallbackMaidBoost entry = it.next().getValue();
                if (owNow >= entry.expireAt()) {
                    it.remove();
                    EntityMaid m = entry.maidRef().get();
                    if (m != null) {
                        AttributeInstance attr = m.getAttribute(Attributes.ATTACK_DAMAGE);
                        if (attr != null && attr.hasModifier(DREAM_CAT_NEARBY_DAMAGE_MOD_ID)) {
                            attr.removeModifier(DREAM_CAT_NEARBY_DAMAGE_MOD_ID);
                        }
                    }
                }
            }
        }

        // 2. Nearby contracted player maids (same dimension, within 20 blocks, excluding self): +50% Attack Damage
        for (ServerPlayer other : level.players()) {
            if (other == sourcePlayer || !isActiveMaid(other)) {
                continue;
            }
            if (other.distanceToSqr(sourcePlayer) > DREAM_CAT_AURA_RANGE_SQR) {
                continue;
            }
            DREAM_CAT_NEARBY_PLAYER_BOOST.put(other.getUUID(), expireAt);
            AttributeInstance atkAttr = other.getAttribute(Attributes.ATTACK_DAMAGE);
            if (atkAttr != null && !atkAttr.hasModifier(DREAM_CAT_NEARBY_DAMAGE_MOD_ID)) {
                atkAttr.addTransientModifier(new AttributeModifier(
                        DREAM_CAT_NEARBY_DAMAGE_MOD_ID,
                        0.5D,
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
                ));
            }
        }
    }

    private static boolean invokeNativeMaidBoost(EntityMaid maid, long expireAt) {
        if (!maidBoostMethodResolved) {
            maidBoostMethodResolved = true;
            try {
                Method m = DreamCatCrystalBauble.class.getDeclaredMethod(
                        "applyOrRefreshMaidBoost",
                        EntityMaid.class,
                        long.class
                );
                m.setAccessible(true);
                maidBoostMethod = m;
            } catch (Throwable ignored) {
                maidBoostMethod = null;
            }
        }
        Method method = maidBoostMethod;
        if (method == null) {
            return false;
        }
        try {
            method.invoke(null, maid, expireAt);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void applyFallbackEntityMaidBoost(EntityMaid maid, long expireAt) {
        AttributeInstance attr = maid.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attr != null && !attr.hasModifier(DREAM_CAT_NEARBY_DAMAGE_MOD_ID)) {
            attr.addTransientModifier(new AttributeModifier(
                    DREAM_CAT_NEARBY_DAMAGE_MOD_ID,
                    0.5D,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
            ));
        }
        DREAM_CAT_FALLBACK_ENTITY_BOOST.put(maid.getUUID(), new FallbackMaidBoost(new WeakReference<>(maid), expireAt));
    }

    private static boolean isInRetreatSafe(Entity entity) {
        try {
            return TheRetreatDimension.isInRetreat(entity);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isRetreatDimensionSafe(ResourceLocation dimId) {
        try {
            return TheRetreatDimension.isRetreatDimension(dimId);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void applyArcCrossEffects(ServerPlayer maid) {
        Optional<Holder.Reference<MobEffect>> thunderstorm = BuiltInRegistries.MOB_EFFECT.getHolder(IRONS_THUNDERSTORM_ID);
        Optional<Holder.Reference<MobEffect>> fortify = BuiltInRegistries.MOB_EFFECT.getHolder(IRONS_FORTIFY_ID);
        boolean appliedNative = false;
        if (thunderstorm.isPresent()) {
            maid.addEffect(new MobEffectInstance(thunderstorm.get(), 100, 9, false, true, true));
            appliedNative = true;
        }
        if (fortify.isPresent()) {
            maid.addEffect(new MobEffectInstance(fortify.get(), 100, 9, false, true, true));
            appliedNative = true;
        }
        if (!appliedNative) {
            // Safe protective fallback when Iron's Spellbooks is not installed
            maid.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 0, true, false, true));
            maid.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 0, true, false, true));
        }
    }

    private static void applyDreamCatDimensionBuffs(ServerPlayer maid) {
        if (isInRetreatSafe(maid)) {
            return;
        }
        ResourceKey<Level> dim = maid.level().dimension();
        if (dim == Level.OVERWORLD) {
            maid.addEffect(new MobEffectInstance(MobEffects.SATURATION, 100, 1, true, false, true));
            maid.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 1, true, false, true));
            maid.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1, true, false, true));
        } else if (dim == Level.NETHER) {
            maid.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 100, 2, true, false, true));
            maid.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 2, true, false, true));
            maid.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 100, 2, true, false, true));
        } else if (dim == Level.END) {
            maid.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 300, 3, true, false, true));
            maid.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 3, true, false, true));
            maid.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 100, 3, true, false, true));
        }
    }

    private static void repairInventoryDurability(ServerPlayer maid) {
        Inventory inv = maid.getInventory();
        boolean changed = false;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && stack.isDamaged()) {
                stack.setDamageValue(Math.max(0, stack.getDamageValue() - 1));
                changed = true;
            }
        }
        if (changed) {
            inv.setChanged();
        }
    }

    private static List<Holder<MobEffect>> pickDistinctEffects(RandomSource random, int count) {
        List<Holder<MobEffect>> pool = new ArrayList<>(POSITIVE_EFFECT_POOL);
        List<Holder<MobEffect>> picked = new ArrayList<>(count);
        for (int i = 0; i < count && !pool.isEmpty(); i++) {
            int idx = random.nextInt(pool.size());
            picked.add(pool.remove(idx));
        }
        return picked;
    }

    private static boolean isActiveMaid(Player player) {
        return player != null
                && player.isAlive()
                && !player.isSpectator()
                && MaidRelationManager.getRelation(player).hasMaster();
    }

    /**
     * Used inside {@link LivingDeathEvent}, where the player's health is already {@code <= 0}
     * and {@link Player#isAlive()} therefore always returns {@code false}.
     */
    private static boolean isContractedMaidIgnoringHealth(Player player) {
        return player != null
                && !player.isRemoved()
                && !player.isSpectator()
                && MaidRelationManager.getRelation(player).hasMaster();
    }

    @Nullable
    private static UUID getMasterUuid(Player maid) {
        return MaidRelationManager.getRelation(maid).masterUuid().orElse(null);
    }

    @Nullable
    private static ServerPlayer getOnlineMaster(ServerPlayer maid) {
        UUID masterUuid = getMasterUuid(maid);
        if (masterUuid == null || maid.getServer() == null) {
            return null;
        }
        return maid.getServer().getPlayerList().getPlayer(masterUuid);
    }

    private static boolean hasBauble(Player maid, Item targetItem) {
        MaidBaubleData baubles = maid.getData(ModAttachments.MAID_BAUBLES);
        int activeSlots = Math.min(baubles.getSlotCount(), FavorabilityManager.getEffectiveBaubleSlotCount(maid));
        for (int i = 0; i < activeSlots; i++) {
            ItemStack stack = baubles.getStack(i);
            if (!stack.isEmpty() && stack.is(targetItem)) {
                return true;
            }
        }
        return false;
    }

    private static ItemStack findBauble(Player maid, Item targetItem) {
        MaidBaubleData baubles = maid.getData(ModAttachments.MAID_BAUBLES);
        int activeSlots = Math.min(baubles.getSlotCount(), FavorabilityManager.getEffectiveBaubleSlotCount(maid));
        for (int i = 0; i < activeSlots; i++) {
            ItemStack stack = baubles.getStack(i);
            if (!stack.isEmpty() && stack.is(targetItem)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private static int findBaubleSlot(Player maid, MaidBaubleData baubles, Item targetItem) {
        int activeSlots = Math.min(baubles.getSlotCount(), FavorabilityManager.getEffectiveBaubleSlotCount(maid));
        for (int i = 0; i < activeSlots; i++) {
            ItemStack stack = baubles.getStack(i);
            if (!stack.isEmpty() && stack.is(targetItem)) {
                return i;
            }
        }
        return -1;
    }

    private static void damageBauble(ServerPlayer player, MaidBaubleData baubles, int slot, ItemStack stack) {
        if (stack.has(DataComponents.UNBREAKABLE)) {
            return;
        }
        if (stack.isDamageableItem()) {
            stack.hurtAndBreak(1, player.serverLevel(), player, brokenItem -> {
                baubles.setStack(slot, ItemStack.EMPTY);
                player.level().playSound(
                        null,
                        player.getX(), player.getY(), player.getZ(),
                        SoundEvents.ITEM_BREAK,
                        SoundSource.PLAYERS,
                        0.8F,
                        0.8F + player.getRandom().nextFloat() * 0.4F
                );
            });
            if (stack.isEmpty()) {
                baubles.setStack(slot, ItemStack.EMPTY);
            }
        } else {
            stack.shrink(1);
            if (stack.isEmpty()) {
                baubles.setStack(slot, ItemStack.EMPTY);
            }
        }
    }

    private static void notifyBaubleBlocked(ServerPlayer player, ItemStack baubleStack) {
        if (baubleStack.isEmpty()) {
            return;
        }
        Component itemName = baubleStack.getHoverName().copy();
        player.displayClientMessage(
                Component.translatable("message.companion_contract.bauble.blocked", itemName).withStyle(ChatFormatting.GOLD),
                true
        );
    }

    private static void runProtectedDamage(Runnable action) {
        IN_BAUBLE_DAMAGE.set(Boolean.TRUE);
        try {
            action.run();
        } finally {
            IN_BAUBLE_DAMAGE.set(Boolean.FALSE);
        }
    }

    public static final class BaubleEventHandler {

        @SubscribeEvent
        public void onPlayerTick(PlayerTickEvent.Post event) {
            if (!(event.getEntity() instanceof ServerPlayer player)) {
                return;
            }
            boolean activeMaid = isActiveMaid(player);

            // Always keep transient attribute modifiers in sync (removes immediately on unequip or contract end)
            updateTransientAttributes(player, activeMaid);

            if (!player.isAlive() || player.isSpectator()) {
                return;
            }

            // Sync halo + fluid-walk flags periodically (only sends packet when changed)
            if (player.tickCount % 10 == 0) {
                syncStateForPlayer(player, false);
            }

            // Baubles #10 & #11: Floating Fox Leaf & Molten Fox Leaf (maid + 16-block master)
            if (hasEffectiveFoxLeaf(player, MaidSpellItems.FLOATING_FOX_LEAF.get())) {
                applyFluidSurfaceWalk(player, FluidTags.WATER);
            }
            if (hasEffectiveFoxLeaf(player, MaidSpellItems.MOLTEN_FOX_LEAF.get())) {
                applyFluidSurfaceWalk(player, FluidTags.LAVA);
            }

            if (!activeMaid) {
                return;
            }

            // Bauble #14: Arc Cross (every 20 ticks)
            if (player.tickCount % 20 == 0 && hasBauble(player, MaidSpellItems.ARC_CROSS.get())) {
                applyArcCrossEffects(player);
            }

            // Bauble #15: Flow Core (every 100 ticks / 5s: heal 15% max HP)
            if (player.tickCount % 100 == 0 && hasBauble(player, MaidSpellItems.FLOW_CORE.get())) {
                if (player.getHealth() < player.getMaxHealth()) {
                    player.heal(player.getMaxHealth() * FLOW_CORE_HEAL_RATIO);
                }
            }

            // Bauble #17: Dream Cat Crystal periodic effects
            if (hasBauble(player, MaidSpellItems.DREAM_CAT_CRYSTAL.get())) {
                // Per-dimension permanent buffs every 40 ticks (skipped in The Retreat)
                if (player.tickCount % 40 == 0) {
                    applyDreamCatDimensionBuffs(player);
                }
                // Durability repair & 20-block friendly maid aura every 20 ticks
                if (player.tickCount % 20 == 0) {
                    repairInventoryDurability(player);
                    applyDreamCatNearbyMaidAura(player);
                }
                // 2 distinct random beneficial buffs (all registered incl. modded, 30~60s, Lv.2~10, Resistance capped at Lv.4) every 30s
                if (player.tickCount % 600 == 0) {
                    applyDreamCatRandomBeneficialEffects(player);
                }
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        public void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer victim)) {
                return;
            }
            DamageSource source = event.getSource();
            long now = victim.serverLevel().getGameTime();

            // Bauble #11: Molten Fox Leaf fire/lava immunity (maid + master within 16 blocks)
            if (source.is(DamageTypeTags.IS_FIRE)
                    && hasEffectiveFoxLeaf(victim, MaidSpellItems.MOLTEN_FOX_LEAF.get())) {
                event.setCanceled(true);
                victim.clearFire();
                return;
            }

            if (!isActiveMaid(victim)) {
                return;
            }

            // Bauble #17: Dream Cat Crystal continuous invulnerability inside The Retreat dimension
            if (hasBauble(victim, MaidSpellItems.DREAM_CAT_CRYSTAL.get()) && isInRetreatSafe(victim)) {
                event.setCanceled(true);
                return;
            }

            // Bauble #17: Dream Cat Crystal post-revive / Retreat-exit invulnerability window (blocks ALL damage, incl. void & /kill)
            long owNow = overworldGameTime(victim);
            Long invulnUntil = DREAM_CAT_INVULN_UNTIL.get(victim.getUUID());
            if (invulnUntil != null) {
                if (owNow < invulnUntil) {
                    event.setCanceled(true);
                    return;
                }
                DREAM_CAT_INVULN_UNTIL.remove(victim.getUUID(), invulnUntil);
            }

            // Bauble #12: Staranchor Pearl (void damage cancel + durability + 3-block 6s stun)
            if (isVoidDamage(source)) {
                MaidBaubleData baubles = victim.getData(ModAttachments.MAID_BAUBLES);
                int slot = findBaubleSlot(victim, baubles, MaidSpellItems.STARANCHOR_PEARL.get());
                if (slot >= 0) {
                    ItemStack pearlStack = baubles.getStack(slot);
                    ItemStack displayCopy = pearlStack.copy();
                    event.setCanceled(true);
                    damageBauble(victim, baubles, slot, pearlStack);

                    UUID masterUuid = getMasterUuid(victim);
                    ServerPlayer master = getOnlineMaster(victim);
                    AABB stunBox = victim.getBoundingBox().inflate(STARANCHOR_STUN_RADIUS);
                    List<LivingEntity> nearbyHostiles = victim.serverLevel().getEntitiesOfClass(
                            LivingEntity.class,
                            stunBox,
                            e -> e.isAlive()
                                    && e != victim
                                    && !PlayerMaidTaskExecutor.isFriendlyEntity(victim, masterUuid, e)
                                    && (PlayerMaidTaskExecutor.isHostileTarget(victim, masterUuid, master, e)
                                    || !(e instanceof Player))
                    );
                    for (LivingEntity enemy : nearbyHostiles) {
                        enemy.addEffect(new MobEffectInstance(
                                MaidSpellEffects.STARANCHOR_STUN,
                                STARANCHOR_STUN_TICKS,
                                0
                        ));
                    }
                    notifyBaubleBlocked(victim, displayCopy);
                    return;
                }
            }

            // Bauble #17: Dream Cat Crystal elemental/magic immunities
            if (hasBauble(victim, MaidSpellItems.DREAM_CAT_CRYSTAL.get())) {
                if (source.is(DamageTypeTags.IS_FIRE)) {
                    event.setCanceled(true);
                    victim.clearFire();
                    return;
                }
                if (source.is(DamageTypeTags.IS_DROWNING)) {
                    event.setCanceled(true);
                    victim.setAirSupply(victim.getMaxAirSupply());
                    return;
                }
                if (source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.WITCH_RESISTANT_TO)) {
                    event.setCanceled(true);
                    return;
                }
            }

            // Bauble #8: Soul Book (cancel hits within <= 10 ticks of previous hurt)
            if (!IN_BAUBLE_DAMAGE.get()) {
                ItemStack soulBook = findBauble(victim, MaidSpellItems.SOUL_BOOK.get());
                if (!soulBook.isEmpty()) {
                    Long lastHurt = SOUL_BOOK_LAST_HURT.get(victim.getUUID());
                    if (lastHurt != null && (now - lastHurt) <= SOUL_BOOK_IMMUNITY_TICKS) {
                        event.setCanceled(true);
                        notifyBaubleBlocked(victim, soulBook);
                    }
                }
            }
        }

        @SubscribeEvent
        public void onLivingDamagePre(LivingDamageEvent.Pre event) {
            if (event.getNewDamage() <= 0.0F) {
                return;
            }

            DamageSource source = event.getSource();

            // Attacker-side bonus: Bauble #6 Spring Ring (+|1 - hp/maxHp|, capped at +50%)
            if (!IN_BAUBLE_DAMAGE.get()
                    && source.getEntity() instanceof ServerPlayer attacker
                    && isActiveMaid(attacker)
                    && hasBauble(attacker, MaidSpellItems.SPRING_RING.get())) {
                float maxHp = Math.max(1.0F, attacker.getMaxHealth());
                float ratioDiff = Math.abs(1.0F - (attacker.getHealth() / maxHp));
                float bonus = Math.min(SPRING_RING_MAX_BONUS, ratioDiff);
                if (bonus > 0.0F) {
                    event.setNewDamage(event.getNewDamage() * (1.0F + bonus));
                }
            }

            if (!(event.getEntity() instanceof ServerPlayer victim)) {
                return;
            }

            // Victim-side effects for active player maids
            if (isActiveMaid(victim)) {
                // Bauble #3: Hairpin (apply online same-dimension master's armor & resistance reduction first; skip self-contract loop)
                if (hasBauble(victim, MaidSpellItems.HAIRPIN.get())) {
                    ServerPlayer master = getOnlineMaster(victim);
                    if (master != null && master != victim && master.isAlive() && master.level() == victim.level()) {
                        float dmg = event.getNewDamage();
                        if (!source.is(DamageTypeTags.BYPASSES_ARMOR)) {
                            dmg = CombatRules.getDamageAfterAbsorb(
                                    master,
                                    dmg,
                                    source,
                                    (float) master.getArmorValue(),
                                    (float) master.getAttributeValue(Attributes.ARMOR_TOUGHNESS)
                            );
                        }
                        if (!source.is(DamageTypeTags.BYPASSES_RESISTANCE)) {
                            MobEffectInstance resist = master.getEffect(MobEffects.DAMAGE_RESISTANCE);
                            if (resist != null) {
                                int levelFactor = (resist.getAmplifier() + 1) * 5;
                                float mult = Math.max(0.0F, (25 - levelFactor) / 25.0F);
                                dmg *= mult;
                            }
                        }
                        event.setNewDamage(dmg);
                    }
                }

                // Bauble #15: Flow Core (-15% final damage taken)
                if (hasBauble(victim, MaidSpellItems.FLOW_CORE.get())) {
                    event.setNewDamage(event.getNewDamage() * FLOW_CORE_DAMAGE_MULT);
                }

                // Bauble #2: Double Heart Chain (maid takes damage -> split 50/50 with same-dim master;
                // Dream Cat Crystal synergy -> maid takes 50%, master takes 0; skip self-contract loop)
                if (!IN_BAUBLE_DAMAGE.get()
                        && event.getNewDamage() > 0.0F
                        && hasBauble(victim, MaidSpellItems.DOUBLE_HEART_CHAIN.get())) {
                    ServerPlayer master = getOnlineMaster(victim);
                    if (master != null && master != victim && master.isAlive() && master.level() == victim.level()) {
                        float half = event.getNewDamage() * 0.5F;
                        event.setNewDamage(half);
                        if (!hasBauble(victim, MaidSpellItems.DREAM_CAT_CRYSTAL.get())) {
                            runProtectedDamage(() -> master.hurt(victim.damageSources().magic(), half));
                        }
                    }
                }

                // Bauble #17: Dream Cat Crystal (damage * 0.7, capped at 40.0; do not cap /kill generic_kill so revival can trigger)
                if (!source.is(DamageTypes.GENERIC_KILL) && hasBauble(victim, MaidSpellItems.DREAM_CAT_CRYSTAL.get())) {
                    float reduced = Math.min(DREAM_CAT_DAMAGE_CAP, event.getNewDamage() * DREAM_CAT_DAMAGE_MULT);
                    event.setNewDamage(reduced);
                }

                // Bauble #8: Soul Book (single-hit damage cap <= 20% max HP; do not cap /kill generic_kill)
                if (!IN_BAUBLE_DAMAGE.get()
                        && !source.is(DamageTypes.GENERIC_KILL)
                        && hasBauble(victim, MaidSpellItems.SOUL_BOOK.get())) {
                    float cap = victim.getMaxHealth() * SOUL_BOOK_MAX_DAMAGE_RATIO;
                    if (event.getNewDamage() > cap) {
                        event.setNewDamage(cap);
                    }
                }
            }

            // Bauble #2 (Master-side): Double Heart Chain when master takes damage
            if (!IN_BAUBLE_DAMAGE.get() && event.getNewDamage() > 0.0F) {
                ServerPlayer sharingMaid = findSameDimMaidWithBauble(victim, MaidSpellItems.DOUBLE_HEART_CHAIN.get());
                if (sharingMaid != null) {
                    float half = event.getNewDamage() * 0.5F;
                    boolean hasDream = hasBauble(sharingMaid, MaidSpellItems.DREAM_CAT_CRYSTAL.get());
                    if (hasDream) {
                        // Synergy: master takes 0, maid absorbs 50%
                        event.setNewDamage(0.0F);
                    } else {
                        event.setNewDamage(half);
                    }
                    runProtectedDamage(() -> sharingMaid.hurt(victim.damageSources().magic(), half));
                }
            }
        }

        @SubscribeEvent
        public void onLivingDamagePost(LivingDamageEvent.Post event) {
            float dealt = event.getNewDamage();
            if (dealt <= 0.0F) {
                return;
            }

            DamageSource source = event.getSource();
            LivingEntity victim = event.getEntity();

            // Victim-side post handlers for active player maid
            if (victim instanceof ServerPlayer maid && isActiveMaid(maid)) {
                long now = maid.serverLevel().getGameTime();
                SOUL_BOOK_LAST_HURT.put(maid.getUUID(), now);

                // Bauble #5: Sliver Cercis (counter-reflect true damage)
                if (!IN_BAUBLE_DAMAGE.get()) {
                    ItemStack cercisStack = findBauble(maid, MaidSpellItems.SLIVER_CERCIS.get());
                    if (!cercisStack.isEmpty()
                            && source.getEntity() instanceof LivingEntity attacker
                            && attacker.isAlive()
                            && !PlayerMaidTaskExecutor.isFriendlyEntity(maid, getMasterUuid(maid), attacker)) {
                        boolean hasDream = hasBauble(maid, MaidSpellItems.DREAM_CAT_CRYSTAL.get());
                        CercisCounter counter = CERCIS_STATE.computeIfAbsent(maid.getUUID(), k -> new CercisCounter());
                        counter.hits++;
                        boolean ready = hasDream
                                || counter.hits >= CERCIS_HIT_THRESHOLD
                                || (now - counter.lastTriggerTick) >= CERCIS_INTERVAL_TICKS;
                        if (ready) {
                            counter.hits = 0;
                            counter.lastTriggerTick = now;
                            float reflect = dealt * (hasDream ? 1.0F : 0.5F);
                            runProtectedDamage(() -> {
                                attacker.invulnerableTime = 0;
                                attacker.hurt(maid.damageSources().magic(), reflect);
                            });
                            notifyBaubleBlocked(maid, cercisStack);
                        }
                    }
                }
            }

            // Attacker-side post handlers for active player maid
            if (!IN_BAUBLE_DAMAGE.get()
                    && source.getEntity() instanceof ServerPlayer maid
                    && isActiveMaid(maid)) {
                UUID masterUuid = getMasterUuid(maid);

                // Bauble #1: Bleeding Heart (15% lifesteal to maid and online distinct master)
                if (hasBauble(maid, MaidSpellItems.BLEEDING_HEART.get())) {
                    float heal = dealt * BLEEDING_HEART_LIFESTEAL;
                    maid.heal(heal);
                    ServerPlayer master = getOnlineMaster(maid);
                    if (master != null && master != maid && master.isAlive()) {
                        master.heal(heal);
                    }
                }

                // Bauble #9: Wound Rime Blade (cap non-player, non-maid target healing at lowest seen HP)
                if (hasBauble(maid, MaidSpellItems.WOUND_RIME_BLADE.get())
                        && !(victim instanceof Player)
                        && !(victim instanceof EntityMaid)
                        && victim.isAlive()) {
                    WOUND_RIME_CAPS.merge(victim.getUUID(), victim.getHealth(), Math::min);
                }

                // Bauble #7: Chaos Book (reset invulnerability frames + 1% max HP min 2.0 true damage; 2x with Dream Cat)
                if (hasBauble(maid, MaidSpellItems.CHAOS_BOOK.get())
                        && victim.isAlive()
                        && !(victim instanceof Player)
                        && !PlayerMaidTaskExecutor.isFriendlyEntity(maid, masterUuid, victim)) {
                    boolean hasDream = hasBauble(maid, MaidSpellItems.DREAM_CAT_CRYSTAL.get());
                    float bonus = Math.max(2.0F, victim.getMaxHealth() * 0.01F);
                    if (hasDream) {
                        bonus *= 2.0F;
                    }
                    final float finalBonus = bonus;
                    runProtectedDamage(() -> {
                        victim.invulnerableTime = 0;
                        victim.hurt(maid.damageSources().magic(), finalBonus);
                    });
                }

                // Bauble #17: Dream Cat Crystal (bonus equal true damage + 5-block 10% true damage splash)
                if (hasBauble(maid, MaidSpellItems.DREAM_CAT_CRYSTAL.get())
                        && !(victim instanceof Player)
                        && !PlayerMaidTaskExecutor.isFriendlyEntity(maid, masterUuid, victim)) {
                    runProtectedDamage(() -> {
                        if (victim.isAlive()) {
                            victim.invulnerableTime = 0;
                            victim.hurt(maid.damageSources().magic(), dealt);
                        }
                        if (victim.level() instanceof ServerLevel serverLevel) {
                            float splash = dealt * DREAM_CAT_SPLASH_RATIO;
                            AABB splashBox = victim.getBoundingBox().inflate(DREAM_CAT_SPLASH_RADIUS);
                            List<LivingEntity> splashTargets = serverLevel.getEntitiesOfClass(
                                    LivingEntity.class,
                                    splashBox,
                                    e -> e.isAlive()
                                            && e != victim
                                            && !(e instanceof Player)
                                            && !PlayerMaidTaskExecutor.isFriendlyEntity(maid, masterUuid, e)
                            );
                            for (LivingEntity other : splashTargets) {
                                other.invulnerableTime = 0;
                                other.hurt(maid.damageSources().magic(), splash);
                            }
                        }
                    });
                }
            }
        }

        @SubscribeEvent
        public void onLivingHeal(LivingHealEvent event) {
            // Bauble #9: Wound Rime Blade healing cap
            Float cap = WOUND_RIME_CAPS.get(event.getEntity().getUUID());
            if (cap == null) {
                return;
            }
            float current = event.getEntity().getHealth();
            float allowed = Math.max(0.0F, cap - current);
            if (allowed <= 0.0F) {
                event.setCanceled(true);
            } else if (event.getAmount() > allowed) {
                event.setAmount(allowed);
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        public void onLivingDeath(LivingDeathEvent event) {
            if (event.isCanceled()) {
                return;
            }
            LivingEntity entity = event.getEntity();
            WOUND_RIME_CAPS.remove(entity.getUUID());

            if (!(entity instanceof ServerPlayer maid) || !isContractedMaidIgnoringHealth(maid)) {
                return;
            }

            // Bauble #17: Dream Cat Crystal probabilistic revival (matches native MaidSpell: triggers on ALL lethal damage incl. /kill & void)
            ItemStack dreamStack = findBauble(maid, MaidSpellItems.DREAM_CAT_CRYSTAL.get());
            if (dreamStack.isEmpty()) {
                return;
            }

            long owNow = overworldGameTime(maid);
            Deque<Long> history = DREAM_CAT_REVIVES.computeIfAbsent(maid.getUUID(), k -> new ArrayDeque<>());
            int recentCount;
            double chance;
            boolean revived;
            synchronized (history) {
                pruneReviveHistory(history, owNow);
                recentCount = history.size();
                chance = Math.max(0.0D, 1.0D - recentCount * 0.10D);
                revived = maid.getRandom().nextDouble() < chance;
                if (revived) {
                    history.addLast(owNow);
                }
            }

            PlayerMaidMod.LOGGER.info(
                    "[DreamCatCrystal] Revive check for {}: revived={}, recentRevives={}, chance={}%, damageSource={}",
                    maid.getGameProfile().getName(),
                    revived,
                    recentCount,
                    Math.round(chance * 100.0D),
                    event.getSource().getMsgId()
            );

            if (revived) {
                event.setCanceled(true);
                DiaryManager.onDreamCatRevive(maid);
                maid.setHealth(maid.getMaxHealth());
                maid.deathTime = 0;
                maid.resetFallDistance();
                maid.setAirSupply(maid.getMaxAirSupply());
                maid.clearFire();

                // Remove all non-beneficial potion effects (harmful + neutral)
                List<Holder<MobEffect>> toRemove = new ArrayList<>();
                for (MobEffectInstance eff : maid.getActiveEffects()) {
                    if (eff.getEffect().value().getCategory() != MobEffectCategory.BENEFICIAL) {
                        toRemove.add(eff.getEffect());
                    }
                }
                for (Holder<MobEffect> eff : toRemove) {
                    maid.removeEffect(eff);
                }

                DREAM_CAT_INVULN_UNTIL.put(maid.getUUID(), owNow + DREAM_CAT_REVIVE_INVULN_TICKS);
                maid.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, (int) DREAM_CAT_REVIVE_INVULN_TICKS, 4));

                // Void safety rescue: teleport out of the void before returning
                if (isVoidDamage(event.getSource()) || maid.getY() < maid.serverLevel().getMinBuildHeight()) {
                    rescueFromVoid(maid);
                }

                // Strong client health sync + native totem animation overlay + sound & particles
                maid.connection.send(new ClientboundSetHealthPacket(
                        maid.getHealth(),
                        maid.getFoodData().getFoodLevel(),
                        maid.getFoodData().getSaturationLevel()
                ));
                ServerLevel level = maid.serverLevel();
                level.broadcastEntityEvent(maid, (byte) 35);
                level.playSound(null, maid.getX(), maid.getY(), maid.getZ(),
                        SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.0F, 1.0F);
                level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING,
                        maid.getX(), maid.getY() + 1.0D, maid.getZ(),
                        36, 0.5D, 0.8D, 0.5D, 0.25D);
                level.sendParticles(ParticleTypes.END_ROD,
                        maid.getX(), maid.getY() + 1.0D, maid.getZ(),
                        20, 0.6D, 0.8D, 0.6D, 0.12D);

                notifyBaubleBlocked(maid, dreamStack);
                PlayerMaidEvents.syncMasterStatusForMaid(maid);
            } else {
                DREAM_CAT_INVULN_UNTIL.remove(maid.getUUID());
            }
        }

        @SubscribeEvent
        public void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
            Entity entity = event.getEntity();
            if (!entity.level().isClientSide()) {
                WOUND_RIME_CAPS.remove(entity.getUUID());
            }
        }

        @SubscribeEvent
        public void onEffectApplicable(MobEffectEvent.Applicable event) {
            if (!(event.getEntity() instanceof ServerPlayer maid) || !isActiveMaid(maid)) {
                return;
            }
            MobEffectInstance inst = event.getEffectInstance();
            if (inst == null) {
                return;
            }
            MobEffectCategory category = inst.getEffect().value().getCategory();
            if (category == MobEffectCategory.BENEFICIAL) {
                return;
            }
            // Bauble #17 (Dream Cat Crystal): immune to ALL non-beneficial effects (harmful + neutral)
            if (hasBauble(maid, MaidSpellItems.DREAM_CAT_CRYSTAL.get())) {
                event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
                return;
            }
            // Bauble #3 (Hairpin): immune to harmful potion effects only
            if (category == MobEffectCategory.HARMFUL && hasBauble(maid, MaidSpellItems.HAIRPIN.get())) {
                event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
            }
        }

        @SubscribeEvent
        public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer player)) {
                return;
            }
            boolean activeMaid = isActiveMaid(player);
            boolean hasDreamCat = activeMaid && hasBauble(player, MaidSpellItems.DREAM_CAT_CRYSTAL.get());
            if (hasDreamCat
                    && isRetreatDimensionSafe(event.getFrom().location())
                    && !isRetreatDimensionSafe(event.getTo().location())) {
                long owNow = overworldGameTime(player);
                DREAM_CAT_INVULN_UNTIL.merge(player.getUUID(), owNow + DREAM_CAT_RETREAT_EXIT_GRACE_TICKS, Math::max);
            }
            updateDreamCatCuriosSlots(player, hasDreamCat, hasDreamCat);
        }

        @SubscribeEvent
        public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer player)) {
                return;
            }
            boolean activeMaid = isActiveMaid(player);
            boolean hasDreamCat = activeMaid && hasBauble(player, MaidSpellItems.DREAM_CAT_CRYSTAL.get());
            updateTransientAttributes(player, activeMaid);
            updateDreamCatCuriosSlots(player, hasDreamCat, hasDreamCat);
        }

        @SubscribeEvent
        public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                updateDreamCatCuriosSlots(player, false, false);
                AttributeInstance atkDmgAttr = player.getAttribute(Attributes.ATTACK_DAMAGE);
                if (atkDmgAttr != null && atkDmgAttr.hasModifier(DREAM_CAT_NEARBY_DAMAGE_MOD_ID)) {
                    atkDmgAttr.removeModifier(DREAM_CAT_NEARBY_DAMAGE_MOD_ID);
                }
                clearForPlayer(player.getUUID());
            }
        }

        @SubscribeEvent
        public void onEffectAdded(MobEffectEvent.Added event) {
            if (IN_HAIRPIN_EFFECT.get()) {
                return;
            }
            if (!(event.getEntity() instanceof ServerPlayer maid) || !isActiveMaid(maid)) {
                return;
            }
            if (!hasBauble(maid, MaidSpellItems.HAIRPIN.get())) {
                return;
            }
            MobEffectInstance added = event.getEffectInstance();
            if (added == null
                    || added.getEffect().value().getCategory() != MobEffectCategory.BENEFICIAL
                    || added.isInfiniteDuration()
                    || added.getDuration() <= 20) {
                return;
            }
            MobEffectInstance old = event.getOldEffectInstance();
            // Avoid compounding periodic refreshes of the same or shorter duration
            if (old != null && added.getDuration() <= old.getDuration() + 20) {
                return;
            }
            int extended = Math.min(20 * 60 * 30, (int) Math.round(added.getDuration() * 1.5D));
            if (extended <= added.getDuration()) {
                return;
            }
            IN_HAIRPIN_EFFECT.set(Boolean.TRUE);
            try {
                maid.addEffect(new MobEffectInstance(
                        added.getEffect(),
                        extended,
                        added.getAmplifier(),
                        added.isAmbient(),
                        added.isVisible(),
                        added.showIcon()
                ));
            } finally {
                IN_HAIRPIN_EFFECT.set(Boolean.FALSE);
            }
        }

        @Nullable
        private static ServerPlayer findSameDimMaidWithBauble(ServerPlayer master, Item baubleItem) {
            MinecraftServer server = master.getServer();
            if (server == null) {
                return null;
            }
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player == master || !player.isAlive() || player.isSpectator()) {
                    continue;
                }
                if (player.level() != master.level()) {
                    continue;
                }
                if (MaidRelationManager.getRelation(player).isMaster(master)
                        && !MaidRelationManager.isSelfContract(player)
                        && hasBauble(player, baubleItem)) {
                    return player;
                }
            }
            return null;
        }
    }
}
