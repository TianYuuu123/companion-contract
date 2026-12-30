package com.playermaid.event;

import com.github.tartaricacid.touhoulittlemaid.block.BlockMaidBed;
import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityBroom;
import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.playermaid.armor.CompanionArmorHandler;
import com.playermaid.bauble.PlayerMaidBaubleHandler;
import com.playermaid.capability.MaidRelationData;
import com.playermaid.compat.maidspell.MaidSpellCompat;
import com.playermaid.diary.DiaryManager;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.game.BoardGameSessionManager;
import com.playermaid.item.ModItems;
import com.playermaid.item.TlmToolCompat;
import com.playermaid.menu.AbstractPlayerMaidMenu;
import com.playermaid.menu.PlayerMaidMenu;
import com.playermaid.network.ModNetwork;
import com.playermaid.network.SendMaidEmojiPacket;
import com.playermaid.network.SyncMasterStatusPacket;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.relation.SelfContractRitualManager;
import com.playermaid.task.PlayerMaidTaskExecutor;
import com.playermaid.voice.PlayerMaidVoiceManager;
import com.playermaid.wish.WishManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerWakeUpEvent;
import net.minecraftforge.event.entity.player.SleepingLocationCheckEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.NetworkHooks;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Game-bus event listeners for player-maid interactions, gohei/bell/trumpet compat,
 * maid bed replacement, broom co-riding, board games, wireless IO container blocking,
 * recent death tracking, HUD telemetry, and relation sync.
 */
public final class PlayerMaidEvents {

    private static final long RECENT_DEATH_WINDOW_TICKS = 2400L; // 2 minutes (overworld clock)
    private static final Map<UUID, Deque<Long>> RECENT_DEATHS = new ConcurrentHashMap<>();

    public record DreamCatHudStatus(boolean equipped, int chancePercent, int invulnSeconds, int recoverSeconds) {
        public static final DreamCatHudStatus NONE = new DreamCatHudStatus(false, 0, 0, 0);
    }

    /**
     * Soft-dependency hook for Round 4 MaidSpell Dream Cat Crystal HUD status.
     */
    private static volatile Function<ServerPlayer, DreamCatHudStatus> dreamCatHudProvider =
            player -> DreamCatHudStatus.NONE;

    public static void setDreamCatHudProvider(Function<ServerPlayer, DreamCatHudStatus> provider) {
        dreamCatHudProvider = provider != null ? provider : player -> DreamCatHudStatus.NONE;
    }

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
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide()));
            if (!level.isClientSide()
                    && actor instanceof ServerPlayer master
                    && targetPlayer instanceof ServerPlayer maid) {
                MaidRelationManager.initiateCakeContract(master, maid);
            }
            return;
        }

        // 2. Forced contract item
        if (held.is(ModItems.FORCED_CONTRACT.get())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide()));
            if (!level.isClientSide()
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
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide()));
            if (!level.isClientSide()
                    && actor instanceof ServerPlayer master
                    && targetPlayer instanceof ServerPlayer maid) {
                TlmToolCompat.bindServantBell(master, maid, held);
            }
            return;
        }

        // 3a. Touhou Little Maid native favorability tools (Add / Reduce / Full)
        if (isFavorabilityTool(held)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide()));
            if (!level.isClientSide()
                    && actor instanceof ServerPlayer master
                    && targetPlayer instanceof ServerPlayer maid) {
                applyFavorabilityTool(master, maid, held);
            }
            return;
        }

        // 3b. Master sneak + right-click with edible food -> feed player maid and trigger FEED favorability
        if (actor.isShiftKeyDown() && !held.isEmpty() && held.isEdible()) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide()));
            if (!level.isClientSide()
                    && actor instanceof ServerPlayer master
                    && targetPlayer instanceof ServerPlayer maid) {
                handleMasterFeedMaid(master, maid, held);
            }
            return;
        }

        // 4. Direct or superior master right-clicking their maid -> open PlayerMaidMenu
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide()));
        if (!level.isClientSide()
                && actor instanceof ServerPlayer master
                && targetPlayer instanceof ServerPlayer maid) {
            if (maid.isAlive()
                    && maid.level() == master.level()
                    && master.distanceToSqr(maid) <= PlayerMaidMenu.MAX_INTERACT_DISTANCE_SQR) {
                MaidRelationManager.syncToViewer(maid, master);
                NetworkHooks.openScreen(
                        master,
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

        // Native TLM favorability tools used in air by a Water Mirror self-contracted player
        if (isFavorabilityTool(stack) && MaidRelationManager.isSelfContract(player)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
            if (!event.getLevel().isClientSide() && player instanceof ServerPlayer serverPlayer) {
                applyFavorabilityTool(serverPlayer, serverPlayer, stack);
            }
            return;
        }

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
    public void onUseItemFinish(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!MaidRelationManager.isSelfContract(player)) {
            return;
        }
        ItemStack item = event.getItem();
        if (!item.isEmpty() && item.isEdible()) {
            FavorabilityManager.apply(player, FavorabilityManager.Source.FEED);
        }
    }

    @SubscribeEvent
    public void onPlayerWakeUp(PlayerWakeUpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer maid)) {
            return;
        }
        if (!maid.isAlive() || !MaidRelationManager.getRelation(maid).hasMaster()) {
            return;
        }
        if (!event.wakeImmediately() || maid.getSleepTimer() >= 60) {
            FavorabilityManager.apply(maid, FavorabilityManager.Source.SLEEP);
            DiaryManager.onMaidSleptInBed(maid);
        }
    }

    private static boolean isFavorabilityTool(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(InitItems.FAVORABILITY_TOOL_ADD.get())
                || stack.is(InitItems.FAVORABILITY_TOOL_REDUCE.get())
                || stack.is(InitItems.FAVORABILITY_TOOL_FULL.get()));
    }

    private static void applyFavorabilityTool(ServerPlayer actor, ServerPlayer maid, ItemStack tool) {
        int amount = actor.isShiftKeyDown() ? 1 : 64;
        int updated;
        if (tool.is(InitItems.FAVORABILITY_TOOL_FULL.get())) {
            updated = FavorabilityManager.setFavorability(maid, FavorabilityManager.MAX_FAVORABILITY);
        } else if (tool.is(InitItems.FAVORABILITY_TOOL_ADD.get())) {
            updated = FavorabilityManager.addFavorability(maid, amount);
        } else {
            updated = FavorabilityManager.addFavorability(maid, -amount);
        }
        int level = FavorabilityManager.getLevel(updated);
        maid.serverLevel().playSound(
                null,
                maid.getX(), maid.getY(), maid.getZ(),
                SoundEvents.PLAYER_LEVELUP,
                SoundSource.PLAYERS,
                0.7F,
                1.1F
        );
        actor.displayClientMessage(
                Component.translatable(
                        "message.companion_contract.favorability.tool_updated",
                        maid.getDisplayName(),
                        level,
                        updated,
                        FavorabilityManager.MAX_FAVORABILITY
                ).withStyle(ChatFormatting.LIGHT_PURPLE),
                true
        );
    }

    private static void handleMasterFeedMaid(ServerPlayer master, ServerPlayer maid, ItemStack held) {
        FoodProperties props = held.getFoodProperties(maid);
        if (props == null) {
            return;
        }
        Component foodName = held.getHoverName().copy();
        ItemStack singleFood = held.copyWithCount(1);
        ItemStack originalFoodRef = singleFood.copy();
        ItemStack expectedRemainder = singleFood.getCraftingRemainingItem();

        if (!master.getAbilities().instabuild) {
            held.shrink(1);
            master.getInventory().setChanged();
            master.inventoryMenu.broadcastChanges();
        }

        ItemStack result = singleFood.finishUsingItem(maid.serverLevel(), maid);
        if (!result.isEmpty() && !ItemStack.isSameItemSameTags(result, originalFoodRef)) {
            if (!master.getInventory().add(result) || !result.isEmpty()) {
                master.drop(result, false);
            }
            master.getInventory().setChanged();
            master.inventoryMenu.broadcastChanges();
        } else if (result.isEmpty() && !expectedRemainder.isEmpty() && !master.getAbilities().instabuild) {
            ItemStack rem = expectedRemainder.copy();
            if (!master.getInventory().add(rem) || !rem.isEmpty()) {
                master.drop(rem, false);
            }
            master.getInventory().setChanged();
            master.inventoryMenu.broadcastChanges();
        }

        FavorabilityManager.apply(maid, FavorabilityManager.Source.FEED);
        DiaryManager.onMasterFedMaid(maid, foodName);
        maid.serverLevel().sendParticles(
                ParticleTypes.HEART,
                maid.getX(), maid.getY() + 1.2D, maid.getZ(),
                4, 0.35D, 0.35D, 0.35D, 0.04D
        );
        master.displayClientMessage(
                Component.translatable("message.companion_contract.favorability.fed_maid", maid.getDisplayName(), foodName)
                        .withStyle(ChatFormatting.GREEN),
                true
        );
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
    public void onSleepingLocationCheck(SleepingLocationCheckEvent event) {
        if (event.getEntity() instanceof Player player
                && MaidRelationManager.getRelation(player).hasMaster()
                && player.level().getBlockState(event.getSleepingLocation()).getBlock() instanceof BlockMaidBed) {
            event.setResult(Event.Result.ALLOW);
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        int tickCount = server.getTickCount();
        PlayerMaidTaskExecutor.tickServer(server);
        SelfContractRitualManager.tickServer(server);
        DiaryManager.tickServer(server);
        if (tickCount % 10 == 0) {
            syncMasterStatusToMaids(server);
        }
        if (tickCount % 20 == 0) {
            MaidRelationManager.enforceActivityRanges(server);
            WishManager.tick(server);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void onLivingDeathRecord(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer maid)) {
            return;
        }
        if (maid.isRemoved() || maid.isSpectator() || !MaidRelationManager.getRelation(maid).hasMaster()) {
            return;
        }
        recordRecentDeath(maid);
        syncMasterStatusForMaid(maid);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDeathFavorability(LivingDeathEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer maid
                && !maid.isRemoved()
                && !maid.isSpectator()
                && MaidRelationManager.getRelation(maid).hasMaster()) {
            FavorabilityManager.apply(maid, FavorabilityManager.Source.DEATH);
            DiaryManager.onMaidDeath(maid, event.getSource());
        }
        if (event.getSource().getEntity() instanceof ServerPlayer killer
                && killer != event.getEntity()
                && MaidRelationManager.getRelation(killer).hasMaster()) {
            DiaryManager.onMaidKillEntity(killer, event.getEntity(), event.getSource());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (event.getPlayer() instanceof ServerPlayer maid) {
            DiaryManager.onBlockBroken(maid, event.getState());
        }
    }

    @SubscribeEvent
    public void onItemPickup(PlayerEvent.ItemPickupEvent event) {
        if (event.getEntity() instanceof ServerPlayer maid) {
            DiaryManager.onRareItemObtainedDirect(maid, event.getStack());
        }
    }

    @SubscribeEvent
    public void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer maid) {
            DiaryManager.onRareItemObtainedDirect(maid, event.getCrafting());
        }
    }

    private static void recordRecentDeath(ServerPlayer maid) {
        long owNow = maid.server.overworld().getGameTime();
        Deque<Long> deque = RECENT_DEATHS.computeIfAbsent(maid.getUUID(), k -> new ArrayDeque<>());
        synchronized (deque) {
            pruneRecentDeaths(deque, owNow);
            Long last = deque.peekLast();
            if (last == null || last.longValue() != owNow) {
                deque.addLast(owNow);
            }
        }
    }

    public static int getRecentDeathCount(ServerPlayer maid) {
        Deque<Long> deque = RECENT_DEATHS.get(maid.getUUID());
        if (deque == null) {
            return 0;
        }
        long owNow = maid.server.overworld().getGameTime();
        synchronized (deque) {
            pruneRecentDeaths(deque, owNow);
            return deque.size();
        }
    }

    public static void clearRecentDeaths(UUID playerUuid) {
        RECENT_DEATHS.remove(playerUuid);
    }

    private static void pruneRecentDeaths(Deque<Long> deque, long owNow) {
        while (!deque.isEmpty() && owNow - deque.peekFirst() >= RECENT_DEATH_WINDOW_TICKS) {
            deque.pollFirst();
        }
    }

    private static void syncMasterStatusToMaids(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (MaidRelationManager.getRelation(player).hasMaster()) {
                syncMasterStatusForMaid(player);
            }
        }
    }

    /**
     * Pushes a fresh HUD telemetry packet (master position, recent 2-minute death count,
     * and Dream Cat Crystal revive state) to a single contracted player maid.
     */
    public static void syncMasterStatusForMaid(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        MaidRelationData relation = MaidRelationManager.getRelation(player);
        if (!relation.hasMaster()) {
            return;
        }

        UUID masterUuid = relation.masterUuid().orElse(null);
        ServerPlayer master = masterUuid != null ? server.getPlayerList().getPlayer(masterUuid) : null;

        boolean online = master != null;
        boolean sameDim = online && master.level() == player.level();
        double mx = sameDim ? master.getX() : 0.0D;
        double my = sameDim ? master.getY() : 0.0D;
        double mz = sameDim ? master.getZ() : 0.0D;
        ResourceLocation masterDim = online ? master.level().dimension().location() : Level.OVERWORLD.location();

        int recentDeathCount = getRecentDeathCount(player);
        DreamCatHudStatus dreamStatus = dreamCatHudProvider.apply(player);
        boolean muted = PlayerMaidBaubleHandler.hasMuteBauble(player);

        ModNetwork.sendToPlayer(
                player,
                new SyncMasterStatusPacket(
                        online,
                        sameDim,
                        mx,
                        my,
                        mz,
                        masterDim,
                        recentDeathCount,
                        dreamStatus.equipped(),
                        dreamStatus.chancePercent(),
                        dreamStatus.invulnSeconds(),
                        dreamStatus.recoverSeconds(),
                        muted
                )
        );
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            MaidRelationManager.syncIndexOnLogin(serverPlayer);
            DiaryManager.seedRareSnapshotOnLogin(serverPlayer);
            WishManager.onPlayerLogin(serverPlayer);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        MaidRelationManager.clearStateForPlayer(event.getEntity().getUUID());
        BoardGameSessionManager.clearForPlayer(event.getEntity().getUUID());
        PlayerMaidTaskExecutor.clearForPlayer(event.getEntity().getUUID());
        SelfContractRitualManager.clearForPlayer(event.getEntity().getUUID());
        SendMaidEmojiPacket.clearForPlayer(event.getEntity().getUUID());
        FavorabilityManager.clearForPlayer(event.getEntity().getUUID());
        DiaryManager.clearForPlayer(event.getEntity().getUUID());
        PlayerMaidVoiceManager.clearForPlayer(event.getEntity().getUUID());
        CompanionArmorHandler.clearForPlayer(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            FavorabilityManager.applyAttributes(serverPlayer);
            MaidRelationManager.syncToClients(serverPlayer);
            MaidSpellCompat.syncStateForPlayer(serverPlayer);
            if (MaidRelationManager.getRelation(serverPlayer).hasMaster()) {
                syncMasterStatusForMaid(serverPlayer);
            }
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            FavorabilityManager.applyAttributes(serverPlayer);
            MaidRelationManager.syncToClients(serverPlayer);
            MaidSpellCompat.syncStateForPlayer(serverPlayer);
            if (MaidRelationManager.getRelation(serverPlayer).hasMaster()) {
                syncMasterStatusForMaid(serverPlayer);
            }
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
        SelfContractRitualManager.clearAll();
        SendMaidEmojiPacket.clearAll();
        FavorabilityManager.clearRuntimeState();
        DiaryManager.clearAll();
        PlayerMaidVoiceManager.clearAll();
        CompanionArmorHandler.clearAll();
        RECENT_DEATHS.clear();
    }
}
