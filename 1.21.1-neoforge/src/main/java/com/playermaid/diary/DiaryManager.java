package com.playermaid.diary;

import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityBroom;
import com.playermaid.attachment.MaidRelationData;
import com.playermaid.bauble.PlayerMaidBaubleHandler;
import com.playermaid.compat.tacz.TaCZCompat;
import com.playermaid.config.CompanionCommonConfig;
import com.playermaid.data.PlayerMaidDiarySavedData;
import com.playermaid.data.PlayerMaidDiarySavedData.DailyActivityLog;
import com.playermaid.data.PlayerMaidDiarySavedData.DiaryEntry;
import com.playermaid.data.PlayerMaidDiarySavedData.DiaryProfile;
import com.playermaid.data.PlayerMaidSavedData;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.game.BoardGameStatus;
import com.playermaid.game.BoardGameType;
import com.playermaid.network.DiaryActionPayload;
import com.playermaid.network.OpenMaidDiaryPayload;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.task.PlayerMaidTask;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central server-side manager for player maid Teatime Diaries:
 * - Tracks lightweight daily activities ONLY while the Teatime Diary is equipped in an unlocked bauble slot.
 * - Settles yesterday's log into a diary entry on day rollover (preset immediate + optional async TLM AI rewrite).
 * - Validates permissions and dispatches diary UI snapshots & star/AI-mode actions.
 */
public final class DiaryManager {

    private static final double AWAY_DISTANCE_SQR = 64.0D * 64.0D;
    private static final long REWIND_SETTLE_COOLDOWN_TICKS = 100L;

    /**
     * In-memory per-player snapshot of rare item counts in inventory,
     * used to detect chest looting / trading / give gains without double-counting existing items.
     */
    private static final Map<UUID, Map<String, Integer>> RARE_INV_SNAPSHOTS = new ConcurrentHashMap<>();

    /**
     * Cooldown map (overworld gameTime) preventing rapid duplicate entries when /time set is spammed.
     */
    private static final Map<UUID, Long> LAST_REWIND_SETTLE_GAME_TIME = new ConcurrentHashMap<>();

    private DiaryManager() {
    }

    // ==================== PERIODIC TICK & DAY ROLLOVER ====================

    public static void tickServer(MinecraftServer server) {
        int tick = server.getTickCount();
        boolean check40 = (tick % 40 == 0);
        boolean check200 = (tick % 200 == 0);
        if (!check40 && !check200) {
            return;
        }

        long dayTime = server.overworld().getDayTime();
        long currentDay = dayTime / 24000L;
        PlayerMaidDiarySavedData data = PlayerMaidDiarySavedData.get(server);

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!player.isAlive() || player.isSpectator()) {
                continue;
            }
            MaidRelationData relation = MaidRelationManager.getRelation(player);
            if (!relation.hasMaster()) {
                continue;
            }

            boolean wearingDiary = PlayerMaidBaubleHandler.hasTeatimeDiary(player);
            DiaryProfile profile = wearingDiary
                    ? data.getOrCreateProfile(player.getUUID(), CompanionCommonConfig.isDiaryDefaultUseAi())
                    : data.getProfile(player.getUUID());
            if (profile == null) {
                continue;
            }

            // Day rollover & /time set rewind settlement
            if (check40) {
                handleDayRollover(server, data, player, relation, profile, dayTime, currentDay, wearingDiary);
            }

            if (!wearingDiary) {
                // Keep snapshot up to date even while not wearing, so re-equipping never falsely counts existing items
                if (check40) {
                    refreshRareSnapshotOnly(player);
                }
                continue;
            }

            if (check40) {
                if (!profile.currentDayLog.recordedActive) {
                    profile.currentDayLog.recordedActive = true;
                    if (profile.currentDayLog.dayNumber < 0) {
                        profile.currentDayLog.dayNumber = currentDay;
                    }
                    data.setDirty();
                }
                if (player.getVehicle() instanceof EntityBroom && !profile.currentDayLog.rodeBroomToday) {
                    profile.currentDayLog.rodeBroomToday = true;
                    data.setDirty();
                }
                scanInventoryRareDelta(player, data, profile);
            }

            if (check200) {
                sampleEnvironment(server, player, relation, data, profile);
            }
        }
    }

    private static void handleDayRollover(
            MinecraftServer server,
            PlayerMaidDiarySavedData data,
            ServerPlayer maid,
            MaidRelationData relation,
            DiaryProfile profile,
            long dayTime,
            long currentDay,
            boolean wearingDiary
    ) {
        long timeOfDay = Math.floorMod(dayTime, 24000L);
        long prevDayTime = profile.lastObservedDayTime;
        long prevTimeOfDay = prevDayTime >= 0L ? Math.floorMod(prevDayTime, 24000L) : -1L;

        // 1. First-time initialization
        if (profile.lastSettledDay < 0L) {
            profile.lastObservedDayTime = dayTime;
            if (wearingDiary) {
                profile.lastSettledDay = currentDay;
                profile.currentDayLog.dayNumber = currentDay;
                profile.currentDayLog.recordedActive = true;
                data.setDirty();
            }
            return;
        }

        // 2. Normal forward rollover (natural sunrise, sleeping, /time add)
        if (currentDay > profile.lastSettledDay) {
            if (profile.currentDayLog.recordedActive) {
                long displayDay = Math.max(profile.lastSettledDay + 1L, profile.diaryDayCounter + 1L);
                settleEntry(server, data, maid, relation, profile, displayDay, wearingDiary);
                profile.diaryDayCounter = displayDay;
            }
            profile.currentDayLog.resetForDay(currentDay);
            if (wearingDiary) {
                profile.currentDayLog.recordedActive = true;
            }
            profile.lastSettledDay = currentDay;
            profile.lastObservedDayTime = dayTime;
            data.setDirty();
            return;
        }

        // 3. /time set rewound to an earlier day
        if (currentDay < profile.lastSettledDay) {
            boolean nightToMorning = prevTimeOfDay >= 12000L && timeOfDay < 6000L;
            long overworldGameTime = server.overworld().getGameTime();
            Long lastRewind = LAST_REWIND_SETTLE_GAME_TIME.get(maid.getUUID());
            boolean cooldownReady = lastRewind == null
                    || (overworldGameTime - lastRewind) >= REWIND_SETTLE_COOLDOWN_TICKS;

            if (nightToMorning && profile.currentDayLog.recordedActive && cooldownReady) {
                long displayDay = Math.max(profile.diaryDayCounter + 1L, profile.lastSettledDay + 1L);
                settleEntry(server, data, maid, relation, profile, displayDay, wearingDiary);
                profile.diaryDayCounter = displayDay;
                LAST_REWIND_SETTLE_GAME_TIME.put(maid.getUUID(), overworldGameTime);
                profile.currentDayLog.resetForDay(currentDay);
                if (wearingDiary) {
                    profile.currentDayLog.recordedActive = true;
                }
            }

            // Always re-anchor immediately so future rollovers are never locked out
            profile.lastSettledDay = currentDay;
            profile.currentDayLog.dayNumber = currentDay;
            profile.lastObservedDayTime = dayTime;
            data.setDirty();
            return;
        }

        // 4. Same-day rewind (e.g. /time set night -> /time set day within day 0)
        if (prevDayTime >= 0L && dayTime < prevDayTime) {
            boolean nightToMorning = prevTimeOfDay >= 12000L && timeOfDay < 6000L;
            long overworldGameTime = server.overworld().getGameTime();
            Long lastRewind = LAST_REWIND_SETTLE_GAME_TIME.get(maid.getUUID());
            boolean cooldownReady = lastRewind == null
                    || (overworldGameTime - lastRewind) >= REWIND_SETTLE_COOLDOWN_TICKS;

            if (nightToMorning && profile.currentDayLog.recordedActive && cooldownReady) {
                long displayDay = Math.max(profile.diaryDayCounter + 1L, currentDay + 1L);
                settleEntry(server, data, maid, relation, profile, displayDay, wearingDiary);
                profile.diaryDayCounter = displayDay;
                LAST_REWIND_SETTLE_GAME_TIME.put(maid.getUUID(), overworldGameTime);
                profile.currentDayLog.resetForDay(currentDay);
                if (wearingDiary) {
                    profile.currentDayLog.recordedActive = true;
                }
                profile.lastObservedDayTime = dayTime;
                data.setDirty();
                return;
            }
            profile.lastObservedDayTime = dayTime;
            return;
        }

        // 5. Normal same-day progression (in-memory only, zero extra disk IO)
        profile.lastObservedDayTime = dayTime;
    }

    private static void settleEntry(
            MinecraftServer server,
            PlayerMaidDiarySavedData data,
            ServerPlayer maid,
            MaidRelationData relation,
            DiaryProfile profile,
            long displayDay,
            boolean wearingDiary
    ) {
        DailyActivityLog snapshot = profile.currentDayLog.copy();
        boolean selfContract = relation.isSelfContract(maid);
        String masterName = relation.masterName();
        int favPoints = relation.favorability();
        int favLevel = FavorabilityManager.getLevel(favPoints);
        String chatSuffix = relation.chatSuffix();

        long seed = maid.getUUID().getMostSignificantBits() ^ (displayDay * 0x9E3779B97F4A7C15L);
        DiaryPresetComposer.ComposedDiary composed = DiaryPresetComposer.compose(
                snapshot,
                masterName,
                selfContract,
                favLevel,
                chatSuffix,
                seed,
                server.registryAccess()
        );

        long entryId = data.allocateEntryId();
        DiaryEntry entry = new DiaryEntry(
                entryId,
                displayDay,
                snapshot.dominantWeatherKey(),
                snapshot.dominantDimension(),
                snapshot.dominantBiome(),
                favLevel,
                selfContract,
                false,
                false,
                composed.content(),
                composed.peekLine()
        );
        profile.addEntryAndPrune(entry);

        if (profile.useAi && DiaryAiWriter.hasAvailableTlmAiSite()) {
            DiaryAiWriter.requestAiDiaryAsync(
                    server,
                    maid.getUUID(),
                    entryId,
                    displayDay,
                    snapshot,
                    masterName,
                    selfContract,
                    favLevel,
                    favPoints,
                    chatSuffix
            );
        }

        if (wearingDiary) {
            maid.displayClientMessage(
                    Component.translatable("message.companion_contract.diary.new_entry")
                            .withStyle(ChatFormatting.GOLD),
                    true
            );
        }
    }

    private static void sampleEnvironment(
            MinecraftServer server,
            ServerPlayer maid,
            MaidRelationData relation,
            PlayerMaidDiarySavedData data,
            DiaryProfile profile
    ) {
        DailyActivityLog log = profile.currentDayLog;
        ServerLevel level = maid.serverLevel();
        String dimId = level.dimension().location().toString();
        DailyActivityLog.incrementCapped(log.dimensionSamples, dimId, 1);

        if (level.dimension() == Level.OVERWORLD) {
            if (level.isThundering()) {
                log.thunderSamples++;
            } else if (level.isRaining()) {
                log.rainSamples++;
            } else {
                log.clearSamples++;
            }
        }

        BlockPos pos = maid.blockPosition();
        Holder<Biome> biomeHolder = level.getBiome(pos);
        String biomeEncoded = biomeHolder.unwrapKey()
                .map(ResourceKey::location)
                .map(loc -> "tk:biome." + loc.getNamespace() + "." + loc.getPath())
                .orElse("");
        if (!biomeEncoded.isEmpty()) {
            DailyActivityLog.incrementCapped(log.biomeSamples, biomeEncoded, 1);
        }

        if (!relation.isSelfContract(maid)) {
            UUID masterUuid = relation.masterUuid().orElse(null);
            ServerPlayer master = masterUuid != null ? server.getPlayerList().getPlayer(masterUuid) : null;
            if (master == null || master.level() != level || master.distanceToSqr(maid) > AWAY_DISTANCE_SQR) {
                log.awayFromMasterSamples++;
            } else {
                log.nearMasterSamples++;
            }
        }

        if (PlayerMaidBaubleHandler.isPlayerMuted(maid)) {
            log.wasMutedToday = true;
        }

        data.setDirty();
    }

    // ==================== EVENT TRACKING HOOKS ====================

    @Nullable
    private static DailyActivityLog activeLog(ServerPlayer maid, boolean requireDiary) {
        if (maid == null || maid.getServer() == null) {
            return null;
        }
        if (!MaidRelationManager.getRelation(maid).hasMaster()) {
            return null;
        }
        if (requireDiary && !PlayerMaidBaubleHandler.hasTeatimeDiary(maid)) {
            return null;
        }
        MinecraftServer server = maid.getServer();
        PlayerMaidDiarySavedData data = PlayerMaidDiarySavedData.get(server);
        DiaryProfile profile = data.getOrCreateProfile(maid.getUUID(), CompanionCommonConfig.isDiaryDefaultUseAi());
        long dayTime = server.overworld().getDayTime();
        long currentDay = dayTime / 24000L;
        if (profile.lastObservedDayTime < 0L) {
            profile.lastObservedDayTime = dayTime;
        }
        if (profile.currentDayLog.dayNumber < 0L) {
            profile.currentDayLog.dayNumber = currentDay;
        }
        if (PlayerMaidBaubleHandler.hasTeatimeDiary(maid)) {
            profile.currentDayLog.recordedActive = true;
            if (profile.lastSettledDay < 0L) {
                profile.lastSettledDay = currentDay;
            }
        }
        data.setDirty();
        return profile.currentDayLog;
    }

    public static void onContractCreated(ServerPlayer maid) {
        DailyActivityLog log = activeLog(maid, false);
        if (log != null) {
            log.firstContractToday = true;
        }
    }

    public static void onSelfContractCreated(ServerPlayer maid) {
        DailyActivityLog log = activeLog(maid, false);
        if (log != null) {
            log.firstSelfContractToday = true;
        }
    }

    public static void onFavorabilityLevelUp(ServerPlayer maid, int newLevel) {
        DailyActivityLog log = activeLog(maid, true);
        if (log != null && newLevel > log.favorabilityLevelUpTo) {
            log.favorabilityLevelUpTo = newLevel;
        }
    }

    public static void onDreamCatRevive(ServerPlayer maid) {
        DailyActivityLog log = activeLog(maid, true);
        if (log != null) {
            log.dreamCatReviveCount++;
        }
    }

    public static void onWishFulfilled(ServerPlayer maid, String wishContent, boolean selfContract) {
        DailyActivityLog log = activeLog(maid, true);
        if (log != null) {
            log.wishFulfilledCount++;
            if (wishContent != null && !wishContent.isBlank()) {
                log.lastFulfilledWish = wishContent.trim();
            }
        }
    }

    public static void onWishExpired(ServerPlayer maid, String wishContent, boolean selfContract) {
        DailyActivityLog log = activeLog(maid, true);
        if (log != null) {
            log.wishExpiredCount++;
        }
    }

    public static void onMaidDeath(ServerPlayer maid, DamageSource source) {
        DailyActivityLog log = activeLog(maid, true);
        if (log != null) {
            log.deathCount++;
            if (source.getEntity() != null) {
                log.lastDeathCause = PlayerMaidDiarySavedData.encodeComponent(source.getEntity().getDisplayName());
            } else {
                log.lastDeathCause = source.getMsgId();
            }
        }
    }

    public static void onMaidKillEntity(ServerPlayer maid, LivingEntity victim, DamageSource source) {
        DailyActivityLog log = activeLog(maid, true);
        if (log == null || victim == maid) {
            return;
        }
        String mobEncoded = PlayerMaidDiarySavedData.encodeComponent(victim.getType().getDescription());
        if (isBossEntity(victim)) {
            log.addBossDefeated(mobEncoded);
        }

        PlayerMaidTask task = MaidRelationManager.getRelation(maid).task();
        boolean isTacz = task == PlayerMaidTask.GUN_ATTACK
                || TaCZCompat.isGun(maid.getMainHandItem())
                || source.getMsgId().contains("bullet")
                || source.getMsgId().contains("tacz");
        boolean isRanged = !isTacz && (source.is(DamageTypeTags.IS_PROJECTILE)
                || task == PlayerMaidTask.BOW_ATTACK
                || task == PlayerMaidTask.CROSSBOW_ATTACK
                || task == PlayerMaidTask.DANMAKU_ATTACK
                || task == PlayerMaidTask.TRIDENT_ATTACK);

        if (isTacz) {
            log.taczKills++;
        } else if (isRanged) {
            log.rangedKills++;
        } else {
            log.meleeKills++;
        }
        DailyActivityLog.incrementCapped(log.killedMobs, mobEncoded, 1);
    }

    private static boolean isBossEntity(LivingEntity entity) {
        return entity instanceof EnderDragon
                || entity instanceof WitherBoss
                || entity instanceof Warden
                || entity instanceof ElderGuardian
                || entity.getMaxHealth() >= 100.0F;
    }

    public enum WorkCategory {
        FARM, FISH, RANCH, UTILITY
    }

    public static void onWorkAction(ServerPlayer maid, WorkCategory category) {
        DailyActivityLog log = activeLog(maid, true);
        if (log == null) {
            return;
        }
        switch (category) {
            case FARM -> log.farmActions++;
            case FISH -> log.fishActions++;
            case RANCH -> log.ranchActions++;
            case UTILITY -> log.utilityActions++;
        }
    }

    public static void onFeedMasterWork(ServerPlayer maid, Component foodName) {
        DailyActivityLog log = activeLog(maid, true);
        if (log == null) {
            return;
        }
        log.feedMasterCount++;
        DailyActivityLog.incrementCapped(log.fedFoods, PlayerMaidDiarySavedData.encodeComponent(foodName), 1);
    }

    public static void onBlockBroken(ServerPlayer maid, BlockState state) {
        DailyActivityLog log = activeLog(maid, true);
        if (log == null || state == null || state.isAir()) {
            return;
        }
        log.blocksMinedTotal++;
        String blockEncoded = PlayerMaidDiarySavedData.encodeComponent(state.getBlock().getName());
        DailyActivityLog.incrementCapped(log.minedBlocks, blockEncoded, 1);
        if (isPreciousOre(state)) {
            DailyActivityLog.incrementCapped(log.preciousOresMined, blockEncoded, 1);
        }
    }

    private static boolean isPreciousOre(BlockState state) {
        return state.is(Tags.Blocks.ORES)
                || state.is(Blocks.DIAMOND_ORE)
                || state.is(Blocks.DEEPSLATE_DIAMOND_ORE)
                || state.is(Blocks.EMERALD_ORE)
                || state.is(Blocks.DEEPSLATE_EMERALD_ORE)
                || state.is(Blocks.ANCIENT_DEBRIS)
                || state.is(Blocks.GOLD_ORE)
                || state.is(Blocks.DEEPSLATE_GOLD_ORE)
                || state.is(Blocks.NETHER_GOLD_ORE);
    }

    public static void onRareItemObtainedDirect(ServerPlayer maid, ItemStack stack) {
        if (maid == null || stack == null || stack.isEmpty()) {
            return;
        }
        int tier = DiaryRareItemHelper.evaluateTier(stack);
        if (tier > 0) {
            DailyActivityLog log = activeLog(maid, true);
            if (log != null) {
                log.recordRareItem(
                        tier,
                        DiaryRareItemHelper.itemCategoryKey(stack),
                        PlayerMaidDiarySavedData.encodeComponent(stack.getHoverName()),
                        stack.getCount()
                );
            }
        }
        // Immediately refresh inventory snapshot so the 40-tick delta scan won't double-count
        refreshRareSnapshotOnly(maid);
    }

    public static void seedRareSnapshotOnLogin(ServerPlayer player) {
        refreshRareSnapshotOnly(player);
    }

    private static void refreshRareSnapshotOnly(ServerPlayer player) {
        RARE_INV_SNAPSHOTS.put(player.getUUID(), buildRareInventoryCountMap(player));
    }

    private static void scanInventoryRareDelta(
            ServerPlayer maid,
            PlayerMaidDiarySavedData data,
            DiaryProfile profile
    ) {
        Map<String, Integer> prev = RARE_INV_SNAPSHOTS.get(maid.getUUID());
        Map<String, Integer> current = new HashMap<>();
        Map<String, ItemStack> sampleStack = new HashMap<>();

        collectRareFromInventory(maid.getInventory(), current, sampleStack);
        RARE_INV_SNAPSHOTS.put(maid.getUUID(), current);

        if (prev == null) {
            // First scan: seed without recording pre-existing items
            return;
        }

        boolean changed = false;
        for (Map.Entry<String, Integer> entry : current.entrySet()) {
            int oldCount = prev.getOrDefault(entry.getKey(), 0);
            int delta = entry.getValue() - oldCount;
            if (delta > 0) {
                ItemStack sample = sampleStack.get(entry.getKey());
                if (sample != null) {
                    int tier = DiaryRareItemHelper.evaluateTier(sample);
                    if (tier > 0) {
                        profile.currentDayLog.recordRareItem(
                                tier,
                                entry.getKey(),
                                PlayerMaidDiarySavedData.encodeComponent(sample.getHoverName()),
                                delta
                        );
                        changed = true;
                    }
                }
            }
        }
        if (changed) {
            data.setDirty();
        }
    }

    private static Map<String, Integer> buildRareInventoryCountMap(ServerPlayer player) {
        Map<String, Integer> counts = new HashMap<>();
        collectRareFromInventory(player.getInventory(), counts, null);
        return counts;
    }

    private static void collectRareFromInventory(
            Inventory inv,
            Map<String, Integer> counts,
            @Nullable Map<String, ItemStack> sampleStacks
    ) {
        int size = inv.getContainerSize();
        for (int i = 0; i < size; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (DiaryRareItemHelper.evaluateTier(stack) > 0) {
                String key = DiaryRareItemHelper.itemCategoryKey(stack);
                counts.merge(key, stack.getCount(), Integer::sum);
                if (sampleStacks != null && !sampleStacks.containsKey(key)) {
                    sampleStacks.put(key, stack);
                }
            }
        }
    }

    public static void onMasterFedMaid(ServerPlayer maid, Component foodName) {
        DailyActivityLog log = activeLog(maid, true);
        if (log != null) {
            log.masterFedFood = PlayerMaidDiarySavedData.encodeComponent(foodName);
        }
    }

    public static void onBoardGameEnded(ServerPlayer maid, BoardGameType gameType, BoardGameStatus status) {
        DailyActivityLog log = activeLog(maid, true);
        if (log == null) {
            return;
        }
        log.lastBoardGameName = "tk:" + gameType.getTranslationKey();
        if (status == BoardGameStatus.SECOND_WIN) {
            log.boardWinCount++;
        } else if (status == BoardGameStatus.FIRST_WIN) {
            log.boardLoseCount++;
        } else if (status == BoardGameStatus.DRAW) {
            log.boardDrawCount++;
        }
    }

    public static void onEmojiSent(ServerPlayer maid) {
        DailyActivityLog log = activeLog(maid, true);
        if (log != null) {
            log.emojiSentCount++;
        }
    }

    public static void onMutedChat(ServerPlayer maid) {
        DailyActivityLog log = activeLog(maid, true);
        if (log != null) {
            log.wasMutedToday = true;
        }
    }

    public static void onMaidSleptInBed(ServerPlayer maid) {
        DailyActivityLog log = activeLog(maid, true);
        if (log != null) {
            log.sleptInMaidBed = true;
        }
    }

    // ==================== VIEWER PERMISSION, SYNC & ACTIONS ====================

    public static boolean canViewerAccessDiary(MinecraftServer server, ServerPlayer viewer, UUID targetMaidUuid) {
        if (viewer.getUUID().equals(targetMaidUuid)) {
            return MaidRelationManager.getRelation(viewer).hasMaster();
        }
        return MaidRelationManager.isSuperiorMaster(server, viewer.getUUID(), targetMaidUuid);
    }

    public static void openDiaryForViewer(ServerPlayer viewer, UUID targetMaidUuid, boolean peekMode) {
        MinecraftServer server = viewer.getServer();
        if (server == null) {
            return;
        }
        if (!canViewerAccessDiary(server, viewer, targetMaidUuid)) {
            viewer.displayClientMessage(
                    Component.translatable("message.companion_contract.diary.no_permission")
                            .withStyle(ChatFormatting.RED),
                    true
            );
            return;
        }

        ServerPlayer onlineTarget = server.getPlayerList().getPlayer(targetMaidUuid);
        String maidName;
        boolean wearingDiary;
        if (onlineTarget != null) {
            maidName = onlineTarget.getGameProfile().getName();
            wearingDiary = PlayerMaidBaubleHandler.hasTeatimeDiary(onlineTarget);
        } else {
            PlayerMaidSavedData.MaidEntry saved = PlayerMaidSavedData.get(server).getMaid(targetMaidUuid);
            maidName = (saved != null && !saved.maidName().isEmpty()) ? saved.maidName() : targetMaidUuid.toString().substring(0, 8);
            wearingDiary = false;
        }

        PlayerMaidDiarySavedData data = PlayerMaidDiarySavedData.get(server);
        DiaryProfile profile = data.getOrCreateProfile(targetMaidUuid, CompanionCommonConfig.isDiaryDefaultUseAi());
        long currentDay = server.overworld().getDayTime() / 24000L;

        String draftSummary = DiaryPresetComposer.buildTodayDraftPreview(
                profile.currentDayLog,
                currentDay,
                wearingDiary,
                server.registryAccess()
        );
        boolean aiAvailable = DiaryAiWriter.hasAvailableTlmAiSite();
        boolean effectivePeek = peekMode && !viewer.getUUID().equals(targetMaidUuid);

        PacketDistributor.sendToPlayer(
                viewer,
                new OpenMaidDiaryPayload(
                        targetMaidUuid,
                        maidName,
                        effectivePeek,
                        wearingDiary,
                        profile.useAi,
                        aiAvailable,
                        draftSummary,
                        List.copyOf(profile.entries)
                )
        );
    }

    public static void handleDiaryAction(ServerPlayer viewer, UUID targetMaidUuid, int action, long entryId) {
        MinecraftServer server = viewer.getServer();
        if (server == null) {
            return;
        }
        if (!canViewerAccessDiary(server, viewer, targetMaidUuid)) {
            return;
        }

        PlayerMaidDiarySavedData data = PlayerMaidDiarySavedData.get(server);
        DiaryProfile profile = data.getOrCreateProfile(targetMaidUuid, CompanionCommonConfig.isDiaryDefaultUseAi());

        if (action == DiaryActionPayload.ACTION_TOGGLE_STAR) {
            int res = data.toggleStar(targetMaidUuid, entryId);
            if (res == -1) {
                viewer.displayClientMessage(
                        Component.translatable("message.companion_contract.diary.star_limit",
                                PlayerMaidDiarySavedData.MAX_STARRED_ENTRIES).withStyle(ChatFormatting.YELLOW),
                        true
                );
            }
        } else if (action == DiaryActionPayload.ACTION_TOGGLE_AI) {
            profile.useAi = !profile.useAi;
            data.setDirty();
            if (profile.useAi && !DiaryAiWriter.hasAvailableTlmAiSite()) {
                viewer.displayClientMessage(
                        Component.translatable("message.companion_contract.diary.ai_not_configured")
                                .withStyle(ChatFormatting.YELLOW),
                        true
                );
            }
        }

        boolean peekMode = !viewer.getUUID().equals(targetMaidUuid);
        openDiaryForViewer(viewer, targetMaidUuid, peekMode);
    }

    public static void clearForPlayer(UUID uuid) {
        RARE_INV_SNAPSHOTS.remove(uuid);
        LAST_REWIND_SETTLE_GAME_TIME.remove(uuid);
    }

    public static void clearAll() {
        RARE_INV_SNAPSHOTS.clear();
        LAST_REWIND_SETTLE_GAME_TIME.clear();
    }
}
