package com.playermaid.relation;

import com.playermaid.attachment.MaidRelationData;
import com.playermaid.item.ModItems;
import com.playermaid.mixin.ItemEntityAccessor;
import com.playermaid.network.SyncRitualReflectionPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side manager for the Narcissus "Water Mirror Self-Contract" ritual:
 * 1. Player renames a Forced Contract on an anvil to their own username.
 * 2. Player tosses the renamed Forced Contract and at least 1 vanilla Cake into calm water (horizontal dist <= 2.5).
 * 3. Player stands within 5.0 blocks and looks down at the contract on the water surface (dot >= 0.85, pitch > 10 deg)
 *    for 60 ticks (3 seconds).
 * 4. Upon completion, consumes 1 contract + 1 cake and binds a Water Mirror Self-Contract.
 */
public final class SelfContractRitualManager {

    public static final int TOTAL_GAZE_TICKS = 60;
    private static final double MAX_PLAYER_RANGE = 5.0D;
    private static final double MAX_PLAYER_RANGE_SQR = MAX_PLAYER_RANGE * MAX_PLAYER_RANGE;
    private static final double MAX_DECAY_RANGE_SQR = 8.0D * 8.0D;
    private static final double MAX_CAKE_HORIZ_DIST_SQR = 2.5D * 2.5D;
    private static final double MAX_CAKE_VERT_DIFF = 1.5D;
    private static final double MIN_LOOK_DOT = 0.85D;
    private static final float MIN_LOOK_DOWN_PITCH = 10.0F;
    private static final double SYNC_VIEWER_RANGE_SQR = 48.0D * 48.0D;
    private static final long HINT_COOLDOWN_TICKS = 40L;
    private static final int PROGRESS_BAR_SEGMENTS = 5;

    private static final class RitualState {
        int progressTicks;
        int contractEntityId = -1;
        int cakeEntityId = -1;
        double waterX;
        double waterY;
        double waterZ;
        float lastYaw;
    }

    private record RitualOffering(ItemEntity contractItem, ItemEntity cakeItem, double waterSurfaceY) {
    }

    private static final Map<UUID, RitualState> ACTIVE_RITUALS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_REJECT_HINT_TICK = new ConcurrentHashMap<>();

    private SelfContractRitualManager() {
    }

    public static void tickServer(MinecraftServer server) {
        long tickCount = server.getTickCount();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!player.isAlive() || player.isSpectator()) {
                cancelRitual(player, true);
                continue;
            }
            tickPlayer(player, tickCount);
        }
    }

    private static void tickPlayer(ServerPlayer player, long tickCount) {
        ServerLevel level = player.serverLevel();
        RitualOffering offering = findValidOffering(player, level);

        if (offering == null) {
            decayOrCancel(player, null);
            return;
        }

        double waterX = offering.contractItem().getX();
        double waterY = offering.waterSurfaceY();
        double waterZ = offering.contractItem().getZ();

        if (!isPlayerGazingAt(player, waterX, waterY, waterZ)) {
            decayOrCancel(player, offering);
            return;
        }

        // Enforce multiplayer mutual-exclusion rules before advancing ritual
        MaidRelationData relation = MaidRelationManager.getRelation(player);
        if (relation.hasMaster()) {
            cancelRitual(player, true);
            Long lastHint = LAST_REJECT_HINT_TICK.get(player.getUUID());
            if (lastHint == null || tickCount - lastHint >= HINT_COOLDOWN_TICKS) {
                LAST_REJECT_HINT_TICK.put(player.getUUID(), tickCount);
                String key = relation.isSelfContract(player)
                        ? "message.companion_contract.ritual.already_self_contract"
                        : "message.companion_contract.ritual.already_has_master";
                ChatFormatting color = relation.isSelfContract(player) ? ChatFormatting.AQUA : ChatFormatting.RED;
                player.displayClientMessage(Component.translatable(key).withStyle(color), true);
            }
            return;
        }

        RitualState state = ACTIVE_RITUALS.computeIfAbsent(player.getUUID(), k -> new RitualState());
        // Restore gravity on previously held entities if item reference changed
        if (state.contractEntityId >= 0 && state.contractEntityId != offering.contractItem().getId()) {
            restoreItemGravity(level, state.contractEntityId);
        }
        if (state.cakeEntityId >= 0 && state.cakeEntityId != offering.cakeItem().getId()) {
            restoreItemGravity(level, state.cakeEntityId);
        }

        state.contractEntityId = offering.contractItem().getId();
        state.cakeEntityId = offering.cakeItem().getId();
        state.waterX = waterX;
        state.waterY = waterY;
        state.waterZ = waterZ;
        state.lastYaw = player.getYRot();

        // Keep both offered items gently floating on the water surface and immune to despawn/pickup
        holdItemOnWater(offering.contractItem(), waterY, tickCount, 0.0D);
        holdItemOnWater(offering.cakeItem(), waterY, tickCount, Math.PI);

        state.progressTicks = Math.min(TOTAL_GAZE_TICKS, state.progressTicks + 1);
        float progress = (float) state.progressTicks / (float) TOTAL_GAZE_TICKS;

        // Every 5 ticks: converging ripples / cherry petals / end rod particles + soft ascending chime
        if (state.progressTicks % 5 == 0) {
            spawnConvergingParticles(level, waterX, waterY, waterZ, progress);
            float pitch = 0.65F + progress * 0.90F;
            level.playSound(
                    null,
                    waterX, waterY, waterZ,
                    SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS,
                    0.55F,
                    pitch
            );
            if (state.progressTicks % 15 == 0) {
                level.playSound(
                        null,
                        waterX, waterY, waterZ,
                        SoundEvents.WATER_AMBIENT,
                        SoundSource.PLAYERS,
                        0.45F,
                        0.95F + progress * 0.25F
                );
            }
        }

        // ActionBar real-time gaze progress bar
        int percent = Math.round(progress * 100.0F);
        String bar = buildProgressBar(progress);
        player.displayClientMessage(
                Component.translatable("message.companion_contract.ritual.gazing_progress", bar, percent)
                        .withStyle(ChatFormatting.AQUA),
                true
        );

        // Broadcast reflection state to nearby clients
        broadcastReflection(level, player.getUUID(), true, waterX, waterY, waterZ, progress, state.lastYaw);

        // Ritual completion at 60 ticks (3 seconds)
        if (state.progressTicks >= TOTAL_GAZE_TICKS) {
            completeRitual(player, level, offering, state);
        }
    }

    private static void completeRitual(
            ServerPlayer player,
            ServerLevel level,
            RitualOffering offering,
            RitualState state
    ) {
        double wx = state.waterX;
        double wy = state.waterY;
        double wz = state.waterZ;

        consumeOneFromEntity(offering.contractItem());
        consumeOneFromEntity(offering.cakeItem());

        ACTIVE_RITUALS.remove(player.getUUID());
        broadcastReflection(level, player.getUUID(), false, wx, wy, wz, 0.0F, state.lastYaw);

        MaidRelationManager.setSelfContract(player);

        // Completion sounds
        level.playSound(null, wx, wy, wz, SoundEvents.CONDUIT_ACTIVATE, SoundSource.PLAYERS, 1.0F, 1.1F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.85F, 1.2F);

        // Completion burst: ring of water splash, cherry leaves, and starlight
        int ringPoints = 24;
        for (int i = 0; i < ringPoints; i++) {
            double angle = (Math.PI * 2.0D * i) / ringPoints;
            double rx = wx + Math.cos(angle) * 1.15D;
            double rz = wz + Math.sin(angle) * 1.15D;
            level.sendParticles(ParticleTypes.SPLASH, rx, wy + 0.15D, rz, 3, 0.12D, 0.18D, 0.12D, 0.08D);
            level.sendParticles(ParticleTypes.CHERRY_LEAVES, rx, wy + 0.45D, rz, 2, 0.18D, 0.25D, 0.18D, 0.03D);
            level.sendParticles(ParticleTypes.END_ROD, rx, wy + 0.35D, rz, 1, 0.08D, 0.22D, 0.08D, 0.06D);
        }
        level.sendParticles(ParticleTypes.END_ROD, wx, wy + 0.5D, wz, 22, 0.45D, 0.55D, 0.45D, 0.10D);

        player.sendSystemMessage(
                Component.translatable("message.companion_contract.ritual.complete").withStyle(ChatFormatting.GOLD)
        );
    }

    private static void decayOrCancel(ServerPlayer player, @Nullable RitualOffering stillValidOffering) {
        RitualState state = ACTIVE_RITUALS.get(player.getUUID());
        if (state == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        boolean nearWater = player.distanceToSqr(state.waterX, state.waterY, state.waterZ) <= MAX_DECAY_RANGE_SQR;
        if (stillValidOffering == null || !nearWater) {
            cancelRitual(player, true);
            return;
        }

        state.progressTicks = Math.max(0, state.progressTicks - 2);
        if (state.progressTicks <= 0) {
            cancelRitual(player, true);
            return;
        }

        float progress = (float) state.progressTicks / (float) TOTAL_GAZE_TICKS;
        broadcastReflection(level, player.getUUID(), true, state.waterX, state.waterY, state.waterZ, progress, state.lastYaw);
    }

    private static void cancelRitual(ServerPlayer player, boolean broadcastStop) {
        RitualState removed = ACTIVE_RITUALS.remove(player.getUUID());
        if (removed == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        restoreItemGravity(level, removed.contractEntityId);
        restoreItemGravity(level, removed.cakeEntityId);
        if (broadcastStop) {
            broadcastReflection(level, player.getUUID(), false, removed.waterX, removed.waterY, removed.waterZ, 0.0F, removed.lastYaw);
        }
    }

    @Nullable
    private static RitualOffering findValidOffering(ServerPlayer player, ServerLevel level) {
        AABB searchBox = player.getBoundingBox().inflate(MAX_PLAYER_RANGE + 1.0D);
        List<ItemEntity> nearbyItems = level.getEntitiesOfClass(ItemEntity.class, searchBox, e -> e.isAlive() && !e.getItem().isEmpty());
        if (nearbyItems.size() < 2) {
            return null;
        }

        String playerName = player.getGameProfile().getName();
        ItemEntity bestContract = null;
        double bestContractDistSqr = Double.MAX_VALUE;
        double bestSurfaceY = Double.NaN;

        for (ItemEntity item : nearbyItems) {
            if (!isNamedSelfContract(item.getItem(), playerName)) {
                continue;
            }
            double distSqr = player.distanceToSqr(item);
            if (distSqr > MAX_PLAYER_RANGE_SQR) {
                continue;
            }
            double surfaceY = findCalmWaterSurfaceY(level, item);
            if (Double.isNaN(surfaceY)) {
                continue;
            }
            if (distSqr < bestContractDistSqr) {
                bestContractDistSqr = distSqr;
                bestContract = item;
                bestSurfaceY = surfaceY;
            }
        }

        if (bestContract == null) {
            return null;
        }

        ItemEntity matchingCake = null;
        double bestCakeHorizDistSqr = Double.MAX_VALUE;
        for (ItemEntity item : nearbyItems) {
            if (item == bestContract || !item.getItem().is(Items.CAKE)) {
                continue;
            }
            if (!isInWater(level, item)) {
                continue;
            }
            double dx = item.getX() - bestContract.getX();
            double dy = Math.abs(item.getY() - bestContract.getY());
            double dz = item.getZ() - bestContract.getZ();
            double horizSqr = dx * dx + dz * dz;
            if (horizSqr <= MAX_CAKE_HORIZ_DIST_SQR && dy <= MAX_CAKE_VERT_DIFF && horizSqr < bestCakeHorizDistSqr) {
                bestCakeHorizDistSqr = horizSqr;
                matchingCake = item;
            }
        }

        if (matchingCake == null) {
            return null;
        }
        return new RitualOffering(bestContract, matchingCake, bestSurfaceY);
    }

    private static boolean isNamedSelfContract(ItemStack stack, String playerName) {
        if (!stack.is(ModItems.FORCED_CONTRACT.get()) || !stack.has(DataComponents.CUSTOM_NAME)) {
            return false;
        }
        String customName = stack.getHoverName().getString().trim();
        return !customName.isEmpty() && customName.equalsIgnoreCase(playerName);
    }

    private static boolean isInWater(Level level, ItemEntity item) {
        if (item.isInWater()) {
            return true;
        }
        BlockPos pos = item.blockPosition();
        return level.getFluidState(pos).is(FluidTags.WATER)
                || level.getFluidState(pos.below()).is(FluidTags.WATER);
    }

    /**
     * Checks whether the contract item rests in or directly above a calm water source block,
     * returning the top water surface Y coordinate or {@code Double.NaN} if invalid.
     */
    private static double findCalmWaterSurfaceY(Level level, ItemEntity item) {
        BlockPos pos = item.blockPosition();
        FluidState atPos = level.getFluidState(pos);
        if (atPos.is(FluidTags.WATER) && atPos.isSource()) {
            // Walk up 1 block in case item sank slightly under the surface
            FluidState above = level.getFluidState(pos.above());
            if (above.is(FluidTags.WATER)) {
                return pos.getY() + 1.0D + above.getHeight(level, pos.above());
            }
            return pos.getY() + atPos.getHeight(level, pos);
        }
        BlockPos belowPos = pos.below();
        FluidState below = level.getFluidState(belowPos);
        if (below.is(FluidTags.WATER) && below.isSource()) {
            return belowPos.getY() + below.getHeight(level, belowPos);
        }
        return Double.NaN;
    }

    private static boolean isPlayerGazingAt(ServerPlayer player, double targetX, double targetY, double targetZ) {
        if (player.getXRot() <= MIN_LOOK_DOWN_PITCH) {
            return false;
        }
        Vec3 eyePos = player.getEyePosition();
        Vec3 toTarget = new Vec3(targetX - eyePos.x, targetY - eyePos.y, targetZ - eyePos.z);
        double lenSqr = toTarget.lengthSqr();
        if (lenSqr < 1.0E-4D) {
            return true;
        }
        Vec3 dirToTarget = toTarget.scale(1.0D / Math.sqrt(lenSqr));
        Vec3 lookDir = player.getLookAngle().normalize();
        return lookDir.dot(dirToTarget) >= MIN_LOOK_DOT;
    }

    private static void holdItemOnWater(ItemEntity item, double waterSurfaceY, long tickCount, double phaseOffset) {
        ((ItemEntityAccessor) item).playermaid$setAge(0);
        item.setNoGravity(true);
        item.setPickUpDelay(6);

        double targetY = waterSurfaceY - 0.10D + Math.sin(tickCount * 0.12D + phaseOffset) * 0.035D;
        double dy = (targetY - item.getY()) * 0.35D;
        Vec3 vel = item.getDeltaMovement();
        item.setDeltaMovement(vel.x * 0.65D, Math.clamp(dy, -0.15D, 0.15D), vel.z * 0.65D);
        item.hurtMarked = true;
    }

    private static void restoreItemGravity(ServerLevel level, int entityId) {
        if (entityId < 0) {
            return;
        }
        Entity entity = level.getEntity(entityId);
        if (entity instanceof ItemEntity item && item.isAlive()) {
            item.setNoGravity(false);
        }
    }

    private static void consumeOneFromEntity(ItemEntity item) {
        item.setNoGravity(false);
        ItemStack stack = item.getItem();
        if (stack.getCount() > 1) {
            ItemStack copy = stack.copy();
            copy.shrink(1);
            item.setItem(copy);
        } else {
            item.discard();
        }
    }

    private static void spawnConvergingParticles(
            ServerLevel level,
            double wx,
            double wy,
            double wz,
            float progress
    ) {
        double radius = 1.6D - progress * 1.2D;
        int points = 8;
        double baseAngle = progress * Math.PI * 4.0D;
        for (int i = 0; i < points; i++) {
            double angle = baseAngle + (Math.PI * 2.0D * i) / points;
            double px = wx + Math.cos(angle) * radius;
            double pz = wz + Math.sin(angle) * radius;
            level.sendParticles(ParticleTypes.SPLASH, px, wy + 0.05D, pz, 1, 0.03D, 0.04D, 0.03D, 0.02D);
            if (i % 2 == 0) {
                level.sendParticles(ParticleTypes.CHERRY_LEAVES, px, wy + 0.25D, pz, 1, 0.06D, 0.08D, 0.06D, 0.01D);
            } else {
                level.sendParticles(ParticleTypes.END_ROD, px, wy + 0.12D, pz, 1, 0.02D, 0.04D, 0.02D, 0.01D);
            }
        }
    }

    private static void broadcastReflection(
            ServerLevel level,
            UUID playerUuid,
            boolean active,
            double wx,
            double wy,
            double wz,
            float progress,
            float yaw
    ) {
        SyncRitualReflectionPayload payload = new SyncRitualReflectionPayload(
                playerUuid, active, wx, wy, wz, progress, yaw
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.getUUID().equals(playerUuid) || viewer.distanceToSqr(wx, wy, wz) <= SYNC_VIEWER_RANGE_SQR) {
                PacketDistributor.sendToPlayer(viewer, payload);
            }
        }
    }

    private static String buildProgressBar(float progress) {
        int filled = Math.clamp(Math.round(progress * PROGRESS_BAR_SEGMENTS), 0, PROGRESS_BAR_SEGMENTS);
        StringBuilder sb = new StringBuilder(PROGRESS_BAR_SEGMENTS);
        for (int i = 0; i < PROGRESS_BAR_SEGMENTS; i++) {
            sb.append(i < filled ? '▓' : '░');
        }
        return sb.toString();
    }

    public static void clearForPlayer(UUID playerUuid) {
        ACTIVE_RITUALS.remove(playerUuid);
        LAST_REJECT_HINT_TICK.remove(playerUuid);
    }

    public static void clearAll() {
        ACTIVE_RITUALS.clear();
        LAST_REJECT_HINT_TICK.clear();
    }
}
