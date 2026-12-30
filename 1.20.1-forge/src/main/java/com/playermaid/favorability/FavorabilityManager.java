package com.playermaid.favorability;

import com.playermaid.PlayerMaidMod;
import com.playermaid.armor.CompanionArmorHandler;
import com.playermaid.capability.MaidRelationData;
import com.playermaid.capability.PlayerMaidCapability;
import com.playermaid.data.PlayerMaidSavedData;
import com.playermaid.diary.DiaryManager;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Favorability system for contracted player maids (and Water Mirror self-contracted players),
 * faithfully aligned with Touhou Little Maid 1.5.3 thresholds, attribute bonuses, cooldown-gated
 * gain/loss sources, and stepped 12 -> 18 -> 24 -> 30 bauble slot unlocking.
 */
public final class FavorabilityManager {

    public static final int MIN_FAVORABILITY = MaidRelationData.MIN_FAVORABILITY; // 0
    public static final int MAX_FAVORABILITY = MaidRelationData.MAX_FAVORABILITY; // 384

    public static final int LEVEL_1_POINT = 64;
    public static final int LEVEL_2_POINT = 192;
    public static final int LEVEL_3_POINT = 384;

    private static final long FRAGRANT_BONUS_COOLDOWN_TICKS = 3600L;
    private static final String FRAGRANT_COOLDOWN_KEY = "FRAGRANT_INGENUITY";

    private static final UUID MAX_HEALTH_MOD_UUID =
            UUID.fromString("8f3c2a1e-5d4b-4c9a-9e7f-1a2b3c4d5e6f");
    private static final String MAX_HEALTH_MOD_NAME = PlayerMaidMod.MODID + ":favorability_max_health";

    private static final UUID ATTACK_DAMAGE_MOD_UUID =
            UUID.fromString("9a4d3b2f-6e5c-4d0b-8f1a-2b3c4d5e6f70");
    private static final String ATTACK_DAMAGE_MOD_NAME = PlayerMaidMod.MODID + ":favorability_attack_damage";

    /**
     * Favorability change sources with overworld-clock cooldowns (ticks).
     */
    public enum Source {
        FEED(1, 900L),
        WORK_MEAL(1, 3600L),
        SLEEP(2, 24000L),
        GOMOKU_WIN(8, 12000L),
        CCHESS_WIN(4, 18000L),
        WCHESS_WIN(4, 18000L),
        BOARD_GAME_COMPANION(2, 12000L),
        DEATH(-2, 12000L);

        private final int delta;
        private final long cooldownTicks;

        Source(int delta, long cooldownTicks) {
            this.delta = delta;
            this.cooldownTicks = cooldownTicks;
        }

        public int delta() {
            return this.delta;
        }

        public long cooldownTicks() {
            return this.cooldownTicks;
        }
    }

    /**
     * Per-player, per-source last trigger overworld gameTime.
     */
    private static final Map<UUID, Map<String, Long>> COOLDOWNS = new ConcurrentHashMap<>();

    private FavorabilityManager() {
    }

    // ==================== LEVEL & BONUS CURVES ====================

    public static int getLevel(int favorability) {
        if (favorability < LEVEL_1_POINT) {
            return 0;
        }
        if (favorability < LEVEL_2_POINT) {
            return 1;
        }
        if (favorability < LEVEL_3_POINT) {
            return 2;
        }
        return 3;
    }

    public static int getPointByLevel(int level) {
        return switch (level) {
            case 1 -> LEVEL_1_POINT;
            case 2 -> LEVEL_2_POINT;
            case 3 -> LEVEL_3_POINT;
            default -> level > 3 ? LEVEL_3_POINT : 0;
        };
    }

    public static int getRemainingToNextLevel(int favorability) {
        int clamped = MaidRelationData.clampFavorability(favorability);
        int level = getLevel(clamped);
        if (level >= 3) {
            return 0;
        }
        return Math.max(0, getPointByLevel(level + 1) - clamped);
    }

    public static double getHealthBonusByLevel(int level) {
        return switch (level) {
            case 1 -> 10.0D;
            case 2 -> 20.0D;
            case 3 -> 60.0D;
            default -> 0.0D;
        };
    }

    public static int getTargetHealthByLevel(int level) {
        return switch (level) {
            case 1 -> 30;
            case 2 -> 40;
            case 3 -> 80;
            default -> 20;
        };
    }

    public static double getAttackDamageBonusByLevel(int level) {
        return switch (level) {
            case 1 -> 1.0D;
            case 2 -> 2.0D;
            case 3 -> 4.0D;
            default -> 0.0D;
        };
    }

    public static int getAttackDistancePlus(int favorability) {
        if (favorability < LEVEL_1_POINT) {
            return 0;
        }
        if (favorability < LEVEL_2_POINT) {
            return 1;
        }
        if (favorability < LEVEL_3_POINT) {
            return 3;
        }
        return 5;
    }

    public static int getUnlockedBaubleSlots(int favorability) {
        return switch (getLevel(favorability)) {
            case 1 -> 18;
            case 2 -> 24;
            case 3 -> 30;
            default -> 12;
        };
    }

    public static int getRequiredLevelForSlot(int slotIndex) {
        if (slotIndex < 12) {
            return 0;
        }
        if (slotIndex < 18) {
            return 1;
        }
        if (slotIndex < 24) {
            return 2;
        }
        return 3;
    }

    public static int getEffectiveBaubleSlotCount(@Nullable Player maid) {
        if (maid == null) {
            return 0;
        }
        MaidRelationData relation = MaidRelationManager.getRelation(maid);
        if (!relation.hasMaster()) {
            return 0;
        }
        return getUnlockedBaubleSlots(relation.favorability());
    }

    // ==================== ATTRIBUTE SYNCHRONIZATION ====================

    public static void applyAttributes(ServerPlayer player) {
        MaidRelationData relation = MaidRelationManager.getRelation(player);
        int level = relation.hasMaster() ? getLevel(relation.favorability()) : 0;

        double targetHpBonus = relation.hasMaster() ? getHealthBonusByLevel(level) : 0.0D;
        double targetAtkBonus = relation.hasMaster() ? getAttackDamageBonusByLevel(level) : 0.0D;

        syncPermanentAddModifier(
                player.getAttribute(Attributes.MAX_HEALTH),
                MAX_HEALTH_MOD_UUID,
                MAX_HEALTH_MOD_NAME,
                targetHpBonus
        );
        syncPermanentAddModifier(
                player.getAttribute(Attributes.ATTACK_DAMAGE),
                ATTACK_DAMAGE_MOD_UUID,
                ATTACK_DAMAGE_MOD_NAME,
                targetAtkBonus
        );

        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    private static void syncPermanentAddModifier(
            @Nullable AttributeInstance attr,
            UUID modifierUuid,
            String modifierName,
            double targetValue
    ) {
        if (attr == null) {
            return;
        }
        AttributeModifier existing = attr.getModifier(modifierUuid);
        if (targetValue <= 0.0D) {
            if (existing != null) {
                attr.removeModifier(modifierUuid);
            }
            return;
        }
        if (existing != null) {
            if (Math.abs(existing.getAmount() - targetValue) < 1.0E-6D) {
                return;
            }
            attr.removeModifier(modifierUuid);
        }
        attr.addPermanentModifier(new AttributeModifier(
                modifierUuid,
                modifierName,
                targetValue,
                AttributeModifier.Operation.ADDITION
        ));
    }

    // ==================== FAVORABILITY MUTATION APIs ====================

    /**
     * Applies a cooldown-gated favorability source (DEATH follows native TLM rule: never drops below current level floor).
     */
    public static boolean apply(ServerPlayer maid, Source source) {
        if (maid == null || maid.isRemoved() || maid.isSpectator()) {
            return false;
        }
        if (source != Source.DEATH && !maid.isAlive()) {
            return false;
        }
        MaidRelationData relation = MaidRelationManager.getRelation(maid);
        if (!relation.hasMaster()) {
            return false;
        }

        MinecraftServer server = maid.getServer();
        if (server == null) {
            return false;
        }

        long owTime = server.overworld().getGameTime();
        long effectiveCooldown = (source.delta() > 0 && CompanionArmorHandler.hasOathMaidFavorabilityCooldownBonus(maid))
                ? Math.max(1L, Math.round(source.cooldownTicks() * 0.8D))
                : source.cooldownTicks();
        if (!tryAcquireCooldown(maid.getUUID(), source.name(), owTime, effectiveCooldown)) {
            return false;
        }

        int oldFav = relation.favorability();
        int oldLevel = getLevel(oldFav);
        int nextFav;
        if (source == Source.DEATH) {
            // Native TLM reduce rule: only reduces within current level, never de-levels
            int levelFloor = getPointByLevel(oldLevel);
            nextFav = Mth.clamp(oldFav + source.delta(), levelFloor, MAX_FAVORABILITY);
        } else {
            nextFav = Mth.clamp(oldFav + source.delta(), MIN_FAVORABILITY, MAX_FAVORABILITY);
        }

        if (nextFav != oldFav) {
            updateFavorabilityInternal(maid, relation, nextFav);
        }
        return true;
    }

    /**
     * Cooldown-gated bonus for MaidSpell's Fragrant Ingenuity bauble synergy during feeding.
     */
    public static boolean applyFragrantBonus(ServerPlayer maid, int bonus) {
        if (maid == null || !maid.isAlive() || maid.isSpectator() || bonus <= 0) {
            return false;
        }
        MaidRelationData relation = MaidRelationManager.getRelation(maid);
        if (!relation.hasMaster()) {
            return false;
        }
        MinecraftServer server = maid.getServer();
        if (server == null) {
            return false;
        }
        long owTime = server.overworld().getGameTime();
        long effectiveCooldown = CompanionArmorHandler.hasOathMaidFavorabilityCooldownBonus(maid)
                ? Math.max(1L, Math.round(FRAGRANT_BONUS_COOLDOWN_TICKS * 0.8D))
                : FRAGRANT_BONUS_COOLDOWN_TICKS;
        if (!tryAcquireCooldown(maid.getUUID(), FRAGRANT_COOLDOWN_KEY, owTime, effectiveCooldown)) {
            return false;
        }
        int oldFav = relation.favorability();
        int nextFav = Mth.clamp(oldFav + bonus, MIN_FAVORABILITY, MAX_FAVORABILITY);
        if (nextFav != oldFav) {
            updateFavorabilityInternal(maid, relation, nextFav);
        }
        return true;
    }

    /**
     * Directly adds or subtracts favorability without cooldown or level floor (used by native TLM favorability tools).
     */
    public static int addFavorability(ServerPlayer maid, int delta) {
        MaidRelationData relation = MaidRelationManager.getRelation(maid);
        if (!relation.hasMaster()) {
            return relation.favorability();
        }
        int nextFav = Mth.clamp(relation.favorability() + delta, MIN_FAVORABILITY, MAX_FAVORABILITY);
        if (nextFav != relation.favorability()) {
            updateFavorabilityInternal(maid, relation, nextFav);
        }
        return nextFav;
    }

    /**
     * Directly sets favorability without cooldown (used by native TLM full favorability tool).
     */
    public static int setFavorability(ServerPlayer maid, int value) {
        MaidRelationData relation = MaidRelationManager.getRelation(maid);
        if (!relation.hasMaster()) {
            return relation.favorability();
        }
        int nextFav = MaidRelationData.clampFavorability(value);
        if (nextFav != relation.favorability()) {
            updateFavorabilityInternal(maid, relation, nextFav);
        }
        return nextFav;
    }

    private static void updateFavorabilityInternal(ServerPlayer maid, MaidRelationData relation, int nextFav) {
        int oldLevel = getLevel(relation.favorability());
        int newLevel = getLevel(nextFav);

        MaidRelationData updated = relation.withFavorability(nextFav);
        PlayerMaidCapability.setRelation(maid, updated);

        MinecraftServer server = maid.getServer();
        if (server != null) {
            PlayerMaidSavedData.get(server).updateFavorability(maid.getUUID(), nextFav);
        }

        applyAttributes(maid);
        MaidRelationManager.syncToClients(maid);

        if (newLevel > oldLevel) {
            DiaryManager.onFavorabilityLevelUp(maid, newLevel);
            ServerLevel level = maid.serverLevel();
            level.sendParticles(
                    ParticleTypes.HEART,
                    maid.getX(),
                    maid.getY() + 1.2D,
                    maid.getZ(),
                    14,
                    0.5D,
                    0.6D,
                    0.5D,
                    0.08D
            );
            maid.displayClientMessage(
                    Component.translatable(
                            "message.companion_contract.favorability.level_up",
                            newLevel,
                            getTargetHealthByLevel(newLevel),
                            (int) getAttackDamageBonusByLevel(newLevel),
                            getUnlockedBaubleSlots(nextFav)
                    ).withStyle(ChatFormatting.LIGHT_PURPLE),
                    true
            );
        }
    }

    private static boolean tryAcquireCooldown(UUID playerUuid, String key, long now, long cooldownTicks) {
        Map<String, Long> perPlayer = COOLDOWNS.computeIfAbsent(playerUuid, k -> new ConcurrentHashMap<>());
        Long last = perPlayer.get(key);
        if (last != null && now >= last && (now - last) < cooldownTicks) {
            return false;
        }
        perPlayer.put(key, now);
        return true;
    }

    public static void clearForPlayer(UUID playerUuid) {
        COOLDOWNS.remove(playerUuid);
    }

    public static void clearRuntimeState() {
        COOLDOWNS.clear();
    }
}
