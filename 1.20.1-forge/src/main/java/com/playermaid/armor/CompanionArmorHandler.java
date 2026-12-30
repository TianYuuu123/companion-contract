package com.playermaid.armor;

import com.github.tartaricacid.touhoulittlemaid.capability.MaidNumCapability;
import com.github.tartaricacid.touhoulittlemaid.capability.MaidNumCapabilityProvider;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.playermaid.PlayerMaidMod;
import com.playermaid.data.PlayerMaidSavedData;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.item.CompanionArmorItem;
import com.playermaid.item.CompanionArmorSet;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Implements Plan A 2-piece and 4-piece set bonuses for all three Companion Contract 3D armor sets (1.20.1 Forge):
 * - {@link CompanionArmorSet#CONTRACT_MASTER} (Master Set)
 * - {@link CompanionArmorSet#OATH_MAID} (Contracted Player Maid Set)
 * - {@link CompanionArmorSet#WATER_MIRROR} (Water Mirror Self-Contract Set)
 */
public final class CompanionArmorHandler {

    // ==================== Attribute Modifier UUIDs & Names (all transient) ====================

    private static final UUID MASTER_AURA_SPEED_UUID =
            UUID.fromString("a1b2c3d4-1101-4a01-9b01-000000000001");
    private static final String MASTER_AURA_SPEED_NAME = PlayerMaidMod.MODID + ":armor_master_aura_speed";

    private static final UUID MASTER_AURA_ATTACK_UUID =
            UUID.fromString("a1b2c3d4-1102-4a02-9b02-000000000002");
    private static final String MASTER_AURA_ATTACK_NAME = PlayerMaidMod.MODID + ":armor_master_aura_attack";

    private static final UUID MAID_SPEED_UUID =
            UUID.fromString("a1b2c3d4-2201-4b01-9c01-000000000003");
    private static final String MAID_SPEED_NAME = PlayerMaidMod.MODID + ":armor_oath_maid_speed";

    private static final UUID MAID_GUARD_ATTACK_UUID =
            UUID.fromString("a1b2c3d4-2202-4b02-9c02-000000000004");
    private static final String MAID_GUARD_ATTACK_NAME = PlayerMaidMod.MODID + ":armor_oath_maid_guard_attack";

    private static final UUID MAID_TOUGHNESS_UUID =
            UUID.fromString("a1b2c3d4-2203-4b03-9c03-000000000005");
    private static final String MAID_TOUGHNESS_NAME = PlayerMaidMod.MODID + ":armor_oath_maid_toughness";

    private static final UUID MIRROR_WET_SPEED_UUID =
            UUID.fromString("a1b2c3d4-3301-4c01-9d01-000000000006");
    private static final String MIRROR_WET_SPEED_NAME = PlayerMaidMod.MODID + ":armor_water_mirror_wet_speed";

    private static final UUID MIRROR_FAV_SPEED_UUID =
            UUID.fromString("a1b2c3d4-3302-4c02-9d02-000000000007");
    private static final String MIRROR_FAV_SPEED_NAME = PlayerMaidMod.MODID + ":armor_water_mirror_fav_speed";

    private static final UUID MIRROR_FAV_ATTACK_SPEED_UUID =
            UUID.fromString("a1b2c3d4-3303-4c03-9d03-000000000008");
    private static final String MIRROR_FAV_ATTACK_SPEED_NAME = PlayerMaidMod.MODID + ":armor_water_mirror_fav_attack_speed";

    // ==================== Constants ====================

    private static final double MASTER_AURA_RANGE = 24.0D;
    private static final double MASTER_GUARD_SAVE_RANGE = 16.0D;
    private static final long MASTER_MARK_DURATION_TICKS = 120L;        // 6s
    private static final long MASTER_MARK_HEAL_COOLDOWN_TICKS = 40L;    // 2s
    private static final long MASTER_GUARD_SAVE_COOLDOWN_TICKS = 2400L; // 120s
    private static final long MASTER_SHIELD_DURATION_TICKS = 160L;      // 8s
    private static final float MASTER_SHIELD_AMOUNT = 6.0F;

    private static final double MAID_RUSH_RANGE = 24.0D;
    private static final double MAID_ATTEND_RANGE = 16.0D;
    private static final double MAID_LOOT_PULL_RANGE = 6.0D;
    private static final long MAID_RUSH_COOLDOWN_TICKS = 200L;          // 10s
    private static final long MAID_RUSH_DURATION_TICKS = 100L;          // 5s

    private static final long MIRROR_OUT_OF_COMBAT_TICKS = 240L;        // 12s
    private static final float MIRROR_SHIELD_AMOUNT = 4.0F;
    private static final long MIRROR_REFRACT_CHARGE_TICKS = 400L;       // 20s
    private static final int MIRROR_REFRACT_MAX_STACKS = 2;
    private static final long MIRROR_REFRACT_COMBO_GUARD_TICKS = 30L;   // 1.5s
    private static final double MIRROR_REFRACT_WAVE_RANGE = 3.5D;
    private static final long MIRROR_KILL_HEAL_COOLDOWN_TICKS = 60L;    // 3s

    private static final DustParticleOptions CRIMSON_DUST =
            new DustParticleOptions(new Vector3f(0.86F, 0.15F, 0.28F), 1.0F);
    private static final DustParticleOptions GOLD_DUST =
            new DustParticleOptions(new Vector3f(0.96F, 0.78F, 0.24F), 0.9F);
    private static final DustParticleOptions SAKURA_DUST =
            new DustParticleOptions(new Vector3f(0.98F, 0.62F, 0.76F), 0.95F);
    private static final DustParticleOptions ICE_CYAN_DUST =
            new DustParticleOptions(new Vector3f(0.45F, 0.92F, 0.99F), 0.85F);

    // ==================== Runtime State Maps ====================

    private record CommandMark(UUID targetUuid, long expiresAt) {
    }

    private record TimedShield(long expiresAt, float amount) {
    }

    private static final class RefractionState {
        int stacks;
        long lastChargeTick;
        long lastTriggerTick;

        RefractionState(long now) {
            this.stacks = 0;
            this.lastChargeTick = now;
            this.lastTriggerTick = -1000L;
        }
    }

    private static final Map<UUID, Long> MASTER_AURA_EXPIRY = new ConcurrentHashMap<>();
    private static final Map<UUID, WeakReference<LivingEntity>> MASTER_AURA_TARGETS = new ConcurrentHashMap<>();
    private static final Map<UUID, CommandMark> MASTER_COMMAND_MARKS = new ConcurrentHashMap<>();
    private static final Map<String, Long> MASTER_MARK_HEAL_CD = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> MASTER_GUARD_SAVE_CD = new ConcurrentHashMap<>();
    private static final Map<UUID, TimedShield> MASTER_GUARD_SHIELD = new ConcurrentHashMap<>();

    private static final Map<UUID, Float> MAID_LAST_EXHAUSTION = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> MAID_RUSH_CD = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> MAID_GUARD_ATK_EXPIRY = new ConcurrentHashMap<>();

    private static final Map<UUID, Long> MIRROR_LAST_COMBAT = new ConcurrentHashMap<>();
    private static final Set<UUID> MIRROR_SHIELD_ACTIVE = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, RefractionState> MIRROR_REFRACTION = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> MIRROR_KILL_HEAL_CD = new ConcurrentHashMap<>();

    private static final ThreadLocal<Boolean> IN_MIRROR_REFLECT = ThreadLocal.withInitial(() -> Boolean.FALSE);

    // ==================== Shared Set & Identity Helpers ====================

    public static int countSetPieces(@Nullable Player player, CompanionArmorSet set) {
        return CompanionArmorItem.countWornPieces(player, set);
    }

    public static boolean isMasterIdentityActive(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server != null) {
            for (PlayerMaidSavedData.MaidEntry entry : PlayerMaidSavedData.get(server).getAllEntries().values()) {
                if (player.getUUID().equals(entry.masterUuid()) && !entry.maidUuid().equals(player.getUUID())) {
                    return true;
                }
            }
            for (ServerPlayer other : server.getPlayerList().getPlayers()) {
                if (other != player && MaidRelationManager.isDirectMaster(player, other)) {
                    return true;
                }
            }
        }
        int tlmCount = player.getCapability(MaidNumCapabilityProvider.MAID_NUM_CAP)
                .map(MaidNumCapability::get)
                .orElse(0);
        if (tlmCount > 0) {
            return true;
        }
        return !player.serverLevel().getEntitiesOfClass(
                EntityMaid.class,
                player.getBoundingBox().inflate(32.0D),
                maid -> maid.isAlive() && maid.isOwnedBy(player)
        ).isEmpty();
    }

    public static boolean isOathMaidIdentityActive(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        return MaidRelationManager.getRelation(player).hasMaster() && !MaidRelationManager.isSelfContract(player);
    }

    public static boolean isWaterMirrorIdentityActive(@Nullable Player player) {
        return MaidRelationManager.isSelfContract(player);
    }

    /**
     * Used by {@link FavorabilityManager} to shorten favorability cooldowns by 20% when
     * a contracted player maid wears Oath Maid 2pc within 24 blocks of an online master.
     */
    public static boolean hasOathMaidFavorabilityCooldownBonus(ServerPlayer maid) {
        if (!isOathMaidIdentityActive(maid) || countSetPieces(maid, CompanionArmorSet.OATH_MAID) < 2) {
            return false;
        }
        return findNearestOnlineSuperiorMaster(maid, 24.0D) != null;
    }

    // ==================== Server & Player Tick Maintenance ====================

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        long owNow = server.overworld().getGameTime();
        if (owNow % 10L != 0L) {
            return;
        }

        // 1. Master 2pc aura refresh (24 blocks)
        for (ServerPlayer master : server.getPlayerList().getPlayers()) {
            if (!master.isAlive() || master.isSpectator()) {
                continue;
            }
            if (countSetPieces(master, CompanionArmorSet.CONTRACT_MASTER) >= 2 && isMasterIdentityActive(master)) {
                applyMasterAuraAround(master, owNow);
            }
        }

        // 2. Sweep expired Master 2pc auras (removed within <= 1s of leaving range or unequipping)
        Iterator<Map.Entry<UUID, Long>> auraIt = MASTER_AURA_EXPIRY.entrySet().iterator();
        while (auraIt.hasNext()) {
            Map.Entry<UUID, Long> entry = auraIt.next();
            if (owNow >= entry.getValue()) {
                UUID targetUuid = entry.getKey();
                auraIt.remove();
                WeakReference<LivingEntity> ref = MASTER_AURA_TARGETS.remove(targetUuid);
                LivingEntity target = ref != null ? ref.get() : null;
                if (target == null) {
                    target = server.getPlayerList().getPlayer(targetUuid);
                }
                if (target != null) {
                    removeModifier(target.getAttribute(Attributes.MOVEMENT_SPEED), MASTER_AURA_SPEED_UUID);
                    removeModifier(target.getAttribute(Attributes.ATTACK_DAMAGE), MASTER_AURA_ATTACK_UUID);
                }
            }
        }

        // 3. Prune stale command marks and heal cooldowns
        MASTER_COMMAND_MARKS.entrySet().removeIf(e -> owNow >= e.getValue().expiresAt());
        MASTER_MARK_HEAL_CD.entrySet().removeIf(e -> owNow >= e.getValue());
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        long owNow = server.overworld().getGameTime();
        UUID uuid = player.getUUID();

        // Check Master 4pc timed absorption shield expiration
        TimedShield timedShield = MASTER_GUARD_SHIELD.get(uuid);
        if (timedShield != null && owNow >= timedShield.expiresAt()) {
            MASTER_GUARD_SHIELD.remove(uuid);
            if (!player.hasEffect(MobEffects.ABSORPTION)) {
                float minKeep = MIRROR_SHIELD_ACTIVE.contains(uuid) ? MIRROR_SHIELD_AMOUNT : 0.0F;
                float reduced = Math.max(minKeep, player.getAbsorptionAmount() - timedShield.amount());
                player.setAbsorptionAmount(reduced);
            }
        }

        // Clean up Master 2pc aura if this player is no longer covered
        Long auraExpiry = MASTER_AURA_EXPIRY.get(uuid);
        if (auraExpiry == null || owNow >= auraExpiry) {
            removeModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), MASTER_AURA_SPEED_UUID);
            removeModifier(player.getAttribute(Attributes.ATTACK_DAMAGE), MASTER_AURA_ATTACK_UUID);
        }

        tickOathMaidArmor(player, owNow);
        tickWaterMirrorArmor(player, owNow);
    }

    private static void applyMasterAuraAround(ServerPlayer master, long owNow) {
        ServerLevel level = master.serverLevel();
        double rangeSqr = MASTER_AURA_RANGE * MASTER_AURA_RANGE;
        long expiry = owNow + 20L;

        for (ServerPlayer other : level.players()) {
            if (other != master && other.isAlive() && !other.isSpectator()
                    && other.distanceToSqr(master) <= rangeSqr
                    && MaidRelationManager.isSuperiorMaster(master, other)) {
                refreshMasterAuraOn(other, expiry);
            }
        }

        AABB box = master.getBoundingBox().inflate(MASTER_AURA_RANGE);
        for (EntityMaid maid : level.getEntitiesOfClass(EntityMaid.class, box, m -> m.isAlive() && m.isOwnedBy(master))) {
            if (maid.distanceToSqr(master) <= rangeSqr) {
                refreshMasterAuraOn(maid, expiry);
            }
        }
    }

    private static void refreshMasterAuraOn(LivingEntity entity, long expiry) {
        syncTransientModifier(
                entity.getAttribute(Attributes.MOVEMENT_SPEED),
                MASTER_AURA_SPEED_UUID,
                MASTER_AURA_SPEED_NAME,
                0.08D,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
        syncTransientModifier(
                entity.getAttribute(Attributes.ATTACK_DAMAGE),
                MASTER_AURA_ATTACK_UUID,
                MASTER_AURA_ATTACK_NAME,
                1.5D,
                AttributeModifier.Operation.ADDITION
        );
        MASTER_AURA_EXPIRY.put(entity.getUUID(), expiry);
        MASTER_AURA_TARGETS.put(entity.getUUID(), new WeakReference<>(entity));
    }

    private static void tickOathMaidArmor(ServerPlayer player, long owNow) {
        UUID uuid = player.getUUID();
        boolean maidIdentity = isOathMaidIdentityActive(player);
        int pieces = maidIdentity ? countSetPieces(player, CompanionArmorSet.OATH_MAID) : 0;
        boolean hasTwo = pieces >= 2 && player.isAlive() && !player.isSpectator();
        boolean hasFour = pieces >= 4 && player.isAlive() && !player.isSpectator();

        // 2-piece: Speed +10%, Haste I, -25% hunger exhaustion
        if (hasTwo) {
            syncTransientModifier(
                    player.getAttribute(Attributes.MOVEMENT_SPEED),
                    MAID_SPEED_UUID,
                    MAID_SPEED_NAME,
                    0.10D,
                    AttributeModifier.Operation.MULTIPLY_TOTAL
            );
            if (owNow % 20L == 0L) {
                player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 45, 0, true, false, true));
            }
            FoodData food = player.getFoodData();
            float currentExhaustion = food.getExhaustionLevel();
            Float prevExhaustion = MAID_LAST_EXHAUSTION.get(uuid);
            if (prevExhaustion != null && currentExhaustion > prevExhaustion) {
                float delta = currentExhaustion - prevExhaustion;
                if (delta > 0.0F && delta < 4.0F) {
                    currentExhaustion = Math.max(0.0F, currentExhaustion - delta * 0.25F);
                    food.setExhaustion(currentExhaustion);
                }
            }
            MAID_LAST_EXHAUSTION.put(uuid, currentExhaustion);
        } else {
            removeModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), MAID_SPEED_UUID);
            MAID_LAST_EXHAUSTION.remove(uuid);
        }

        // 4-piece: temporary Rush attack bonus expiry
        Long guardAtkExpiry = MAID_GUARD_ATK_EXPIRY.get(uuid);
        if (hasFour && guardAtkExpiry != null && owNow < guardAtkExpiry) {
            syncTransientModifier(
                    player.getAttribute(Attributes.ATTACK_DAMAGE),
                    MAID_GUARD_ATTACK_UUID,
                    MAID_GUARD_ATTACK_NAME,
                    0.20D,
                    AttributeModifier.Operation.MULTIPLY_TOTAL
            );
        } else {
            if (guardAtkExpiry != null) {
                MAID_GUARD_ATK_EXPIRY.remove(uuid);
            }
            removeModifier(player.getAttribute(Attributes.ATTACK_DAMAGE), MAID_GUARD_ATTACK_UUID);
        }

        // 4-piece: Attendance Blessing (within 16 blocks of online master) & Loot Magnetism (within 6 blocks of master)
        if (hasFour) {
            ServerPlayer nearbyMaster = findNearestOnlineSuperiorMaster(player, MAID_ATTEND_RANGE);
            if (nearbyMaster != null) {
                syncTransientModifier(
                        player.getAttribute(Attributes.ARMOR_TOUGHNESS),
                        MAID_TOUGHNESS_UUID,
                        MAID_TOUGHNESS_NAME,
                        2.0D,
                        AttributeModifier.Operation.ADDITION
                );
                if (owNow % 80L == 0L && player.getHealth() < player.getMaxHealth()) {
                    player.heal(1.0F);
                }
            } else {
                removeModifier(player.getAttribute(Attributes.ARMOR_TOUGHNESS), MAID_TOUGHNESS_UUID);
            }

            if (owNow % 10L == 0L) {
                ServerPlayer masterForLoot = nearbyMaster != null
                        ? nearbyMaster
                        : findNearestOnlineSuperiorMaster(player, 32.0D);
                if (masterForLoot != null && masterForLoot.isAlive() && !masterForLoot.isSpectator()) {
                    pullLootTowardMaster(masterForLoot);
                }
            }
        } else {
            removeModifier(player.getAttribute(Attributes.ARMOR_TOUGHNESS), MAID_TOUGHNESS_UUID);
        }
    }

    private static void pullLootTowardMaster(ServerPlayer master) {
        ServerLevel level = master.serverLevel();
        AABB box = master.getBoundingBox().inflate(MAID_LOOT_PULL_RANGE);
        Vec3 target = master.position().add(0.0D, 0.55D, 0.0D);
        double maxDistSqr = MAID_LOOT_PULL_RANGE * MAID_LOOT_PULL_RANGE;

        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, box, e -> e.isAlive() && !e.hasPickUpDelay())) {
            Vec3 diff = target.subtract(item.position());
            double distSqr = diff.lengthSqr();
            if (distSqr > 0.04D && distSqr <= maxDistSqr) {
                Vec3 pull = diff.normalize().scale(0.28D);
                item.setDeltaMovement(item.getDeltaMovement().scale(0.5D).add(pull));
                item.hurtMarked = true;
            }
        }

        for (ExperienceOrb orb : level.getEntitiesOfClass(ExperienceOrb.class, box, Entity::isAlive)) {
            Vec3 diff = target.subtract(orb.position());
            double distSqr = diff.lengthSqr();
            if (distSqr > 0.04D && distSqr <= maxDistSqr) {
                Vec3 pull = diff.normalize().scale(0.30D);
                orb.setDeltaMovement(orb.getDeltaMovement().scale(0.5D).add(pull));
                orb.hurtMarked = true;
            }
        }
    }

    private static void tickWaterMirrorArmor(ServerPlayer player, long owNow) {
        UUID uuid = player.getUUID();
        boolean mirrorIdentity = isWaterMirrorIdentityActive(player);
        int pieces = mirrorIdentity ? countSetPieces(player, CompanionArmorSet.WATER_MIRROR) : 0;
        boolean hasTwo = pieces >= 2 && player.isAlive() && !player.isSpectator();
        boolean hasFour = pieces >= 4 && player.isAlive() && !player.isSpectator();

        if (hasTwo) {
            if (owNow % 20L == 0L) {
                player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 45, 0, true, false, true));
            }

            // +10% speed in water or rain
            if (player.isInWaterOrRain()) {
                syncTransientModifier(
                        player.getAttribute(Attributes.MOVEMENT_SPEED),
                        MIRROR_WET_SPEED_UUID,
                        MIRROR_WET_SPEED_NAME,
                        0.10D,
                        AttributeModifier.Operation.MULTIPLY_TOTAL
                );
            } else {
                removeModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), MIRROR_WET_SPEED_UUID);
            }

            // Favorability scaling: Lv.1 +5%, Lv.2 +8%, Lv.3 +12% movement & attack speed
            int favLevel = FavorabilityManager.getLevel(MaidRelationManager.getRelation(player).favorability());
            double favBonus = switch (favLevel) {
                case 1 -> 0.05D;
                case 2 -> 0.08D;
                case 3 -> 0.12D;
                default -> 0.0D;
            };
            if (favBonus > 0.0D) {
                syncTransientModifier(
                        player.getAttribute(Attributes.MOVEMENT_SPEED),
                        MIRROR_FAV_SPEED_UUID,
                        MIRROR_FAV_SPEED_NAME,
                        favBonus,
                        AttributeModifier.Operation.MULTIPLY_TOTAL
                );
                syncTransientModifier(
                        player.getAttribute(Attributes.ATTACK_SPEED),
                        MIRROR_FAV_ATTACK_SPEED_UUID,
                        MIRROR_FAV_ATTACK_SPEED_NAME,
                        favBonus,
                        AttributeModifier.Operation.MULTIPLY_TOTAL
                );
            } else {
                removeModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), MIRROR_FAV_SPEED_UUID);
                removeModifier(player.getAttribute(Attributes.ATTACK_SPEED), MIRROR_FAV_ATTACK_SPEED_UUID);
            }

            // Out-of-combat 4.0F water mirror shield after 12s (240t)
            long lastCombat = MIRROR_LAST_COMBAT.getOrDefault(uuid, owNow - MIRROR_OUT_OF_COMBAT_TICKS);
            if (owNow - lastCombat >= MIRROR_OUT_OF_COMBAT_TICKS) {
                if (player.getAbsorptionAmount() < MIRROR_SHIELD_AMOUNT) {
                    player.setAbsorptionAmount(MIRROR_SHIELD_AMOUNT);
                }
                MIRROR_SHIELD_ACTIVE.add(uuid);
            }
        } else {
            removeModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), MIRROR_WET_SPEED_UUID);
            removeModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), MIRROR_FAV_SPEED_UUID);
            removeModifier(player.getAttribute(Attributes.ATTACK_SPEED), MIRROR_FAV_ATTACK_SPEED_UUID);
            if (MIRROR_SHIELD_ACTIVE.remove(uuid) && !player.hasEffect(MobEffects.ABSORPTION)) {
                TimedShield masterShield = MASTER_GUARD_SHIELD.get(uuid);
                float keep = (masterShield != null && owNow < masterShield.expiresAt()) ? masterShield.amount() : 0.0F;
                player.setAbsorptionAmount(Math.max(keep, player.getAbsorptionAmount() - MIRROR_SHIELD_AMOUNT));
            }
        }

        // 4-piece: Water Mirror Refraction stack charging & ambient particle indicator
        if (hasFour) {
            RefractionState state = MIRROR_REFRACTION.computeIfAbsent(uuid, k -> new RefractionState(owNow));
            if (state.stacks >= MIRROR_REFRACT_MAX_STACKS) {
                state.lastChargeTick = owNow;
            } else if (owNow - state.lastChargeTick >= MIRROR_REFRACT_CHARGE_TICKS) {
                state.stacks++;
                state.lastChargeTick = owNow;
            }

            if (state.stacks > 0 && owNow % 10L == 0L) {
                ServerLevel level = player.serverLevel();
                double baseAngle = (owNow * 0.18D) % (Math.PI * 2.0D);
                for (int i = 0; i < state.stacks; i++) {
                    double angle = baseAngle + i * Math.PI;
                    double px = player.getX() + Math.cos(angle) * 0.65D;
                    double py = player.getY() + 0.35D + i * 0.32D;
                    double pz = player.getZ() + Math.sin(angle) * 0.65D;
                    level.sendParticles(
                            i == 0 ? ICE_CYAN_DUST : ParticleTypes.END_ROD,
                            px, py, pz,
                            1,
                            0.04D, 0.04D, 0.04D,
                            0.005D
                    );
                }
            }
        } else {
            MIRROR_REFRACTION.remove(uuid);
        }
    }

    // ==================== Underwater Mining Speed (Water Mirror 2pc) ====================

    @SubscribeEvent
    public void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        if (!player.isEyeInFluid(FluidTags.WATER)) {
            return;
        }
        if (!isWaterMirrorIdentityActive(player) || countSetPieces(player, CompanionArmorSet.WATER_MIRROR) < 2) {
            return;
        }
        float speed = event.getNewSpeed();
        if (!EnchantmentHelper.hasAquaAffinity(player)) {
            speed *= 5.0F;
        }
        if (!player.onGround()) {
            speed *= 2.5F;
        }
        event.setNewSpeed(speed);
    }

    // ==================== Incoming Damage: Master 2pc DR, Master 4pc Mark, Water Mirror 4pc Refraction ====================

    @SubscribeEvent
    public void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || event.getAmount() <= 0.0F) {
            return;
        }
        MinecraftServer server = victim.getServer();
        if (server == null) {
            return;
        }
        long owNow = server.overworld().getGameTime();
        DamageSource source = event.getSource();
        Entity attackerEntity = source.getEntity();

        // Track combat timestamp for Water Mirror out-of-combat shield
        if (victim instanceof ServerPlayer victimPlayer) {
            MIRROR_LAST_COMBAT.put(victimPlayer.getUUID(), owNow);
        }
        if (attackerEntity instanceof ServerPlayer attackerPlayer) {
            MIRROR_LAST_COMBAT.put(attackerPlayer.getUUID(), owNow);
        }

        // 1. Master 4pc Command Mark: owned maid dealing damage to master's marked target (+25% dmg + 1.0F dual heal per 2s)
        if (attackerEntity instanceof LivingEntity attackerLiving && attackerLiving != victim) {
            handleMasterCommandMarkBonus(server, attackerLiving, victim, event, owNow);
        }

        // 2. Master 2pc: Nearby maid favorability-scaled damage reduction (4% / 8% / 12% / 15%)
        if (victim instanceof ServerPlayer master
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && countSetPieces(master, CompanionArmorSet.CONTRACT_MASTER) >= 2
                && isMasterIdentityActive(master)) {
            int maxFavLevel = findMaxNearbyMaidFavorabilityLevel(master, MASTER_AURA_RANGE);
            if (maxFavLevel >= 0) {
                float reduction = switch (maxFavLevel) {
                    case 1 -> 0.08F;
                    case 2 -> 0.12F;
                    case 3 -> 0.15F;
                    default -> 0.04F;
                };
                event.setAmount(event.getAmount() * (1.0F - reduction));
            }
        }

        // 3. Water Mirror 4pc: Water Mirror Refraction (-35% dmg + 35% magic reflect + 3.5-block slow wave)
        if (victim instanceof ServerPlayer mirrorPlayer
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && !Boolean.TRUE.equals(IN_MIRROR_REFLECT.get())
                && isWaterMirrorIdentityActive(mirrorPlayer)
                && countSetPieces(mirrorPlayer, CompanionArmorSet.WATER_MIRROR) >= 4) {
            RefractionState state = MIRROR_REFRACTION.get(mirrorPlayer.getUUID());
            if (state != null && state.stacks > 0
                    && (owNow - state.lastTriggerTick) >= MIRROR_REFRACT_COMBO_GUARD_TICKS) {
                triggerWaterMirrorRefraction(mirrorPlayer, source, event, state, owNow);
            }
        }
    }

    private static void handleMasterCommandMarkBonus(
            MinecraftServer server,
            LivingEntity attacker,
            LivingEntity victim,
            LivingHurtEvent event,
            long owNow
    ) {
        List<ServerPlayer> candidateMasters = collectOnlineMastersOf(server, attacker);
        for (ServerPlayer master : candidateMasters) {
            if (!master.isAlive()
                    || countSetPieces(master, CompanionArmorSet.CONTRACT_MASTER) < 4
                    || !isMasterIdentityActive(master)) {
                continue;
            }
            CommandMark mark = MASTER_COMMAND_MARKS.get(master.getUUID());
            if (mark == null || owNow >= mark.expiresAt() || !mark.targetUuid().equals(victim.getUUID())) {
                continue;
            }
            // +25% damage
            event.setAmount(event.getAmount() * 1.25F);

            // Heal both master and maid by 1.0F at most once every 2s per target
            String cdKey = master.getUUID() + ":" + victim.getUUID();
            Long readyAt = MASTER_MARK_HEAL_CD.get(cdKey);
            if (readyAt == null || owNow >= readyAt) {
                MASTER_MARK_HEAL_CD.put(cdKey, owNow + MASTER_MARK_HEAL_COOLDOWN_TICKS);
                if (master.isAlive()) {
                    master.heal(1.0F);
                }
                if (attacker.isAlive()) {
                    attacker.heal(1.0F);
                }
            }
            return;
        }
    }

    private static int findMaxNearbyMaidFavorabilityLevel(ServerPlayer master, double range) {
        ServerLevel level = master.serverLevel();
        double rangeSqr = range * range;
        int bestLevel = -1;

        for (ServerPlayer other : level.players()) {
            if (other != master && other.isAlive() && !other.isSpectator()
                    && other.distanceToSqr(master) <= rangeSqr
                    && MaidRelationManager.isSuperiorMaster(master, other)) {
                int lv = FavorabilityManager.getLevel(MaidRelationManager.getRelation(other).favorability());
                if (lv > bestLevel) {
                    bestLevel = lv;
                }
            }
        }

        AABB box = master.getBoundingBox().inflate(range);
        for (EntityMaid maid : level.getEntitiesOfClass(EntityMaid.class, box, m -> m.isAlive() && m.isOwnedBy(master))) {
            if (maid.distanceToSqr(master) <= rangeSqr) {
                int lv = FavorabilityManager.getLevel(maid.getFavorability());
                if (lv > bestLevel) {
                    bestLevel = lv;
                }
            }
        }
        return bestLevel;
    }

    private static void triggerWaterMirrorRefraction(
            ServerPlayer player,
            DamageSource source,
            LivingHurtEvent event,
            RefractionState state,
            long owNow
    ) {
        boolean wasFull = state.stacks >= MIRROR_REFRACT_MAX_STACKS;
        state.stacks = Math.max(0, state.stacks - 1);
        if (wasFull) {
            state.lastChargeTick = owNow;
        }
        state.lastTriggerTick = owNow;

        float originalDamage = event.getAmount();
        event.setAmount(originalDamage * 0.65F);

        ServerLevel level = player.serverLevel();

        // Reflect 35% of original damage as magic damage with recursion guard
        if (source.getEntity() instanceof LivingEntity attacker && attacker != player && attacker.isAlive()) {
            IN_MIRROR_REFLECT.set(Boolean.TRUE);
            try {
                attacker.hurt(level.damageSources().magic(), originalDamage * 0.35F);
            } finally {
                IN_MIRROR_REFLECT.remove();
            }
        }

        // 3.5-block water-wave ring particles
        for (int i = 0; i < 20; i++) {
            double angle = (Math.PI * 2.0D * i) / 20.0D;
            double rx = player.getX() + Math.cos(angle) * 2.2D;
            double rz = player.getZ() + Math.sin(angle) * 2.2D;
            level.sendParticles(ParticleTypes.SPLASH, rx, player.getY() + 0.6D, rz, 2, 0.2D, 0.2D, 0.2D, 0.08D);
            if (i % 2 == 0) {
                level.sendParticles(ICE_CYAN_DUST, rx, player.getY() + 0.8D, rz, 1, 0.1D, 0.1D, 0.1D, 0.02D);
            }
        }

        // Gentle knockback & Slowness I (2s) to hostiles within 3.5 blocks
        AABB waveBox = player.getBoundingBox().inflate(MIRROR_REFRACT_WAVE_RANGE);
        double waveRangeSqr = MIRROR_REFRACT_WAVE_RANGE * MIRROR_REFRACT_WAVE_RANGE;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, waveBox, e -> e instanceof Enemy && e.isAlive())) {
            if (target.distanceToSqr(player) <= waveRangeSqr) {
                Vec3 away = target.position().subtract(player.position());
                double horizLen = Math.hypot(away.x, away.z);
                if (horizLen > 1.0E-4D) {
                    target.push((away.x / horizLen) * 0.45D, 0.18D, (away.z / horizLen) * 0.45D);
                    target.hurtMarked = true;
                }
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 0));
            }
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F, 1.35F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.7F, 1.2F);
    }

    // ==================== Post-Damage: Master 4pc Mark Application & Maid 4pc Rush ====================

    @SubscribeEvent
    public void onLivingDamage(LivingDamageEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) {
            return;
        }
        MinecraftServer server = victim.getServer();
        if (server == null) {
            return;
        }
        long owNow = server.overworld().getGameTime();

        // 1. Master 4pc: apply/refresh Command Mark on non-friendly target
        Entity attacker = event.getSource().getEntity();
        if (attacker instanceof ServerPlayer master
                && victim != master
                && victim.isAlive()
                && !isOwnedMaidOf(master, victim)
                && countSetPieces(master, CompanionArmorSet.CONTRACT_MASTER) >= 4
                && isMasterIdentityActive(master)) {
            MASTER_COMMAND_MARKS.put(master.getUUID(), new CommandMark(victim.getUUID(), owNow + MASTER_MARK_DURATION_TICKS));
            ServerLevel level = master.serverLevel();
            level.sendParticles(
                    CRIMSON_DUST,
                    victim.getX(), victim.getY() + victim.getBbHeight() * 0.65D, victim.getZ(),
                    6, 0.3D, 0.3D, 0.3D, 0.02D
            );
            level.sendParticles(
                    GOLD_DUST,
                    victim.getX(), victim.getY() + victim.getBbHeight() * 0.85D, victim.getZ(),
                    4, 0.25D, 0.2D, 0.25D, 0.02D
            );
        }

        // 2. Oath Maid 4pc: Rush to Master's Aid when master takes damage
        if (victim instanceof ServerPlayer master && master.isAlive()) {
            ServerLevel level = master.serverLevel();
            double rangeSqr = MAID_RUSH_RANGE * MAID_RUSH_RANGE;
            for (ServerPlayer maid : level.players()) {
                if (maid == master || !maid.isAlive() || maid.isSpectator()) {
                    continue;
                }
                if (maid.distanceToSqr(master) > rangeSqr) {
                    continue;
                }
                if (!MaidRelationManager.isSuperiorMaster(master, maid)
                        || !isOathMaidIdentityActive(maid)
                        || countSetPieces(maid, CompanionArmorSet.OATH_MAID) < 4) {
                    continue;
                }
                Long cdUntil = MAID_RUSH_CD.get(maid.getUUID());
                if (cdUntil != null && owNow < cdUntil) {
                    continue;
                }
                MAID_RUSH_CD.put(maid.getUUID(), owNow + MAID_RUSH_COOLDOWN_TICKS);
                maid.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, (int) MAID_RUSH_DURATION_TICKS, 1));
                MAID_GUARD_ATK_EXPIRY.put(maid.getUUID(), owNow + MAID_RUSH_DURATION_TICKS);
                syncTransientModifier(
                        maid.getAttribute(Attributes.ATTACK_DAMAGE),
                        MAID_GUARD_ATTACK_UUID,
                        MAID_GUARD_ATTACK_NAME,
                        0.20D,
                        AttributeModifier.Operation.MULTIPLY_TOTAL
                );
                level.sendParticles(
                        SAKURA_DUST,
                        maid.getX(), maid.getY() + 1.0D, maid.getZ(),
                        10, 0.35D, 0.45D, 0.35D, 0.04D
                );
            }
        }
    }

    // ==================== Death Events: Master 4pc Guard Save & Water Mirror 4pc Solo Sustain ====================

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled()) {
            return;
        }
        LivingEntity dying = event.getEntity();
        if (dying.level().isClientSide()) {
            return;
        }
        MinecraftServer server = dying.getServer();
        if (server == null) {
            return;
        }
        long owNow = server.overworld().getGameTime();

        // 1. Master 4pc: Escort Ward (save master from fatal blow if an owned maid is within 16 blocks; 120s CD)
        if (dying instanceof ServerPlayer master
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && countSetPieces(master, CompanionArmorSet.CONTRACT_MASTER) >= 4
                && isMasterIdentityActive(master)) {
            Long cdUntil = MASTER_GUARD_SAVE_CD.get(master.getUUID());
            if (cdUntil == null || owNow >= cdUntil) {
                LivingEntity guardian = findNearestOwnedMaidForSave(master, MASTER_GUARD_SAVE_RANGE);
                if (guardian != null) {
                    event.setCanceled(true);
                    MASTER_GUARD_SAVE_CD.put(master.getUUID(), owNow + MASTER_GUARD_SAVE_COOLDOWN_TICKS);

                    master.setHealth(Math.max(2.0F, master.getHealth()));
                    master.setAbsorptionAmount(Math.max(master.getAbsorptionAmount(), MASTER_SHIELD_AMOUNT));
                    MASTER_GUARD_SHIELD.put(master.getUUID(), new TimedShield(owNow + MASTER_SHIELD_DURATION_TICKS, MASTER_SHIELD_AMOUNT));
                    master.invulnerableTime = 20;

                    // Gently teleport guardian to a safe spot within 2 blocks of master and grant Resistance I (4s)
                    teleportGuardianNearMaster(guardian, master);
                    guardian.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 80, 0));

                    ServerLevel level = master.serverLevel();
                    level.playSound(null, master.getX(), master.getY(), master.getZ(),
                            SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.0F, 1.1F);
                    level.playSound(null, master.getX(), master.getY(), master.getZ(),
                            SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.55F, 1.25F);
                    level.sendParticles(CRIMSON_DUST, master.getX(), master.getY() + 1.0D, master.getZ(),
                            18, 0.6D, 0.7D, 0.6D, 0.06D);
                    level.sendParticles(GOLD_DUST, master.getX(), master.getY() + 1.1D, master.getZ(),
                            14, 0.55D, 0.65D, 0.55D, 0.05D);

                    String guardianName = guardian.getDisplayName().getString();
                    master.displayClientMessage(
                            Component.translatable("message.companion_contract.armor.master_guard_saved", guardianName)
                                    .withStyle(ChatFormatting.GOLD),
                            true
                    );
                    if (guardian instanceof ServerPlayer guardianPlayer) {
                        guardianPlayer.displayClientMessage(
                                Component.translatable(
                                        "message.companion_contract.armor.maid_guard_triggered",
                                        master.getGameProfile().getName()
                                ).withStyle(ChatFormatting.LIGHT_PURPLE),
                                true
                        );
                    }
                    return;
                }
            }
        }

        // 2. Water Mirror 4pc: Solo Sustain (kill Enemy -> +2.0F HP, +2 food, +0.4F saturation; 3s CD)
        if (dying instanceof Enemy && event.getSource().getEntity() instanceof ServerPlayer killer) {
            if (killer.isAlive()
                    && isWaterMirrorIdentityActive(killer)
                    && countSetPieces(killer, CompanionArmorSet.WATER_MIRROR) >= 4) {
                Long cdUntil = MIRROR_KILL_HEAL_CD.get(killer.getUUID());
                if (cdUntil == null || owNow >= cdUntil) {
                    MIRROR_KILL_HEAL_CD.put(killer.getUUID(), owNow + MIRROR_KILL_HEAL_COOLDOWN_TICKS);
                    killer.heal(2.0F);
                    FoodData food = killer.getFoodData();
                    int nextFood = Math.min(20, food.getFoodLevel() + 2);
                    food.setFoodLevel(nextFood);
                    food.setSaturation(Math.min((float) nextFood, food.getSaturationLevel() + 0.4F));
                }
            }
        }
    }

    // ==================== Helper Methods ====================

    @Nullable
    private static ServerPlayer findNearestOnlineSuperiorMaster(ServerPlayer maid, double range) {
        ServerLevel level = maid.serverLevel();
        double bestDistSqr = range * range;
        ServerPlayer best = null;
        for (ServerPlayer other : level.players()) {
            if (other == maid || !other.isAlive() || other.isSpectator()) {
                continue;
            }
            if (MaidRelationManager.isSuperiorMaster(other, maid)) {
                double distSqr = other.distanceToSqr(maid);
                if (distSqr <= bestDistSqr) {
                    bestDistSqr = distSqr;
                    best = other;
                }
            }
        }
        return best;
    }

    private static List<ServerPlayer> collectOnlineMastersOf(MinecraftServer server, LivingEntity entity) {
        List<ServerPlayer> result = new ArrayList<>();
        if (entity instanceof ServerPlayer maidPlayer) {
            for (ServerPlayer candidate : server.getPlayerList().getPlayers()) {
                if (candidate != maidPlayer && MaidRelationManager.isSuperiorMaster(candidate, maidPlayer)) {
                    result.add(candidate);
                }
            }
        } else if (entity instanceof EntityMaid tlmMaid) {
            LivingEntity owner = tlmMaid.getOwner();
            if (owner instanceof ServerPlayer ownerPlayer) {
                result.add(ownerPlayer);
            }
        }
        return result;
    }

    private static boolean isOwnedMaidOf(ServerPlayer master, LivingEntity target) {
        if (target instanceof ServerPlayer otherPlayer) {
            return otherPlayer != master && MaidRelationManager.isSuperiorMaster(master, otherPlayer);
        }
        if (target instanceof EntityMaid tlmMaid) {
            return tlmMaid.isOwnedBy(master);
        }
        return false;
    }

    @Nullable
    private static LivingEntity findNearestOwnedMaidForSave(ServerPlayer master, double range) {
        ServerLevel level = master.serverLevel();
        double maxDistSqr = range * range;

        // Priority 1: nearest alive contracted player maid
        ServerPlayer bestPlayerMaid = null;
        double bestPlayerDist = maxDistSqr;
        for (ServerPlayer other : level.players()) {
            if (other == master || !other.isAlive() || other.isSpectator()) {
                continue;
            }
            if (MaidRelationManager.isSuperiorMaster(master, other)) {
                double distSqr = other.distanceToSqr(master);
                if (distSqr <= bestPlayerDist) {
                    bestPlayerDist = distSqr;
                    bestPlayerMaid = other;
                }
            }
        }
        if (bestPlayerMaid != null) {
            return bestPlayerMaid;
        }

        // Priority 2: nearest alive TLM EntityMaid
        EntityMaid bestTlmMaid = null;
        double bestTlmDist = maxDistSqr;
        AABB box = master.getBoundingBox().inflate(range);
        for (EntityMaid maid : level.getEntitiesOfClass(EntityMaid.class, box, m -> m.isAlive() && m.isOwnedBy(master))) {
            double distSqr = maid.distanceToSqr(master);
            if (distSqr <= bestTlmDist) {
                bestTlmDist = distSqr;
                bestTlmMaid = maid;
            }
        }
        return bestTlmMaid;
    }

    private static void teleportGuardianNearMaster(LivingEntity guardian, ServerPlayer master) {
        ServerLevel level = master.serverLevel();
        BlockPos center = master.blockPosition();
        int[][] offsets = {
                {1, 0}, {-1, 0}, {0, 1}, {0, -1},
                {2, 0}, {-2, 0}, {0, 2}, {0, -2},
                {1, 1}, {-1, 1}, {1, -1}, {-1, -1}
        };
        for (int[] off : offsets) {
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos candidate = center.offset(off[0], dy, off[1]);
                if (isSafeTeleportSpot(level, candidate)) {
                    double tx = candidate.getX() + 0.5D;
                    double ty = candidate.getY();
                    double tz = candidate.getZ() + 0.5D;
                    if (guardian instanceof ServerPlayer gp) {
                        gp.teleportTo(level, tx, ty, tz, gp.getYRot(), gp.getXRot());
                    } else {
                        guardian.teleportTo(tx, ty, tz);
                    }
                    return;
                }
            }
        }
        if (guardian instanceof ServerPlayer gp) {
            gp.teleportTo(level, master.getX(), master.getY(), master.getZ(), gp.getYRot(), gp.getXRot());
        } else {
            guardian.teleportTo(master.getX(), master.getY(), master.getZ());
        }
    }

    private static boolean isSafeTeleportSpot(ServerLevel level, BlockPos feetPos) {
        BlockPos below = feetPos.below();
        BlockPos head = feetPos.above();
        return !level.getBlockState(below).getCollisionShape(level, below).isEmpty()
                && level.getBlockState(feetPos).getCollisionShape(level, feetPos).isEmpty()
                && level.getBlockState(head).getCollisionShape(level, head).isEmpty();
    }

    private static void syncTransientModifier(
            @Nullable AttributeInstance attr,
            UUID uuid,
            String name,
            double amount,
            AttributeModifier.Operation operation
    ) {
        if (attr == null) {
            return;
        }
        AttributeModifier existing = attr.getModifier(uuid);
        if (existing != null) {
            if (Math.abs(existing.getAmount() - amount) < 1.0E-6D && existing.getOperation() == operation) {
                return;
            }
            attr.removeModifier(uuid);
        }
        attr.addTransientModifier(new AttributeModifier(uuid, name, amount, operation));
    }

    private static void removeModifier(@Nullable AttributeInstance attr, UUID uuid) {
        if (attr != null && attr.getModifier(uuid) != null) {
            attr.removeModifier(uuid);
        }
    }

    // ==================== Cleanup ====================

    public static void clearForPlayer(UUID uuid) {
        MASTER_AURA_EXPIRY.remove(uuid);
        MASTER_AURA_TARGETS.remove(uuid);
        MASTER_COMMAND_MARKS.remove(uuid);
        MASTER_GUARD_SAVE_CD.remove(uuid);
        MASTER_GUARD_SHIELD.remove(uuid);
        String prefix = uuid.toString() + ":";
        MASTER_MARK_HEAL_CD.keySet().removeIf(k -> k.startsWith(prefix));

        MAID_LAST_EXHAUSTION.remove(uuid);
        MAID_RUSH_CD.remove(uuid);
        MAID_GUARD_ATK_EXPIRY.remove(uuid);

        MIRROR_LAST_COMBAT.remove(uuid);
        MIRROR_SHIELD_ACTIVE.remove(uuid);
        MIRROR_REFRACTION.remove(uuid);
        MIRROR_KILL_HEAL_CD.remove(uuid);
    }

    public static void clearAll() {
        MASTER_AURA_EXPIRY.clear();
        MASTER_AURA_TARGETS.clear();
        MASTER_COMMAND_MARKS.clear();
        MASTER_MARK_HEAL_CD.clear();
        MASTER_GUARD_SAVE_CD.clear();
        MASTER_GUARD_SHIELD.clear();

        MAID_LAST_EXHAUSTION.clear();
        MAID_RUSH_CD.clear();
        MAID_GUARD_ATK_EXPIRY.clear();

        MIRROR_LAST_COMBAT.clear();
        MIRROR_SHIELD_ACTIVE.clear();
        MIRROR_REFRACTION.clear();
        MIRROR_KILL_HEAL_CD.clear();
    }
}
