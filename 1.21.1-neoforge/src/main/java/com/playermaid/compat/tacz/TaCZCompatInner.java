package com.playermaid.compat.tacz;

import com.playermaid.attachment.MaidRelationData;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.task.PlayerMaidTaskExecutor;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TaCZ 1.2.0-hotfix runtime integration class.
 * Only loaded by the JVM when {@link TaCZCompat#isLoaded()} is {@code true}.
 */
final class TaCZCompatInner {

    private static final double MIN_GUN_RANGE = 16.0D;
    private static final double DEFAULT_GUN_RANGE = 28.0D;
    private static final double MAX_GUN_RANGE = 32.0D;

    private static final long SEMI_BURST_TRIGGER_INTERVAL_TICKS = 6L;
    private static final long NO_AMMO_HINT_COOLDOWN_TICKS = 100L; // 5 seconds

    private static final Map<UUID, Long> NEXT_SHOT_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_NO_AMMO_HINT_TICK = new ConcurrentHashMap<>();

    private static boolean eventsRegistered = false;

    private TaCZCompatInner() {
    }

    static void registerEvents() {
        if (eventsRegistered) {
            return;
        }
        eventsRegistered = true;
        NeoForge.EVENT_BUS.register(new TaCZEventHandler());
    }

    static boolean isGun(ItemStack stack) {
        return stack != null && !stack.isEmpty() && IGun.getIGunOrNull(stack) != null;
    }

    static void stopAiming(ServerPlayer maid) {
        if (maid == null) {
            return;
        }
        IGunOperator operator = IGunOperator.fromLivingEntity(maid);
        if (operator != null && operator.getSynIsAiming()) {
            operator.aim(false);
        }
        NEXT_SHOT_TICK.remove(maid.getUUID());
    }

    static void clearForPlayer(UUID uuid) {
        NEXT_SHOT_TICK.remove(uuid);
        LAST_NO_AMMO_HINT_TICK.remove(uuid);
    }

    static void clearAll() {
        NEXT_SHOT_TICK.clear();
        LAST_NO_AMMO_HINT_TICK.clear();
    }

    /**
     * Drives the contracted player maid's TaCZ firearm task:
     * target search with strict head-occlusion raycast, exact head-lock aim angles independent
     * of the player's own camera, automatic ADS/draw/bolt/reload, and low-ammo ActionBar alerts.
     */
    static void tickGunTask(ServerPlayer maid, @Nullable ServerPlayer master, long gameTime) {
        ItemStack mainHand = maid.getMainHandItem();
        IGun gun = IGun.getIGunOrNull(mainHand);
        IGunOperator operator = IGunOperator.fromLivingEntity(maid);

        // 1. Held-weapon check
        if (gun == null || operator == null) {
            if (operator != null && operator.getSynIsAiming()) {
                operator.aim(false);
            }
            return;
        }

        // 2. Hostile target search with strict block-occlusion raycast to target head
        MaidRelationData relation = MaidRelationManager.getRelation(maid);
        UUID masterUuid = relation.masterUuid().orElse(null);
        double searchRange = computeSearchRange(gun, mainHand)
                + FavorabilityManager.getAttackDistancePlus(relation.favorability());
        LivingEntity target = findNearestHostileForGun(maid, masterUuid, master, searchRange);
        if (target == null) {
            if (operator.getSynIsAiming()) {
                operator.aim(false);
            }
            return;
        }

        // 3. Auto-aim while target is locked
        if (!operator.getSynIsAiming()) {
            operator.aim(true);
        }

        // 4. Respect ongoing reload / bolt / draw animations silently
        ReloadState reloadState = operator.getSynReloadState();
        if (reloadState != null && reloadState.getStateType().isReloading()) {
            return;
        }
        if (operator.getSynIsBolting() || operator.getSynDrawCoolDown() > 0L) {
            return;
        }

        // 5. Internal trigger throttle & gun fire-rate cooldown
        Long nextShot = NEXT_SHOT_TICK.get(maid.getUUID());
        if (nextShot != null && gameTime < nextShot) {
            return;
        }
        if (operator.getSynShootCoolDown() > 0L) {
            return;
        }

        // 6. Compute exact head-lock angles (completely independent of player maid's crosshair)
        Vec3 eyePos = maid.getEyePosition();
        Vec3 targetHeadPos = new Vec3(target.getX(), target.getEyeY(), target.getZ());
        double dx = targetHeadPos.x - eyePos.x;
        double dy = targetHeadPos.y - eyePos.y;
        double dz = targetHeadPos.z - eyePos.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);

        final float aimYaw = (float) (Mth.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
        final float aimPitch = (float) -(Mth.atan2(dy, horiz) * (180.0D / Math.PI));

        // 7. Pull trigger & handle full TaCZ state machine
        ShootResult result = operator.shoot(() -> aimPitch, () -> aimYaw);
        FireMode fireMode = gun.getFireMode(mainHand);

        switch (result) {
            case SUCCESS -> {
                long delay = (fireMode == FireMode.AUTO) ? 1L : SEMI_BURST_TRIGGER_INTERVAL_TICKS;
                NEXT_SHOT_TICK.put(maid.getUUID(), gameTime + delay);
            }
            case NOT_DRAW, NOT_GUN -> {
                operator.draw(maid::getMainHandItem);
                NEXT_SHOT_TICK.put(maid.getUUID(), gameTime + 4L);
            }
            case NEED_BOLT -> {
                operator.bolt();
                NEXT_SHOT_TICK.put(maid.getUUID(), gameTime + 4L);
            }
            case NO_AMMO -> handleNoAmmo(maid, gun, mainHand, operator, gameTime);
            case OVERHEATED, IS_RELOADING, IS_BOLTING, IS_DRAWING, COOL_DOWN, IS_SPRINTING -> {
                // Wait silently for weapon/player state to clear
            }
            default -> NEXT_SHOT_TICK.put(maid.getUUID(), gameTime + 4L);
        }
    }

    private static void handleNoAmmo(
            ServerPlayer maid,
            IGun gun,
            ItemStack mainHand,
            IGunOperator operator,
            long gameTime
    ) {
        if (!gun.useInventoryAmmo(mainHand)) {
            boolean canReload = !operator.needCheckAmmo()
                    || (gun instanceof AbstractGunItem abstractGun && abstractGun.canReload(maid, mainHand))
                    || gun.hasInventoryAmmo(maid, mainHand, false);
            if (canReload) {
                operator.reload();
                NEXT_SHOT_TICK.put(maid.getUUID(), gameTime + 6L);
                return;
            }
            sendLowAmmoHint(maid, gameTime);
            NEXT_SHOT_TICK.put(maid.getUUID(), gameTime + 10L);
        } else {
            if (!gun.hasInventoryAmmo(maid, mainHand, operator.needCheckAmmo())) {
                sendLowAmmoHint(maid, gameTime);
            }
            NEXT_SHOT_TICK.put(maid.getUUID(), gameTime + 10L);
        }
    }

    private static void sendLowAmmoHint(ServerPlayer maid, long gameTime) {
        Long lastHint = LAST_NO_AMMO_HINT_TICK.get(maid.getUUID());
        if (lastHint == null || gameTime - lastHint >= NO_AMMO_HINT_COOLDOWN_TICKS) {
            LAST_NO_AMMO_HINT_TICK.put(maid.getUUID(), gameTime);
            maid.displayClientMessage(
                    Component.translatable("message.companion_contract.task.gun_no_ammo").withStyle(ChatFormatting.YELLOW),
                    true
            );
        }
    }

    private static double computeSearchRange(IGun gun, ItemStack stack) {
        ResourceLocation gunId = gun.getGunId(stack);
        if (gunId == null) {
            return DEFAULT_GUN_RANGE;
        }
        return TimelessAPI.getCommonGunIndex(gunId)
                .map(CommonGunIndex::getGunData)
                .map(GunData::getBulletData)
                .map(bullet -> {
                    double maxFlight = (double) bullet.getSpeed() * (double) bullet.getLifeSecond();
                    if (maxFlight <= 0.0D) {
                        return DEFAULT_GUN_RANGE;
                    }
                    return Mth.clamp(maxFlight, MIN_GUN_RANGE, MAX_GUN_RANGE);
                })
                .orElse(DEFAULT_GUN_RANGE);
    }

    @Nullable
    private static LivingEntity findNearestHostileForGun(
            ServerPlayer maid,
            @Nullable UUID masterUuid,
            @Nullable ServerPlayer master,
            double range
    ) {
        ServerLevel level = maid.serverLevel();
        AABB box = maid.getBoundingBox().inflate(range);
        double maxDistSqr = range * range;
        Vec3 eyePos = maid.getEyePosition();

        LivingEntity best = null;
        double bestDistSqr = Double.MAX_VALUE;

        List<LivingEntity> candidates = level.getEntitiesOfClass(
                LivingEntity.class,
                box,
                entity -> PlayerMaidTaskExecutor.isHostileTarget(maid, masterUuid, master, entity)
        );

        for (LivingEntity candidate : candidates) {
            double distSqr = maid.distanceToSqr(candidate);
            if (distSqr > maxDistSqr || distSqr >= bestDistSqr) {
                continue;
            }
            Vec3 targetHeadPos = new Vec3(candidate.getX(), candidate.getEyeY(), candidate.getZ());
            HitResult clip = level.clip(new ClipContext(
                    eyePos,
                    targetHeadPos,
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    maid
            ));
            if (clip.getType() != HitResult.Type.MISS) {
                continue;
            }
            bestDistSqr = distSqr;
            best = candidate;
        }
        return best;
    }

    public static final class TaCZEventHandler {

        @SubscribeEvent
        public void onEntityHurtByGun(EntityHurtByGunEvent.Pre event) {
            if (!(event.getAttacker() instanceof ServerPlayer shooter)) {
                return;
            }
            Entity hurt = event.getHurtEntity();
            if (hurt == null) {
                return;
            }
            // Bidirectional master-maid friendly fire check (obeys per-maid toggle)
            if (hurt instanceof Player victimPlayer && victimPlayer != shooter) {
                if (MaidRelationManager.isSuperiorMaster(victimPlayer, shooter)) {
                    if (MaidRelationManager.getRelation(shooter).friendlyFireProtected()) {
                        event.setCanceled(true);
                    }
                    return;
                }
                if (MaidRelationManager.isSuperiorMaster(shooter, victimPlayer)) {
                    if (MaidRelationManager.getRelation(victimPlayer).friendlyFireProtected()) {
                        event.setCanceled(true);
                    }
                    return;
                }
            }
            MaidRelationData relation = MaidRelationManager.getRelation(shooter);
            if (!relation.hasMaster()) {
                return;
            }
            UUID masterUuid = relation.masterUuid().orElse(null);
            if (PlayerMaidTaskExecutor.isFriendlyEntity(shooter, masterUuid, hurt)) {
                event.setCanceled(true);
            }
        }
    }
}
