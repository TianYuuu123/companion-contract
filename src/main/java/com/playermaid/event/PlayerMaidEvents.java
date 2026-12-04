package com.playermaid.event;

import com.github.tartaricacid.touhoulittlemaid.block.BlockMaidBed;
import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityBroom;
import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.playermaid.attachment.MaidRelationData;
import com.playermaid.bauble.PlayerMaidBaubleHandler;
import com.playermaid.game.BoardGameSessionManager;
import com.playermaid.item.ModItems;
import com.playermaid.item.TlmToolCompat;
import com.playermaid.menu.AbstractPlayerMaidMenu;
import com.playermaid.menu.PlayerMaidMenu;
import com.playermaid.network.SyncMasterStatusPayload;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.task.PlayerMaidTaskExecutor;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.CanContinueSleepingEvent;
import net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

/**
 * Game-bus event listeners for player-maid interactions, gohei/bell/trumpet compat,
 * maid bed replacement, board games, wireless IO container blocking, and relation sync.
 */
public final class PlayerMaidEvents {

    @SubscribeEvent
    public void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Player actor = event.getEntity();
        Level level = event.getLevel();

        // 0a. Right-clicking a player already seated on Marisa's Broom -> mount second seat directly
        if (event.getTarget() instanceof Player seatedPlayer
                && seatedPlayer != actor
                && seatedPlayer.getVehicle() instanceof EntityBroom broom
                && !actor.isShiftKeyDown()
                && !actor.isPassenger()
                && broom.getPassengers().size() == 1
                && broom.getPassengers().get(0) == seatedPlayer) {
            boolean isPair = MaidRelationManager.isSuperiorMaster(actor, seatedPlayer)
                    || MaidRelationManager.isSuperiorMaster(seatedPlayer, actor);
            if (level.isClientSide()) {
                if (isPair) {
                    event.setCanceled(true);
                    event.setCancellationResult(InteractionResult.SUCCESS);
                }
                return;
            }
            if (isPair && actor instanceof ServerPlayer serverActor && seatedPlayer instanceof ServerPlayer serverSeated) {
                MaidRelationManager.syncToClients(serverActor);
                MaidRelationManager.syncToClients(serverSeated);
                serverActor.startRiding(broom, true);
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.CONSUME);
                return;
            }
        }

        // 0b. Right-clicking Marisa's Broom directly when 1 player is already seated -> mount second seat
        if (event.getTarget() instanceof EntityBroom broom
                && !actor.isShiftKeyDown()
                && !actor.isPassenger()
                && broom.getPassengers().size() == 1
                && broom.getPassengers().get(0) instanceof Player seatedPlayer
                && seatedPlayer != actor) {
            if (level.isClientSide()) {
                // Do not rely on client-side attachment sync to send the interact; server validates authoritatively
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }
            boolean isPair = MaidRelationManager.isSuperiorMaster(actor, seatedPlayer)
                    || MaidRelationManager.isSuperiorMaster(seatedPlayer, actor);
            if (isPair && actor instanceof ServerPlayer serverActor && seatedPlayer instanceof ServerPlayer serverSeated) {
                MaidRelationManager.syncToClients(serverActor);
                MaidRelationManager.syncToClients(serverSeated);
                serverActor.startRiding(broom, true);
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.CONSUME);
                return;
            }
        }

        if (!(event.getTarget() instanceof Player targetPlayer)) {
            return;
        }
        if (actor == targetPlayer) {
            return;
        }

        ItemStack held = event.getItemStack();

        // 1. Cake contract request
        if (held.is(Items.CAKE)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
            if (!event.getLevel().isClientSide()
                    && actor instanceof ServerPlayer master
                    && targetPlayer instanceof ServerPlayer maid) {
                MaidRelationManager.initiateCakeContract(master, maid);
            }
            return;
        }

        // 2. Forced contract item
        if (held.is(ModItems.FORCED_CONTRACT.get())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
            if (!event.getLevel().isClientSide()
                    && actor instanceof ServerPlayer master
                    && targetPlayer instanceof ServerPlayer maid) {
                MaidRelationManager.applyForcedContract(master, maid, held);
            }
            return;
        }

        if (!MaidRelationManager.isSuperiorMaster(actor, targetPlayer)) {
            return;
        }

        // 3. Servant Bell: bind owned player maid to the bell
        if (held.is(InitItems.SERVANT_BELL.get())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
            if (!event.getLevel().isClientSide()
                    && actor instanceof ServerPlayer master
                    && targetPlayer instanceof ServerPlayer maid) {
                TlmToolCompat.bindServantBell(master, maid, held);
            }
            return;
        }

        // 4. Master right-clicking their own maid -> open PlayerMaidMenu
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
        if (!event.getLevel().isClientSide()
                && actor instanceof ServerPlayer master
                && targetPlayer instanceof ServerPlayer maid) {
            if (maid.isAlive()
                    && maid.level() == master.level()
                    && master.distanceToSqr(maid) <= PlayerMaidMenu.MAX_INTERACT_DISTANCE_SQR) {
                MaidRelationManager.syncToViewer(maid, master);
                master.openMenu(
                        new SimpleMenuProvider(
                                (containerId, masterInv, player) -> new PlayerMaidMenu(containerId, masterInv, maid),
                                Component.translatable("gui.companion_contract.maid_inventory.title", maid.getDisplayName())
                        ),
                        buf -> AbstractPlayerMaidMenu.writeExtraData(buf, maid)
                );
            }
        }
    }

    @SubscribeEvent
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        if (!TlmToolCompat.isSupportedGohei(stack)) {
            return;
        }
        if (!MaidRelationManager.getRelation(player).hasMaster()) {
            return;
        }
        if (player.getCooldowns().isOnCooldown(stack.getItem())) {
            return;
        }

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));

        if (!event.getLevel().isClientSide() && player instanceof ServerPlayer serverPlayer) {
            TlmToolCompat.shootGoheiDanmaku(serverPlayer, stack);
        }
    }

    @SubscribeEvent
    public void onUseItemStop(LivingEntityUseItemEvent.Stop event) {
        if (!(event.getEntity() instanceof ServerPlayer master)) {
            return;
        }
        ItemStack stack = event.getItem();
        if (stack.is(InitItems.TRUMPET.get()) || stack.is(InitItems.SERVANT_BELL.get())) {
            TlmToolCompat.handleSummonRelease(master, stack, event.getDuration());
        }
    }

    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Player player = event.getEntity();
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);

        boolean isPlayerMaid = MaidRelationManager.getRelation(player).hasMaster();

        // 1. Wireless IO bauble: prohibit player maid from opening bound container (including double chests)
        if (isPlayerMaid && PlayerMaidBaubleHandler.isContainerBlockedByWirelessIO(player, level, pos)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
                serverPlayer.displayClientMessage(
                        Component.translatable("message.companion_contract.bauble.wireless_io_blocked")
                                .withStyle(ChatFormatting.RED),
                        true
                );
            }
            return;
        }

        // 2. Player maid cannot use vanilla beds
        if (isPlayerMaid && state.getBlock() instanceof BedBlock) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
                serverPlayer.displayClientMessage(
                        Component.translatable("message.companion_contract.bed.only_maid_bed")
                                .withStyle(ChatFormatting.RED),
                        true
                );
            }
            return;
        }

        // 3. Player maid uses Touhou Little Maid's BlockMaidBed as a full vanilla bed
        if (isPlayerMaid && state.getBlock() instanceof BlockMaidBed) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide()));
            if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
                handleMaidBedUse(serverPlayer, (ServerLevel) level, pos, state);
            }
            return;
        }

        // 4. Two-player Gomoku / Chinese Chess / Western Chess with nearby player maid
        if (!level.isClientSide()
                && player instanceof ServerPlayer serverPlayer
                && BoardGameSessionManager.getBoardType(state.getBlock()) != null) {
            if (BoardGameSessionManager.handleBoardRightClick(serverPlayer, (ServerLevel) level, pos, state)) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
            }
        }
    }

    private static void handleMaidBedUse(ServerPlayer player, ServerLevel level, BlockPos clickedPos, BlockState clickedState) {
        BlockPos headPos = clickedPos;
        BlockState headState = clickedState;
        if (clickedState.getValue(BlockMaidBed.PART) == BedPart.FOOT) {
            headPos = clickedPos.relative(clickedState.getValue(BlockMaidBed.FACING));
            headState = level.getBlockState(headPos);
            if (!(headState.getBlock() instanceof BlockMaidBed)) {
                return;
            }
        }

        if (!BedBlock.canSetSpawn(level)) {
            level.removeBlock(headPos, false);
            BlockPos footPos = headPos.relative(headState.getValue(BlockMaidBed.FACING).getOpposite());
            if (level.getBlockState(footPos).getBlock() instanceof BlockMaidBed) {
                level.removeBlock(footPos, false);
            }
            Vec3 explodePos = headPos.getCenter();
            level.explode(
                    null,
                    level.damageSources().badRespawnPointExplosion(explodePos),
                    null,
                    explodePos,
                    5.0F,
                    true,
                    Level.ExplosionInteraction.BLOCK
            );
            return;
        }

        if (headState.getValue(BlockMaidBed.OCCUPIED)) {
            player.displayClientMessage(Component.translatable("block.minecraft.bed.occupied"), true);
            return;
        }

        player.setRespawnPosition(level.dimension(), headPos, player.getYRot(), false, true);
        player.startSleepInBed(headPos).ifLeft(problem -> {
            if (problem.getMessage() != null) {
                player.displayClientMessage(problem.getMessage(), true);
            }
        });
    }

    @SubscribeEvent
    public void onCanPlayerSleep(CanPlayerSleepEvent event) {
        if (event.getState().getBlock() instanceof BlockMaidBed
                && MaidRelationManager.getRelation(event.getEntity()).hasMaster()
                && event.getVanillaProblem() == null) {
            event.setProblem(null);
        }
    }

    @SubscribeEvent
    public void onCanContinueSleeping(CanContinueSleepingEvent event) {
        if (event.getEntity() instanceof Player player
                && MaidRelationManager.getRelation(player).hasMaster()
                && event.getProblem() == null) {
            player.getSleepingPos().ifPresent(sleepPos -> {
                if (player.level().getBlockState(sleepPos).getBlock() instanceof BlockMaidBed) {
                    event.setContinueSleeping(true);
                }
            });
        }
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        int tickCount = server.getTickCount();
        PlayerMaidTaskExecutor.tickServer(server);
        if (tickCount % 10 == 0) {
            syncMasterStatusToMaids(server);
        }
        if (tickCount % 20 == 0) {
            MaidRelationManager.enforceActivityRanges(server);
        }
    }

    private static void syncMasterStatusToMaids(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            MaidRelationData relation = MaidRelationManager.getRelation(player);
            if (!relation.hasMaster()) {
                continue;
            }
            UUID masterUuid = relation.masterUuid().orElse(null);
            ServerPlayer master = masterUuid != null ? server.getPlayerList().getPlayer(masterUuid) : null;
            if (master != null) {
                boolean sameDim = master.level() == player.level();
                double mx = sameDim ? master.getX() : 0.0D;
                double my = sameDim ? master.getY() : 0.0D;
                double mz = sameDim ? master.getZ() : 0.0D;
                ResourceLocation masterDim = master.level().dimension().location();
                PacketDistributor.sendToPlayer(
                        player,
                        new SyncMasterStatusPayload(true, sameDim, mx, my, mz, masterDim)
                );
            } else {
                PacketDistributor.sendToPlayer(
                        player,
                        new SyncMasterStatusPayload(false, false, 0.0D, 0.0D, 0.0D, Level.OVERWORLD.location())
                );
            }
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            MaidRelationManager.syncIndexOnLogin(serverPlayer);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        MaidRelationManager.clearStateForPlayer(event.getEntity().getUUID());
        BoardGameSessionManager.clearForPlayer(event.getEntity().getUUID());
        PlayerMaidTaskExecutor.clearForPlayer(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            MaidRelationManager.syncToClients(serverPlayer);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            MaidRelationManager.syncToClients(serverPlayer);
        }
    }

    @SubscribeEvent
    public void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer
                && event.getTarget() instanceof ServerPlayer tracked) {
            MaidRelationManager.syncToViewer(tracked, viewer);
        }
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        MaidRelationManager.clearAllRuntimeState();
        BoardGameSessionManager.clearAll();
        PlayerMaidTaskExecutor.clearAll();
    }
}
