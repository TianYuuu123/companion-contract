package com.playermaid.wish;

import com.playermaid.PlayerMaidMod;
import com.playermaid.capability.MaidRelationData;
import com.playermaid.config.CompanionCommonConfig;
import com.playermaid.data.PlayerMaidSavedData;
import com.playermaid.data.PlayerMaidWishSavedData;
import com.playermaid.data.PlayerMaidWishSavedData.ActiveWish;
import com.playermaid.data.PlayerMaidWishSavedData.WishMemory;
import com.playermaid.diary.DiaryManager;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.network.ModNetwork;
import com.playermaid.network.OpenWishScreenPacket;
import com.playermaid.network.SyncMaidEmojiPacket;
import com.playermaid.network.WishActionPacket;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Server-side orchestrator for the Star Wish Ema ({@code companion_contract:star_wish_ema}) system.
 * Aligned 1:1 with 1.21.1 {@code WishManager}: supports contracted player maids, Water Mirror
 * self-contracted players, and masters (including dual-role players).
 * All expiration timers strictly use overworld running gameTime ({@code server.overworld().getGameTime()}).
 */
public final class WishManager {

    public static final int MODE_MAID = 0;
    public static final int MODE_SELF_CONTRACT = 1;
    public static final int MODE_MASTER = 2;

    public static final long REMIND_COOLDOWN_TICKS = 6000L;      // 5 minutes
    public static final long FAV_REWARD_COOLDOWN_TICKS = 24000L; // 20 minutes
    public static final int FAV_REWARD_AMOUNT = 4;
    public static final int EXPIRE_PENALTY_AMOUNT = -1;
    private static final int COZY_LUCK_DURATION_TICKS = 3600;      // 3 minutes
    private static final int COZY_REGEN_DURATION_TICKS = 200;    // 10 seconds
    private static final double EMOJI_BROADCAST_RANGE_SQR = 48.0D * 48.0D;

    private static final String EMOJI_PREFIX = "textures/chat_bubble/maid_emoji/";
    private static final String EMOJI_CREATE = "emoji_18.png";
    private static final String[] EMOJI_REMIND = {"emoji_16.png", "emoji_03.png", "emoji_13.png"};
    private static final String[] EMOJI_FULFILL_DUO = {"emoji_02.png", "emoji_07.png", "emoji_08.png"};
    private static final String[] EMOJI_FULFILL_SELF = {"emoji_07.png", "emoji_08.png"};
    private static final String[] EMOJI_EXPIRED = {"emoji_17.png", "emoji_15.png"};

    private WishManager() {
    }

    // ==================== SCREEN OPENING & PERSPECTIVE ROUTING ====================

    public static void openWishScreenFromItem(ServerPlayer player, boolean sneak) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        boolean isSelf = MaidRelationManager.isSelfContract(player);
        boolean isMaid = !isSelf && MaidRelationManager.getRelation(player).hasMaster();
        boolean isMaster = hasAnySubordinatePlayerMaid(server, player.getUUID());

        if (!isSelf && !isMaid && !isMaster) {
            PlayerMaidMod.LOGGER.warn("[StarWish] {} tried to open Star Wish Ema without any contract or subordinate maid",
                    player.getGameProfile().getName());
            player.displayClientMessage(
                    Component.translatable("message.companion_contract.wish.no_contract")
                            .withStyle(ChatFormatting.YELLOW),
                    false
            );
            return;
        }

        if (isMaster && (sneak || (!isMaid && !isSelf))) {
            sendWishScreen(player, MODE_MASTER, null, "");
        } else if (isSelf) {
            sendWishScreen(player, MODE_SELF_CONTRACT, null, "");
        } else {
            sendWishScreen(player, MODE_MAID, null, "");
        }
    }

    public static void handleOpenRequest(ServerPlayer player, @Nullable UUID targetMaidUuid, boolean masterView) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        boolean isSelf = MaidRelationManager.isSelfContract(player);
        boolean isMaid = !isSelf && MaidRelationManager.getRelation(player).hasMaster();
        boolean isMaster = hasAnySubordinatePlayerMaid(server, player.getUUID());

        if (masterView) {
            if (!isMaster) {
                if (isSelf) {
                    sendWishScreen(player, MODE_SELF_CONTRACT, null, "");
                } else if (isMaid) {
                    sendWishScreen(player, MODE_MAID, null, "");
                } else {
                    PlayerMaidMod.LOGGER.warn("[StarWish] {} requested master wish view without subordinate maids",
                            player.getGameProfile().getName());
                    player.displayClientMessage(
                            Component.translatable("message.companion_contract.wish.no_contract")
                                    .withStyle(ChatFormatting.YELLOW),
                            false
                    );
                }
                return;
            }
            UUID filter = null;
            if (targetMaidUuid != null
                    && MaidRelationManager.isSuperiorMaster(server, player.getUUID(), targetMaidUuid)) {
                filter = targetMaidUuid;
            }
            sendWishScreen(player, MODE_MASTER, filter, "");
            return;
        }

        if (isSelf) {
            sendWishScreen(player, MODE_SELF_CONTRACT, null, "");
        } else if (isMaid) {
            sendWishScreen(player, MODE_MAID, null, "");
        } else if (isMaster) {
            sendWishScreen(player, MODE_MASTER, null, "");
        } else {
            PlayerMaidMod.LOGGER.warn("[StarWish] {} requested wish view without contract",
                    player.getGameProfile().getName());
            player.displayClientMessage(
                    Component.translatable("message.companion_contract.wish.no_contract")
                            .withStyle(ChatFormatting.YELLOW),
                    false
            );
        }
    }

    public static void sendWishScreen(
            ServerPlayer player,
            int viewMode,
            @Nullable UUID filterMaidUuid,
            String feedbackMessage
    ) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        boolean isSelf = MaidRelationManager.isSelfContract(player);
        boolean isMaid = !isSelf && MaidRelationManager.getRelation(player).hasMaster();
        boolean isMaster = hasAnySubordinatePlayerMaid(server, player.getUUID());

        boolean canSwitchToMaster = (isMaid || isSelf) && isMaster && viewMode != MODE_MASTER;
        boolean canSwitchToMaid = (isMaid || isSelf) && viewMode == MODE_MASTER;

        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        long now = server.overworld().getGameTime();
        int expireMinutes = CompanionCommonConfig.getWishExpireMinutes();
        boolean expirePenalty = CompanionCommonConfig.isWishExpireFavorabilityPenalty();

        List<ActiveWish> activeList;
        List<WishMemory> memories;
        String headerTargetName = "";
        UUID effectiveFilter = null;

        if (viewMode == MODE_MASTER) {
            List<ActiveWish> allMasterWishes = wishData.getActiveWishesForMaster(server, player.getUUID());
            if (filterMaidUuid != null
                    && MaidRelationManager.isSuperiorMaster(server, player.getUUID(), filterMaidUuid)) {
                effectiveFilter = filterMaidUuid;
                headerTargetName = resolvePlayerName(server, filterMaidUuid);
                activeList = new ArrayList<>();
                for (ActiveWish w : allMasterWishes) {
                    if (w.maidUuid().equals(filterMaidUuid)) {
                        activeList.add(w);
                    }
                }
                memories = wishData.getMemoriesForMaid(filterMaidUuid);
            } else {
                activeList = new ArrayList<>(allMasterWishes);
                memories = collectMasterMemories(server, wishData, player.getUUID());
            }
            activeList.sort(Comparator.comparingLong(ActiveWish::expireGameTime));
            for (ActiveWish w : activeList) {
                if (w.pendingOfflineRemind()) {
                    wishData.updateActiveWish(w.withPendingOfflineRemind(false));
                }
            }
        } else {
            MaidRelationData rel = MaidRelationManager.getRelation(player);
            headerTargetName = viewMode == MODE_SELF_CONTRACT ? "" : resolveMasterName(server, rel);
            activeList = wishData.getActiveWishesForMaid(player.getUUID());
            activeList.sort(Comparator.comparingLong(ActiveWish::createdGameTime));
            memories = wishData.getMemoriesForMaid(player.getUUID());
        }

        ModNetwork.sendToPlayer(
                player,
                new OpenWishScreenPacket(
                        viewMode,
                        canSwitchToMaster,
                        canSwitchToMaid,
                        headerTargetName,
                        effectiveFilter,
                        now,
                        expireMinutes,
                        expirePenalty,
                        activeList,
                        memories,
                        feedbackMessage == null ? "" : feedbackMessage
                )
        );
    }

    // ==================== ACTION DISPATCHER ====================

    public static void handleAction(ServerPlayer sender, WishActionPacket packet) {
        switch (packet.action()) {
            case WishActionPacket.ACTION_CREATE ->
                    createWish(sender, packet.content(), packet.giftItemId(), packet.giftCount());
            case WishActionPacket.ACTION_REMIND ->
                    remindMaster(sender, packet.wishId());
            case WishActionPacket.ACTION_CANCEL ->
                    cancelWish(sender, packet.wishId());
            case WishActionPacket.ACTION_FULFILL ->
                    fulfillWish(sender, packet.wishId(), packet.replyText(), packet.returnFilterMaidUuid());
            case WishActionPacket.ACTION_REPLY ->
                    replyWish(sender, packet.wishId(), packet.replyText(), packet.returnFilterMaidUuid());
            default -> PlayerMaidMod.LOGGER.warn("[StarWish] Unknown action={} from {}",
                    packet.action(), sender.getGameProfile().getName());
        }
    }

    // ==================== CREATE WISH ====================

    public static void createWish(ServerPlayer maid, String rawContent, String rawGiftItemId, int rawGiftCount) {
        MinecraftServer server = maid.getServer();
        if (server == null) {
            return;
        }
        MaidRelationData relation = MaidRelationManager.getRelation(maid);
        if (!relation.hasMaster()) {
            PlayerMaidMod.LOGGER.warn("[StarWish] Rejected createWish from {}: no active contract",
                    maid.getGameProfile().getName());
            maid.displayClientMessage(
                    Component.translatable("message.companion_contract.wish.no_contract")
                            .withStyle(ChatFormatting.YELLOW),
                    false
            );
            return;
        }

        boolean selfContract = relation.isSelfContract(maid);
        int viewMode = selfContract ? MODE_SELF_CONTRACT : MODE_MAID;

        String content = PlayerMaidWishSavedData.sanitizeText(rawContent, PlayerMaidWishSavedData.MAX_CONTENT_LENGTH);
        if (content.isEmpty()) {
            PlayerMaidMod.LOGGER.warn("[StarWish] Rejected createWish from {}: empty wish content",
                    maid.getGameProfile().getName());
            sendWishScreen(maid, viewMode, null,
                    Component.translatable("message.companion_contract.wish.error.empty_content").getString());
            return;
        }

        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        if (wishData.countActiveWishesForMaid(maid.getUUID()) >= PlayerMaidWishSavedData.MAX_ACTIVE_WISHES_PER_MAID) {
            PlayerMaidMod.LOGGER.warn("[StarWish] Rejected createWish from {}: already at max active wishes ({})",
                    maid.getGameProfile().getName(), PlayerMaidWishSavedData.MAX_ACTIVE_WISHES_PER_MAID);
            sendWishScreen(maid, viewMode, null,
                    Component.translatable("message.companion_contract.wish.error.max_active").getString());
            return;
        }

        String giftItemId = "";
        int giftCount = 0;
        Item resolvedGiftItem = null;
        if (rawGiftItemId != null && !rawGiftItemId.isBlank()) {
            Item item = resolveGiftItem(rawGiftItemId.trim());
            if (item == null) {
                PlayerMaidMod.LOGGER.warn("[StarWish] Rejected createWish from {}: invalid gift item '{}'",
                        maid.getGameProfile().getName(), rawGiftItemId);
                sendWishScreen(maid, viewMode, null,
                        Component.translatable("message.companion_contract.wish.error.invalid_gift").getString());
                return;
            }
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
            resolvedGiftItem = item;
            giftItemId = key != null ? key.toString() : rawGiftItemId.trim();
            giftCount = Mth.clamp(rawGiftCount, 1, PlayerMaidWishSavedData.MAX_GIFT_COUNT);
        }

        UUID masterUuid = relation.masterUuid().orElse(maid.getUUID());
        String maidName = maid.getGameProfile().getName();
        long now = server.overworld().getGameTime();
        long expireTicks = CompanionCommonConfig.getWishExpireTicks();
        long expireAt = now + expireTicks;

        ActiveWish wish = new ActiveWish(
                wishData.allocateWishId(),
                maid.getUUID(),
                maidName,
                masterUuid,
                selfContract,
                content,
                giftItemId,
                giftCount,
                now,
                expireAt,
                -1L,
                "",
                false
        );
        wishData.addActiveWish(wish);

        PlayerMaidMod.LOGGER.info("[StarWish] Created wish id={} maid={} self={} gift={}x{} content='{}'",
                wish.wishId(), maidName, selfContract,
                giftItemId.isEmpty() ? "none" : giftItemId, giftCount, content);

        // Broadcast wishing emoji & subtle sound
        broadcastWishEmoji(maid, EMOJI_CREATE, 80);
        maid.serverLevel().playSound(null, maid.getX(), maid.getY(), maid.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 1.3F);

        String durationText = formatDuration(expireTicks);
        if (selfContract) {
            maid.sendSystemMessage(Component.translatable(
                    "message.companion_contract.wish.created_self",
                    content,
                    durationText
            ).withStyle(ChatFormatting.AQUA));
        } else {
            String masterName = resolveMasterName(server, relation);
            maid.sendSystemMessage(Component.translatable(
                    "message.companion_contract.wish.created_maid",
                    masterName,
                    durationText
            ).withStyle(ChatFormatting.LIGHT_PURPLE));

            ServerPlayer onlineMaster = server.getPlayerList().getPlayer(masterUuid);
            if (onlineMaster != null) {
                if (resolvedGiftItem != null) {
                    onlineMaster.sendSystemMessage(Component.translatable(
                            "message.companion_contract.wish.created_master_gift",
                            maidName,
                            content,
                            resolvedGiftItem.getDescription(),
                            giftCount
                    ).withStyle(ChatFormatting.GOLD));
                } else {
                    onlineMaster.sendSystemMessage(Component.translatable(
                            "message.companion_contract.wish.created_master_text",
                            maidName,
                            content
                    ).withStyle(ChatFormatting.GOLD));
                }
                onlineMaster.serverLevel().playSound(null, onlineMaster.getX(), onlineMaster.getY(), onlineMaster.getZ(),
                        SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.75F, 1.25F);
            }
        }

        sendWishScreen(
                maid,
                viewMode,
                null,
                Component.translatable("message.companion_contract.wish.feedback.created").getString()
        );
    }

    // ==================== REMIND MASTER ====================

    public static void remindMaster(ServerPlayer maid, long wishId) {
        MinecraftServer server = maid.getServer();
        if (server == null) {
            return;
        }
        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        ActiveWish wish = wishData.findActiveWish(wishId);
        if (wish == null || !wish.maidUuid().equals(maid.getUUID()) || wish.selfContract()) {
            PlayerMaidMod.LOGGER.warn("[StarWish] Rejected remindMaster from {}: wish id={} not found or not remindable",
                    maid.getGameProfile().getName(), wishId);
            return;
        }

        long now = server.overworld().getGameTime();
        if (wish.lastRemindGameTime() >= 0L && now - wish.lastRemindGameTime() < REMIND_COOLDOWN_TICKS) {
            long remainTicks = REMIND_COOLDOWN_TICKS - (now - wish.lastRemindGameTime());
            String msg = Component.translatable(
                    "message.companion_contract.wish.error.remind_cooldown",
                    formatShortCooldown(remainTicks)
            ).getString();
            PlayerMaidMod.LOGGER.warn("[StarWish] Rejected remindMaster from {}: cooldown active ({}t left)",
                    maid.getGameProfile().getName(), remainTicks);
            sendWishScreen(maid, MODE_MAID, null, msg);
            return;
        }

        MaidRelationData relation = MaidRelationManager.getRelation(maid);
        UUID masterUuid = relation.masterUuid().orElse(wish.masterUuid());
        String masterName = resolveMasterName(server, relation);
        String maidName = maid.getGameProfile().getName();
        long remainExpire = Math.max(0L, wish.expireGameTime() - now);

        int lineIdx = 1 + ThreadLocalRandom.current().nextInt(5);
        Component remindMsg = (lineIdx == 2)
                ? Component.translatable("message.companion_contract.wish.remind.2",
                maidName, wish.content(), formatDuration(remainExpire)).withStyle(ChatFormatting.GOLD)
                : Component.translatable("message.companion_contract.wish.remind." + lineIdx,
                maidName).withStyle(ChatFormatting.GOLD);

        String feedback;
        ServerPlayer onlineMaster = server.getPlayerList().getPlayer(masterUuid);
        if (onlineMaster != null) {
            wishData.updateActiveWish(wish.withRemind(now, false));
            onlineMaster.sendSystemMessage(remindMsg);
            onlineMaster.serverLevel().playSound(null, onlineMaster.getX(), onlineMaster.getY(), onlineMaster.getZ(),
                    SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.85F, 1.35F);
            Component maidNotice = Component.translatable(
                    "message.companion_contract.wish.remind_sent",
                    masterName
            ).withStyle(ChatFormatting.LIGHT_PURPLE);
            maid.sendSystemMessage(maidNotice);
            feedback = maidNotice.getString();
        } else {
            wishData.updateActiveWish(wish.withRemind(now, true));
            Component maidNotice = Component.translatable(
                    "message.companion_contract.wish.remind_offline",
                    masterName
            ).withStyle(ChatFormatting.YELLOW);
            maid.sendSystemMessage(maidNotice);
            feedback = maidNotice.getString();
        }

        broadcastWishEmoji(maid, pickRandom(EMOJI_REMIND), 80);
        sendWishScreen(maid, MODE_MAID, null, feedback);
    }

    // ==================== CANCEL WISH ====================

    public static void cancelWish(ServerPlayer maid, long wishId) {
        MinecraftServer server = maid.getServer();
        if (server == null) {
            return;
        }
        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        ActiveWish wish = wishData.findActiveWish(wishId);
        if (wish == null || !wish.maidUuid().equals(maid.getUUID())) {
            PlayerMaidMod.LOGGER.warn("[StarWish] Rejected cancelWish from {}: wish id={} not owned",
                    maid.getGameProfile().getName(), wishId);
            return;
        }
        wishData.removeActiveWish(wishId);
        Component notice = Component.translatable("message.companion_contract.wish.cancelled", wish.content())
                .withStyle(ChatFormatting.GRAY);
        maid.sendSystemMessage(notice);
        sendWishScreen(
                maid,
                wish.selfContract() ? MODE_SELF_CONTRACT : MODE_MAID,
                null,
                notice.getString()
        );
    }

    // ==================== FULFILL WISH ====================

    public static void fulfillWish(
            ServerPlayer actor,
            long wishId,
            String rawReply,
            @Nullable UUID returnFilterMaidUuid
    ) {
        MinecraftServer server = actor.getServer();
        if (server == null) {
            return;
        }
        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        ActiveWish wish = wishData.findActiveWish(wishId);
        if (wish == null) {
            PlayerMaidMod.LOGGER.warn("[StarWish] Rejected fulfillWish from {}: wish id={} not found",
                    actor.getGameProfile().getName(), wishId);
            return;
        }

        long now = server.overworld().getGameTime();
        long currentDay = server.overworld().getDayTime() / 24000L + 1L;
        String reply = PlayerMaidWishSavedData.sanitizeText(rawReply, PlayerMaidWishSavedData.MAX_REPLY_LENGTH);

        Item giftItem = resolveGiftItem(wish.giftItemId());
        if (wish.hasGift() && giftItem == null) {
            PlayerMaidMod.LOGGER.warn("[StarWish] Rejected fulfillWish from {}: invalid gift '{}' on wish id={}",
                    actor.getGameProfile().getName(), wish.giftItemId(), wishId);
            int mode = wish.selfContract() ? MODE_SELF_CONTRACT : MODE_MASTER;
            sendWishScreen(actor, mode, wish.selfContract() ? null : returnFilterMaidUuid,
                    Component.translatable("message.companion_contract.wish.error.invalid_gift").getString());
            return;
        }

        // Case A: Water Mirror self-contract fulfillment (checks inventory, does NOT consume items)
        if (wish.selfContract()) {
            if (!wish.maidUuid().equals(actor.getUUID()) || !MaidRelationManager.isSelfContract(actor)) {
                PlayerMaidMod.LOGGER.warn("[StarWish] Rejected self fulfillWish from {}: not self-contract owner",
                        actor.getGameProfile().getName());
                return;
            }
            if (wish.hasGift() && giftItem != null) {
                int have = countItemInInventory(actor.getInventory(), giftItem);
                if (have < wish.giftCount()) {
                    PlayerMaidMod.LOGGER.warn("[StarWish] Rejected self fulfillWish from {}: missing gift {} ({}/{})",
                            actor.getGameProfile().getName(), wish.giftItemId(), have, wish.giftCount());
                    String err = Component.translatable(
                            "message.companion_contract.wish.error.not_enough_gift",
                            giftItem.getDescription(),
                            wish.giftCount(),
                            have
                    ).getString();
                    sendWishScreen(actor, MODE_SELF_CONTRACT, null, err);
                    return;
                }
            }

            wishData.removeActiveWish(wishId);
            boolean grantedFav = tryGrantWishFavorability(server, wishData, actor.getUUID(), now);
            wishData.addMemory(actor.getUUID(), new WishMemory(
                    wish.wishId(),
                    wish.maidUuid(),
                    actor.getGameProfile().getName(),
                    actor.getGameProfile().getName(),
                    true,
                    wish.content(),
                    wish.giftItemId(),
                    wish.giftCount(),
                    "",
                    now,
                    currentDay
            ));

            spawnCelebrationEffects(actor, true);
            broadcastWishEmoji(actor, pickRandom(EMOJI_FULFILL_SELF), 100);
            DiaryManager.onWishFulfilled(actor, wish.content());

            int idx = 1 + ThreadLocalRandom.current().nextInt(2);
            String key = grantedFav
                    ? "message.companion_contract.wish.fulfilled_self." + idx
                    : "message.companion_contract.wish.fulfilled_self_cd." + idx;
            Component msg = Component.translatable(key, wish.content()).withStyle(ChatFormatting.AQUA);
            actor.sendSystemMessage(msg);

            sendWishScreen(actor, MODE_SELF_CONTRACT, null, msg.getString());
            return;
        }

        // Case B: Master fulfilling contracted player maid's wish
        if (!MaidRelationManager.isSuperiorMaster(server, actor.getUUID(), wish.maidUuid())) {
            PlayerMaidMod.LOGGER.warn("[StarWish] Rejected fulfillWish from {}: not superior master of {}",
                    actor.getGameProfile().getName(), wish.maidUuid());
            String err = Component.translatable("message.companion_contract.roster.not_your_maid").getString();
            sendWishScreen(actor, MODE_MASTER, returnFilterMaidUuid, err);
            return;
        }

        List<ItemStack> deliveredGifts = new ArrayList<>();
        if (wish.hasGift() && giftItem != null) {
            int have = countItemInInventory(actor.getInventory(), giftItem);
            if (have < wish.giftCount()) {
                PlayerMaidMod.LOGGER.warn("[StarWish] Rejected master fulfillWish from {}: missing gift {} ({}/{})",
                        actor.getGameProfile().getName(), wish.giftItemId(), have, wish.giftCount());
                String err = Component.translatable(
                        "message.companion_contract.wish.error.not_enough_gift",
                        giftItem.getDescription(),
                        wish.giftCount(),
                        have
                ).getString();
                sendWishScreen(actor, MODE_MASTER, returnFilterMaidUuid, err);
                return;
            }
            deliveredGifts = consumeItemsFromInventory(actor, giftItem, wish.giftCount());
        }

        wishData.removeActiveWish(wishId);
        boolean grantedFav = tryGrantWishFavorability(server, wishData, wish.maidUuid(), now);
        String masterName = actor.getGameProfile().getName();
        ServerPlayer onlineMaid = server.getPlayerList().getPlayer(wish.maidUuid());
        String maidName = onlineMaid != null ? onlineMaid.getGameProfile().getName() : wish.maidName();

        wishData.addMemory(wish.maidUuid(), new WishMemory(
                wish.wishId(),
                wish.maidUuid(),
                maidName,
                masterName,
                false,
                wish.content(),
                wish.giftItemId(),
                wish.giftCount(),
                reply,
                now,
                currentDay
        ));

        // Master celebration & message
        spawnCelebrationEffects(actor, false);
        String masterKey = grantedFav
                ? "message.companion_contract.wish.fulfilled_master"
                : "message.companion_contract.wish.fulfilled_master_cd";
        Component masterMsg = Component.translatable(masterKey, maidName, wish.content())
                .withStyle(ChatFormatting.GOLD);
        actor.sendSystemMessage(masterMsg);

        // Build maid message(s)
        int maidIdx = 1 + ThreadLocalRandom.current().nextInt(3);
        String maidKey = grantedFav
                ? "message.companion_contract.wish.fulfilled_maid." + maidIdx
                : "message.companion_contract.wish.fulfilled_maid_cd." + maidIdx;
        Component maidMsg = Component.translatable(maidKey, masterName, wish.content())
                .withStyle(ChatFormatting.LIGHT_PURPLE);

        if (onlineMaid != null) {
            if (!deliveredGifts.isEmpty()) {
                giveOrDropItems(onlineMaid, deliveredGifts);
            }
            onlineMaid.sendSystemMessage(maidMsg);
            if (!reply.isEmpty()) {
                onlineMaid.sendSystemMessage(Component.translatable(
                        "message.companion_contract.wish.master_reply_line",
                        reply
                ).withStyle(ChatFormatting.GOLD));
            }
            spawnCelebrationEffects(onlineMaid, false);
            broadcastWishEmoji(onlineMaid, pickRandom(EMOJI_FULFILL_DUO), 100);
            DiaryManager.onWishFulfilled(onlineMaid, wish.content());
        } else {
            wishData.queueOfflineNotice(wish.maidUuid(), maidMsg);
            if (!reply.isEmpty()) {
                wishData.queueOfflineNotice(wish.maidUuid(), Component.translatable(
                        "message.companion_contract.wish.master_reply_line",
                        reply
                ).withStyle(ChatFormatting.GOLD));
            }
            if (!deliveredGifts.isEmpty() && giftItem != null) {
                wishData.queuePendingGifts(wish.maidUuid(), deliveredGifts);
                wishData.queueOfflineNotice(wish.maidUuid(), Component.translatable(
                        "message.companion_contract.wish.offline_gift_received",
                        giftItem.getDescription(),
                        wish.giftCount()
                ).withStyle(ChatFormatting.AQUA));
            }
        }

        sendWishScreen(actor, MODE_MASTER, returnFilterMaidUuid, masterMsg.getString());
    }

    // ==================== REPLY LATER ====================

    public static void replyWish(
            ServerPlayer master,
            long wishId,
            String rawReply,
            @Nullable UUID returnFilterMaidUuid
    ) {
        MinecraftServer server = master.getServer();
        if (server == null) {
            return;
        }
        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        ActiveWish wish = wishData.findActiveWish(wishId);
        if (wish == null || wish.selfContract()) {
            PlayerMaidMod.LOGGER.warn("[StarWish] Rejected replyWish from {}: wish id={} not found or self-contract",
                    master.getGameProfile().getName(), wishId);
            return;
        }
        if (!MaidRelationManager.isSuperiorMaster(server, master.getUUID(), wish.maidUuid())) {
            PlayerMaidMod.LOGGER.warn("[StarWish] Rejected replyWish from {}: not superior master of {}",
                    master.getGameProfile().getName(), wish.maidUuid());
            return;
        }

        String reply = PlayerMaidWishSavedData.sanitizeText(rawReply, PlayerMaidWishSavedData.MAX_REPLY_LENGTH);
        if (reply.isEmpty()) {
            PlayerMaidMod.LOGGER.warn("[StarWish] Rejected replyWish from {}: empty reply",
                    master.getGameProfile().getName());
            sendWishScreen(master, MODE_MASTER, returnFilterMaidUuid,
                    Component.translatable("message.companion_contract.wish.error.empty_reply").getString());
            return;
        }

        wishData.updateActiveWish(wish.withMasterReply(reply));
        String masterName = master.getGameProfile().getName();
        ServerPlayer onlineMaid = server.getPlayerList().getPlayer(wish.maidUuid());
        String maidName = onlineMaid != null ? onlineMaid.getGameProfile().getName() : wish.maidName();

        Component maidMsg = Component.translatable(
                "message.companion_contract.wish.reply_received",
                masterName,
                wish.content(),
                reply
        ).withStyle(ChatFormatting.AQUA);

        if (onlineMaid != null) {
            onlineMaid.sendSystemMessage(maidMsg);
            onlineMaid.serverLevel().playSound(null, onlineMaid.getX(), onlineMaid.getY(), onlineMaid.getZ(),
                    SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.7F, 1.4F);
        } else {
            wishData.queueOfflineNotice(wish.maidUuid(), maidMsg);
        }

        Component masterNotice = Component.translatable(
                "message.companion_contract.wish.reply_sent",
                maidName
        ).withStyle(ChatFormatting.GREEN);
        master.sendSystemMessage(masterNotice);

        sendWishScreen(master, MODE_MASTER, returnFilterMaidUuid, masterNotice.getString());
    }

    // ==================== EXPIRATION TICK & LOGIN DELIVERY ====================

    public static void tick(MinecraftServer server) {
        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        List<ActiveWish> snapshot = wishData.getAllActiveWishesSnapshot();
        if (snapshot.isEmpty()) {
            return;
        }
        long now = server.overworld().getGameTime();
        boolean penaltyEnabled = CompanionCommonConfig.isWishExpireFavorabilityPenalty();

        for (ActiveWish wish : snapshot) {
            if (now < wish.expireGameTime()) {
                continue;
            }
            wishData.removeActiveWish(wish.wishId());

            if (penaltyEnabled) {
                applyFavorabilityDelta(server, wish.maidUuid(), EXPIRE_PENALTY_AMOUNT);
            }

            ServerPlayer onlineMaid = server.getPlayerList().getPlayer(wish.maidUuid());
            String maidName = onlineMaid != null ? onlineMaid.getGameProfile().getName() : wish.maidName();

            if (onlineMaid != null) {
                broadcastWishEmoji(onlineMaid, pickRandom(EMOJI_EXPIRED), 100);
                DiaryManager.onWishExpired(onlineMaid);
            }

            if (wish.selfContract()) {
                String key = penaltyEnabled
                        ? "message.companion_contract.wish.expired_self_penalty"
                        : "message.companion_contract.wish.expired_self";
                Component msg = Component.translatable(key, wish.content()).withStyle(ChatFormatting.GRAY);
                if (onlineMaid != null) {
                    onlineMaid.sendSystemMessage(msg);
                } else {
                    wishData.queueOfflineNotice(wish.maidUuid(), msg);
                }
            } else {
                int maidIdx = 1 + ThreadLocalRandom.current().nextInt(2);
                String maidKey = (penaltyEnabled
                        ? "message.companion_contract.wish.expired_maid_penalty."
                        : "message.companion_contract.wish.expired_maid.") + maidIdx;
                Component maidMsg = Component.translatable(maidKey, wish.content()).withStyle(ChatFormatting.GRAY);
                if (onlineMaid != null) {
                    onlineMaid.sendSystemMessage(maidMsg);
                } else {
                    wishData.queueOfflineNotice(wish.maidUuid(), maidMsg);
                }

                int masterIdx = 1 + ThreadLocalRandom.current().nextInt(2);
                String masterKey = (penaltyEnabled
                        ? "message.companion_contract.wish.expired_master_penalty."
                        : "message.companion_contract.wish.expired_master.") + masterIdx;
                Component masterMsg = Component.translatable(masterKey, maidName, wish.content())
                        .withStyle(ChatFormatting.YELLOW);
                ServerPlayer onlineMaster = server.getPlayerList().getPlayer(wish.masterUuid());
                if (onlineMaster != null) {
                    onlineMaster.sendSystemMessage(masterMsg);
                } else {
                    wishData.queueOfflineNotice(wish.masterUuid(), masterMsg);
                }
            }
        }
    }

    public static void onPlayerLogin(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);

        // 1. Deliver offline queued wish gifts
        List<ItemStack> gifts = wishData.pollPendingGifts(player.getUUID());
        if (!gifts.isEmpty()) {
            giveOrDropItems(player, gifts);
        }

        // 2. Deliver queued offline wish notifications
        List<Component> notices = wishData.pollOfflineNotices(player.getUUID());
        for (Component msg : notices) {
            player.sendSystemMessage(msg);
        }

        // 3. Summarize pending wishes & relay offline reminders for masters logging in
        List<ActiveWish> pendingForMaster = wishData.getActiveWishesForMaster(server, player.getUUID());
        if (!pendingForMaster.isEmpty()) {
            player.sendSystemMessage(Component.translatable(
                    "message.companion_contract.wish.login_pending_summary",
                    pendingForMaster.size()
            ).withStyle(ChatFormatting.GOLD));

            for (ActiveWish w : pendingForMaster) {
                if (w.pendingOfflineRemind()) {
                    wishData.updateActiveWish(w.withPendingOfflineRemind(false));
                    player.sendSystemMessage(Component.translatable(
                            "message.companion_contract.wish.login_offline_remind",
                            w.maidName(),
                            w.content()
                    ).withStyle(ChatFormatting.GOLD));
                }
            }
        }
    }

    // ==================== ROSTER & CLIENT PUBLIC HELPERS ====================

    public static int getPendingWishCount(MinecraftServer server, UUID maidUuid) {
        return PlayerMaidWishSavedData.get(server).countActiveWishesForMaid(maidUuid);
    }

    @Nullable
    public static Item resolveGiftItem(@Nullable String itemId) {
        if (itemId == null || itemId.isBlank()) {
            return null;
        }
        ResourceLocation loc = ResourceLocation.tryParse(itemId);
        if (loc == null || !ForgeRegistries.ITEMS.containsKey(loc)) {
            return null;
        }
        Item item = ForgeRegistries.ITEMS.getValue(loc);
        return (item == null || item == Items.AIR) ? null : item;
    }

    public static int countItemInInventory(Inventory inventory, Item targetItem) {
        int total = 0;
        for (ItemStack stack : inventory.items) {
            if (!stack.isEmpty() && stack.is(targetItem)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    public static String formatDuration(long ticks) {
        long totalSeconds = Math.max(0L, ticks / 20L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0) {
            return Component.translatable("gui.companion_contract.wish.time_hm", hours, minutes).getString();
        }
        if (minutes > 0) {
            return Component.translatable("gui.companion_contract.wish.time_m", minutes).getString();
        }
        return Component.translatable("gui.companion_contract.wish.time_s", Math.max(1L, seconds)).getString();
    }

    private static String formatShortCooldown(long ticks) {
        long totalSeconds = Math.max(1L, (ticks + 19L) / 20L);
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        if (minutes > 0) {
            return Component.translatable("gui.companion_contract.wish.time_ms", minutes, seconds).getString();
        }
        return Component.translatable("gui.companion_contract.wish.time_s", seconds).getString();
    }

    // ==================== INTERNAL HELPERS ====================

    private static boolean hasAnySubordinatePlayerMaid(MinecraftServer server, UUID masterUuid) {
        for (MaidRelationManager.ManagedMaidInfo info : MaidRelationManager.collectManagedMaids(server, masterUuid)) {
            if (!info.selfContract()) {
                return true;
            }
        }
        return false;
    }

    private static List<WishMemory> collectMasterMemories(
            MinecraftServer server,
            PlayerMaidWishSavedData wishData,
            UUID masterUuid
    ) {
        List<WishMemory> all = new ArrayList<>();
        for (MaidRelationManager.ManagedMaidInfo info : MaidRelationManager.collectManagedMaids(server, masterUuid)) {
            if (info.selfContract()) {
                continue;
            }
            all.addAll(wishData.getMemoriesForMaid(info.maidUuid()));
        }
        all.sort(Comparator.comparingLong(WishMemory::fulfilledGameTime).reversed());
        if (all.size() > 30) {
            return new ArrayList<>(all.subList(0, 30));
        }
        return all;
    }

    private static boolean tryGrantWishFavorability(
            MinecraftServer server,
            PlayerMaidWishSavedData wishData,
            UUID maidUuid,
            long now
    ) {
        long last = wishData.getLastFavRewardGameTime(maidUuid);
        if (last >= 0L && now - last < FAV_REWARD_COOLDOWN_TICKS) {
            return false;
        }
        wishData.setLastFavRewardGameTime(maidUuid, now);
        applyFavorabilityDelta(server, maidUuid, FAV_REWARD_AMOUNT);
        return true;
    }

    private static void applyFavorabilityDelta(MinecraftServer server, UUID maidUuid, int delta) {
        ServerPlayer onlineMaid = server.getPlayerList().getPlayer(maidUuid);
        if (onlineMaid != null) {
            FavorabilityManager.addFavorability(onlineMaid, delta);
            return;
        }
        PlayerMaidSavedData savedData = PlayerMaidSavedData.get(server);
        PlayerMaidSavedData.MaidEntry entry = savedData.getMaid(maidUuid);
        if (entry != null) {
            int nextFav = MaidRelationData.clampFavorability(entry.favorability() + delta);
            savedData.updateFavorability(maidUuid, nextFav);
        }
    }

    private static void spawnCelebrationEffects(ServerPlayer player, boolean selfContract) {
        ServerLevel level = player.serverLevel();
        level.sendParticles(
                ParticleTypes.HEART,
                player.getX(), player.getY() + 1.25D, player.getZ(),
                selfContract ? 6 : 12,
                0.45D, 0.55D, 0.45D,
                0.06D
        );
        level.sendParticles(
                ParticleTypes.END_ROD,
                player.getX(), player.getY() + 1.0D, player.getZ(),
                14,
                0.55D, 0.65D, 0.55D,
                0.04D
        );
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.55F, 1.35F);

        // Cozy celebration buffs aligned with 1.21.1: Luck I (3 min) + Regeneration I (10s)
        player.addEffect(new MobEffectInstance(MobEffects.LUCK, COZY_LUCK_DURATION_TICKS, 0, true, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, COZY_REGEN_DURATION_TICKS, 0, true, false, true));
    }

    private static void broadcastWishEmoji(ServerPlayer player, String emojiFile, int durationTicks) {
        ResourceLocation texture = new ResourceLocation("touhou_little_maid", EMOJI_PREFIX + emojiFile);
        SyncMaidEmojiPacket packet = new SyncMaidEmojiPacket(player.getUUID(), texture, durationTicks);
        ServerLevel level = player.serverLevel();
        for (ServerPlayer viewer : level.players()) {
            if (viewer == player || viewer.distanceToSqr(player) <= EMOJI_BROADCAST_RANGE_SQR) {
                ModNetwork.sendToPlayer(viewer, packet);
            }
        }
    }

    private static String pickRandom(String[] pool) {
        return pool[ThreadLocalRandom.current().nextInt(pool.length)];
    }

    private static List<ItemStack> consumeItemsFromInventory(ServerPlayer player, Item targetItem, int count) {
        List<ItemStack> extracted = new ArrayList<>();
        int remaining = count;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.items.size() && remaining > 0; i++) {
            ItemStack stack = inv.items.get(i);
            if (stack.isEmpty() || !stack.is(targetItem)) {
                continue;
            }
            int take = Math.min(remaining, stack.getCount());
            ItemStack split = stack.split(take);
            if (!split.isEmpty()) {
                extracted.add(split);
                remaining -= split.getCount();
            }
        }
        inv.setChanged();
        player.inventoryMenu.broadcastChanges();
        return extracted;
    }

    private static void giveOrDropItems(ServerPlayer receiver, List<ItemStack> items) {
        for (ItemStack stack : items) {
            if (stack.isEmpty()) {
                continue;
            }
            ItemStack copy = stack.copy();
            boolean added = receiver.getInventory().add(copy);
            if (!added || !copy.isEmpty()) {
                receiver.drop(copy, false);
            }
        }
        receiver.getInventory().setChanged();
        receiver.inventoryMenu.broadcastChanges();
    }

    private static String resolveMasterName(MinecraftServer server, MaidRelationData relation) {
        if (!relation.masterName().isEmpty()) {
            return relation.masterName();
        }
        return relation.masterUuid()
                .map(uuid -> resolvePlayerName(server, uuid))
                .orElse("Master");
    }

    private static String resolvePlayerName(MinecraftServer server, UUID playerUuid) {
        return MaidRelationManager.resolvePlayerName(server, PlayerMaidSavedData.get(server), playerUuid, null);
    }
}
