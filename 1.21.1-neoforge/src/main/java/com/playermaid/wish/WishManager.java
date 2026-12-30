package com.playermaid.wish;

import com.playermaid.attachment.MaidRelationData;
import com.playermaid.config.CompanionCommonConfig;
import com.playermaid.data.PlayerMaidSavedData;
import com.playermaid.data.PlayerMaidWishSavedData;
import com.playermaid.data.PlayerMaidWishSavedData.ActiveWish;
import com.playermaid.data.PlayerMaidWishSavedData.WishMemory;
import com.playermaid.diary.DiaryManager;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.network.OpenWishScreenPayload;
import com.playermaid.network.SyncMaidEmojiPayload;
import com.playermaid.network.WishActionPayload;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Server-authoritative coordinator for the Star Wish Ema system:
 * wish creation, master reminders (5m CD), cancellation, fulfillment (with gift transfer,
 * +4 favorability with 20m anti-farm CD, emojis, particles, buffs & Teatime Diary hook),
 * replies, overworld gameTime expiration scan (-1 optional penalty), and offline login delivery.
 */
public final class WishManager {

    public static final int MODE_MAID = 0;
    public static final int MODE_SELF_CONTRACT = 1;
    public static final int MODE_MASTER = 2;

    public static final long REMIND_COOLDOWN_TICKS = 6000L;       // 5 minutes
    public static final long FAV_REWARD_COOLDOWN_TICKS = 24000L;  // 20 minutes
    public static final int FULFILL_FAV_REWARD = 4;
    public static final int EXPIRE_FAV_PENALTY = 1;

    private static final double EMOJI_BROADCAST_RANGE_SQR = 48.0D * 48.0D;
    private static final String COMP_PREFIX = "$COMP$";

    private static final String EMOJI_CREATE = "emoji_18";
    private static final String[] EMOJIS_REMIND = {"emoji_16", "emoji_03", "emoji_13"};
    private static final String[] EMOJIS_FULFILL_PAIR = {"emoji_02", "emoji_07", "emoji_08"};
    private static final String[] EMOJIS_FULFILL_SELF = {"emoji_07", "emoji_08"};
    private static final String[] EMOJIS_EXPIRE = {"emoji_17", "emoji_15"};

    private WishManager() {
    }

    // ==================== Opening Wish Screens ====================

    /**
     * Handles right-clicking the Star Wish Ema item on the server.
     */
    public static void openFromItem(ServerPlayer player, boolean sneaking) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        boolean selfContract = MaidRelationManager.isSelfContract(player);
        boolean isMaid = !selfContract && MaidRelationManager.getRelation(player).hasMaster();
        boolean isMaster = hasAnyManagedPlayerMaid(server, player.getUUID());

        if (selfContract) {
            sendWishScreen(player, MODE_SELF_CONTRACT, null, "");
            return;
        }
        if (isMaid) {
            if (sneaking && isMaster) {
                sendWishScreen(player, MODE_MASTER, null, "");
            } else {
                sendWishScreen(player, MODE_MAID, null, "");
            }
            return;
        }
        if (isMaster) {
            sendWishScreen(player, MODE_MASTER, null, "");
            return;
        }

        player.displayClientMessage(
                Component.translatable("message.companion_contract.wish.no_contract")
                        .withStyle(ChatFormatting.YELLOW),
                true
        );
    }

    /**
     * Handles explicit open/switch requests from Maid Roster or StarWishScreen top switch button.
     */
    public static void handleOpenRequest(ServerPlayer player, @Nullable UUID targetMaidUuid, boolean masterView) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        boolean selfContract = MaidRelationManager.isSelfContract(player);
        boolean isMaid = !selfContract && MaidRelationManager.getRelation(player).hasMaster();
        boolean isMaster = hasAnyManagedPlayerMaid(server, player.getUUID());

        if (masterView) {
            if (targetMaidUuid != null && targetMaidUuid.equals(player.getUUID()) && selfContract) {
                sendWishScreen(player, MODE_SELF_CONTRACT, null, "");
                return;
            }
            if (!isMaster) {
                if (selfContract) {
                    sendWishScreen(player, MODE_SELF_CONTRACT, null, "");
                } else if (isMaid) {
                    sendWishScreen(player, MODE_MAID, null, "");
                } else {
                    player.displayClientMessage(
                            Component.translatable("message.companion_contract.wish.no_contract")
                                    .withStyle(ChatFormatting.YELLOW),
                            true
                    );
                }
                return;
            }
            UUID validFilter = (targetMaidUuid != null
                    && !targetMaidUuid.equals(player.getUUID())
                    && MaidRelationManager.isSuperiorMaster(server, player.getUUID(), targetMaidUuid))
                    ? targetMaidUuid
                    : null;
            sendWishScreen(player, MODE_MASTER, validFilter, "");
        } else {
            if (selfContract) {
                sendWishScreen(player, MODE_SELF_CONTRACT, null, "");
            } else if (isMaid) {
                sendWishScreen(player, MODE_MAID, null, "");
            } else if (isMaster) {
                sendWishScreen(player, MODE_MASTER, null, "");
            } else {
                player.displayClientMessage(
                        Component.translatable("message.companion_contract.wish.no_contract")
                                .withStyle(ChatFormatting.YELLOW),
                        true
                );
            }
        }
    }

    public static void sendWishScreen(
            ServerPlayer viewer,
            int mode,
            @Nullable UUID filterMaidUuid,
            String feedbackText
    ) {
        MinecraftServer server = viewer.getServer();
        if (server == null) {
            return;
        }
        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        long owNow = server.overworld().getGameTime();
        boolean selfContract = MaidRelationManager.isSelfContract(viewer);
        boolean isMaid = !selfContract && MaidRelationManager.getRelation(viewer).hasMaster();
        boolean isMaster = hasAnyManagedPlayerMaid(server, viewer.getUUID());

        String headerTarget = "";
        List<ActiveWish> active;
        List<WishMemory> memories;

        if (mode == MODE_MASTER) {
            Set<UUID> managed = collectManagedNonSelfMaidUuids(server, viewer.getUUID());
            List<ActiveWish> allMasterWishes = wishData.getActiveWishesForMaster(managed, viewer.getUUID());
            if (filterMaidUuid != null) {
                active = new ArrayList<>();
                for (ActiveWish w : allMasterWishes) {
                    if (w.maidUuid().equals(filterMaidUuid)) {
                        active.add(w);
                    }
                }
                headerTarget = resolvePlayerName(server, filterMaidUuid);
                memories = wishData.getMemories(filterMaidUuid);
            } else {
                active = allMasterWishes;
                memories = List.of();
            }
        } else {
            active = wishData.getActiveWishesForMaid(viewer.getUUID());
            memories = wishData.getMemories(viewer.getUUID());
            if (mode == MODE_MAID) {
                headerTarget = MaidRelationManager.getRelation(viewer).masterName();
            }
        }

        PacketDistributor.sendToPlayer(
                viewer,
                new OpenWishScreenPayload(
                        mode,
                        isMaster,
                        isMaid || selfContract,
                        headerTarget == null ? "" : headerTarget,
                        filterMaidUuid,
                        owNow,
                        CompanionCommonConfig.getWishExpireMinutes(),
                        CompanionCommonConfig.isWishExpireFavorabilityPenalty(),
                        active,
                        memories,
                        feedbackText == null ? "" : feedbackText
                )
        );
    }

    // ==================== Unified C2S Action Dispatcher ====================

    public static void handleAction(ServerPlayer actor, WishActionPayload payload) {
        switch (payload.action()) {
            case WishActionPayload.ACTION_CREATE -> createWish(actor, payload.content(), payload.giftItemId(), payload.giftCount());
            case WishActionPayload.ACTION_REMIND -> remindMaster(actor, payload.wishId());
            case WishActionPayload.ACTION_CANCEL -> cancelWish(actor, payload.wishId());
            case WishActionPayload.ACTION_FULFILL -> fulfillWish(actor, payload.wishId(), payload.replyText(), payload.returnFilterMaidUuid());
            case WishActionPayload.ACTION_REPLY -> replyWish(actor, payload.wishId(), payload.replyText(), payload.returnFilterMaidUuid());
            default -> {
            }
        }
    }

    // ==================== 1. Create Wish ====================

    public static void createWish(ServerPlayer maid, String rawContent, String rawGiftItemId, int rawGiftCount) {
        MinecraftServer server = maid.getServer();
        if (server == null) {
            return;
        }
        MaidRelationData relation = MaidRelationManager.getRelation(maid);
        if (!relation.hasMaster()) {
            maid.displayClientMessage(
                    Component.translatable("message.companion_contract.wish.no_contract").withStyle(ChatFormatting.YELLOW),
                    true
            );
            return;
        }
        boolean selfContract = relation.isSelfContract(maid);
        int viewMode = selfContract ? MODE_SELF_CONTRACT : MODE_MAID;

        String content = PlayerMaidWishSavedData.sanitizeText(rawContent, PlayerMaidWishSavedData.MAX_CONTENT_LENGTH);
        if (content.isEmpty()) {
            sendWishScreen(maid, viewMode, null, Component.translatable("message.companion_contract.wish.error.empty_content").getString());
            return;
        }

        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        if (wishData.countActiveWishesForMaid(maid.getUUID()) >= PlayerMaidWishSavedData.MAX_ACTIVE_WISHES_PER_MAID) {
            sendWishScreen(maid, viewMode, null, Component.translatable("message.companion_contract.wish.error.max_active").getString());
            return;
        }

        String giftItemId = "";
        int giftCount = 0;
        Item giftItem = null;
        if (rawGiftItemId != null && !rawGiftItemId.isBlank()) {
            giftItem = resolveGiftItem(rawGiftItemId.trim());
            if (giftItem != null) {
                giftItemId = BuiltInRegistries.ITEM.getKey(giftItem).toString();
                giftCount = Math.clamp(rawGiftCount, 1, PlayerMaidWishSavedData.MAX_GIFT_COUNT);
            }
        }

        long owNow = server.overworld().getGameTime();
        long expireAt = owNow + CompanionCommonConfig.getWishExpireTicks();
        UUID masterUuid = selfContract ? maid.getUUID() : relation.masterUuid().orElse(maid.getUUID());

        ActiveWish wish = new ActiveWish(
                UUID.randomUUID(),
                maid.getUUID(),
                maid.getGameProfile().getName(),
                masterUuid,
                selfContract,
                content,
                giftItemId,
                giftCount,
                owNow,
                expireAt,
                -1L,
                "",
                false
        );
        wishData.addActiveWish(wish);

        // Emoji + starlight particles
        broadcastEmoji(maid, EMOJI_CREATE, 80);
        ServerLevel level = maid.serverLevel();
        level.sendParticles(ParticleTypes.END_ROD, maid.getX(), maid.getY() + 1.2D, maid.getZ(),
                10, 0.4D, 0.45D, 0.4D, 0.03D);
        level.playSound(null, maid.getX(), maid.getY(), maid.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 1.3F);

        String durationText = formatDuration(CompanionCommonConfig.getWishExpireTicks());
        if (selfContract) {
            maid.sendSystemMessage(Component.translatable(
                    "message.companion_contract.wish.created_self",
                    content,
                    durationText
            ).withStyle(ChatFormatting.AQUA));
        } else {
            String masterName = relation.masterName().isEmpty() ? resolvePlayerName(server, masterUuid) : relation.masterName();
            maid.sendSystemMessage(Component.translatable(
                    "message.companion_contract.wish.created_maid",
                    masterName,
                    durationText
            ).withStyle(ChatFormatting.LIGHT_PURPLE));

            ServerPlayer onlineMaster = server.getPlayerList().getPlayer(masterUuid);
            if (onlineMaster != null) {
                if (giftItem != null && giftCount > 0) {
                    onlineMaster.sendSystemMessage(Component.translatable(
                            "message.companion_contract.wish.created_master_gift",
                            maid.getGameProfile().getName(),
                            content,
                            giftItem.getDescription(),
                            giftCount
                    ).withStyle(ChatFormatting.GOLD));
                } else {
                    onlineMaster.sendSystemMessage(Component.translatable(
                            "message.companion_contract.wish.created_master_text",
                            maid.getGameProfile().getName(),
                            content
                    ).withStyle(ChatFormatting.GOLD));
                }
                onlineMaster.serverLevel().playSound(null, onlineMaster.getX(), onlineMaster.getY(), onlineMaster.getZ(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.65F, 1.25F);
            }
        }

        sendWishScreen(maid, viewMode, null, Component.translatable("message.companion_contract.wish.feedback.created").getString());
    }

    // ==================== 2. Remind Master (5-minute cooldown) ====================

    public static void remindMaster(ServerPlayer maid, UUID wishId) {
        MinecraftServer server = maid.getServer();
        if (server == null) {
            return;
        }
        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        ActiveWish wish = wishData.findActiveWish(wishId);
        if (wish == null || wish.selfContract() || !wish.maidUuid().equals(maid.getUUID())) {
            sendWishScreen(maid, MODE_MAID, null, "");
            return;
        }

        long owNow = server.overworld().getGameTime();
        if (wish.lastRemindGameTime() >= 0L && (owNow - wish.lastRemindGameTime()) < REMIND_COOLDOWN_TICKS) {
            long remTicks = REMIND_COOLDOWN_TICKS - (owNow - wish.lastRemindGameTime());
            String remText = formatShortCooldown(remTicks);
            Component msg = Component.translatable("message.companion_contract.wish.error.remind_cooldown", remText);
            maid.displayClientMessage(msg.copy().withStyle(ChatFormatting.YELLOW), true);
            sendWishScreen(maid, MODE_MAID, null, msg.getString());
            return;
        }

        ServerPlayer onlineMaster = server.getPlayerList().getPlayer(wish.masterUuid());
        String masterName = onlineMaster != null
                ? onlineMaster.getGameProfile().getName()
                : resolvePlayerName(server, wish.masterUuid());

        wishData.replaceActiveWish(wish.withRemind(owNow, onlineMaster == null));

        // Maid overhead remind emoji
        broadcastEmoji(maid, pickRandom(EMOJIS_REMIND), 80);

        if (onlineMaster != null) {
            long remainingTicks = Math.max(0L, wish.expireGameTime() - owNow);
            int idx = 1 + ThreadLocalRandom.current().nextInt(5);
            Component line = switch (idx) {
                case 2 -> Component.translatable(
                        "message.companion_contract.wish.remind.2",
                        maid.getGameProfile().getName(),
                        wish.content(),
                        formatDuration(remainingTicks)
                );
                default -> Component.translatable(
                        "message.companion_contract.wish.remind." + idx,
                        maid.getGameProfile().getName()
                );
            };
            onlineMaster.sendSystemMessage(line.copy().withStyle(ChatFormatting.GOLD));
            onlineMaster.serverLevel().playSound(null, onlineMaster.getX(), onlineMaster.getY(), onlineMaster.getZ(),
                    SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.85F, 1.3F);

            Component sent = Component.translatable("message.companion_contract.wish.remind_sent", masterName);
            maid.sendSystemMessage(sent.copy().withStyle(ChatFormatting.LIGHT_PURPLE));
            sendWishScreen(maid, MODE_MAID, null, sent.getString());
        } else {
            Component offlineMsg = Component.translatable("message.companion_contract.wish.remind_offline", masterName);
            maid.sendSystemMessage(offlineMsg.copy().withStyle(ChatFormatting.AQUA));
            sendWishScreen(maid, MODE_MAID, null, offlineMsg.getString());
        }
    }

    // ==================== 3. Cancel Wish (no favorability penalty) ====================

    public static void cancelWish(ServerPlayer maid, UUID wishId) {
        MinecraftServer server = maid.getServer();
        if (server == null) {
            return;
        }
        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        ActiveWish wish = wishData.findActiveWish(wishId);
        int viewMode = MaidRelationManager.isSelfContract(maid) ? MODE_SELF_CONTRACT : MODE_MAID;
        if (wish == null || !wish.maidUuid().equals(maid.getUUID())) {
            sendWishScreen(maid, viewMode, null, "");
            return;
        }
        wishData.removeActiveWish(wishId);
        Component cancelled = Component.translatable("message.companion_contract.wish.cancelled", wish.content());
        maid.displayClientMessage(cancelled.copy().withStyle(ChatFormatting.GRAY), true);
        sendWishScreen(maid, viewMode, null, cancelled.getString());
    }

    // ==================== 4. Fulfill Wish (+4 favorability with 20m anti-farm CD) ====================

    public static void fulfillWish(
            ServerPlayer actor,
            UUID wishId,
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
            int fallbackMode = MaidRelationManager.isSelfContract(actor) ? MODE_SELF_CONTRACT : MODE_MASTER;
            sendWishScreen(actor, fallbackMode, returnFilterMaidUuid, "");
            return;
        }

        int viewMode = wish.selfContract() ? MODE_SELF_CONTRACT : MODE_MASTER;
        UUID validFilter = wish.selfContract() ? null : returnFilterMaidUuid;

        // Permission check
        if (wish.selfContract()) {
            if (!wish.maidUuid().equals(actor.getUUID())) {
                return;
            }
        } else {
            if (!MaidRelationManager.isSuperiorMaster(server, actor.getUUID(), wish.maidUuid())) {
                return;
            }
        }

        // Gift check & transfer
        Item giftItem = null;
        if (wish.hasGift()) {
            giftItem = resolveGiftItem(wish.giftItemId());
            if (giftItem == null) {
                sendWishScreen(actor, viewMode, validFilter,
                        Component.translatable("message.companion_contract.wish.error.invalid_gift").getString());
                return;
            }
            int have = countItemInInventory(actor.getInventory(), giftItem);
            if (have < wish.giftCount()) {
                Component lack = Component.translatable(
                        "message.companion_contract.wish.error.not_enough_gift",
                        giftItem.getDescription(),
                        wish.giftCount(),
                        have
                );
                actor.displayClientMessage(lack.copy().withStyle(ChatFormatting.RED), true);
                sendWishScreen(actor, viewMode, validFilter, lack.getString());
                return;
            }
            if (!wish.selfContract()) {
                consumeItemFromInventory(actor.getInventory(), giftItem, wish.giftCount());
                actor.inventoryMenu.broadcastChanges();

                List<ItemStack> deliveryStacks = splitStacks(giftItem, wish.giftCount());
                ServerPlayer onlineMaid = server.getPlayerList().getPlayer(wish.maidUuid());
                if (onlineMaid != null) {
                    deliverStacksToPlayer(onlineMaid, deliveryStacks);
                } else {
                    for (ItemStack s : deliveryStacks) {
                        wishData.queuePendingGift(wish.maidUuid(), s);
                    }
                }
            }
        }

        long owNow = server.overworld().getGameTime();
        String reply = PlayerMaidWishSavedData.sanitizeText(rawReply, PlayerMaidWishSavedData.MAX_REPLY_LENGTH);
        String actorName = actor.getGameProfile().getName();

        // Remove active wish & archive to WishMemory
        wishData.removeActiveWish(wishId);
        wishData.addMemory(wish.maidUuid(), new WishMemory(
                wish.content(),
                wish.giftItemId(),
                wish.giftCount(),
                actorName,
                reply,
                owNow,
                wish.selfContract()
        ));

        // +4 favorability with 20-minute anti-farm cooldown per maid
        long lastFav = wishData.getLastFavRewardGameTime(wish.maidUuid());
        boolean favGranted = (lastFav < 0L || (owNow - lastFav) >= FAV_REWARD_COOLDOWN_TICKS);
        ServerPlayer onlineMaid = server.getPlayerList().getPlayer(wish.maidUuid());
        if (favGranted) {
            wishData.setLastFavRewardGameTime(wish.maidUuid(), owNow);
            applyFavorabilityDelta(server, wish.maidUuid(), onlineMaid, FULFILL_FAV_REWARD);
        }

        // Celebration effects, emojis, buffs, and diary hook
        if (onlineMaid != null) {
            broadcastEmoji(onlineMaid, pickRandom(wish.selfContract() ? EMOJIS_FULFILL_SELF : EMOJIS_FULFILL_PAIR), 100);
            ServerLevel maidLevel = onlineMaid.serverLevel();
            maidLevel.sendParticles(ParticleTypes.HEART, onlineMaid.getX(), onlineMaid.getY() + 1.25D, onlineMaid.getZ(),
                    10, 0.5D, 0.55D, 0.5D, 0.06D);
            maidLevel.sendParticles(ParticleTypes.END_ROD, onlineMaid.getX(), onlineMaid.getY() + 1.1D, onlineMaid.getZ(),
                    14, 0.45D, 0.55D, 0.45D, 0.05D);
            maidLevel.playSound(null, onlineMaid.getX(), onlineMaid.getY(), onlineMaid.getZ(),
                    SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.55F, 1.35F);
            onlineMaid.addEffect(new MobEffectInstance(MobEffects.LUCK, 3600, 0, true, false, true));
            onlineMaid.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 0, true, false, true));
            DiaryManager.onWishFulfilled(onlineMaid, wish.content(), wish.selfContract());
        }

        if (!wish.selfContract()) {
            actor.addEffect(new MobEffectInstance(MobEffects.LUCK, 3600, 0, true, false, true));
            actor.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 0, true, false, true));
            actor.serverLevel().playSound(null, actor.getX(), actor.getY(), actor.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.4F);
        }

        // Send messages
        HolderLookup.Provider registries = server.registryAccess();
        if (wish.selfContract()) {
            int idx = 1 + ThreadLocalRandom.current().nextInt(2);
            String key = favGranted
                    ? "message.companion_contract.wish.fulfilled_self." + idx
                    : "message.companion_contract.wish.fulfilled_self_cd." + idx;
            Component msg = Component.translatable(key, wish.content());
            actor.sendSystemMessage(msg.copy().withStyle(ChatFormatting.AQUA));
            sendWishScreen(actor, MODE_SELF_CONTRACT, null, msg.getString());
        } else {
            Component masterMsg = Component.translatable(
                    favGranted
                            ? "message.companion_contract.wish.fulfilled_master"
                            : "message.companion_contract.wish.fulfilled_master_cd",
                    wish.maidName(),
                    wish.content()
            );
            actor.sendSystemMessage(masterMsg.copy().withStyle(ChatFormatting.GOLD));

            int idx = 1 + ThreadLocalRandom.current().nextInt(3);
            String maidKey = favGranted
                    ? "message.companion_contract.wish.fulfilled_maid." + idx
                    : "message.companion_contract.wish.fulfilled_maid_cd." + idx;
            Component maidMsg = Component.translatable(maidKey, actorName, wish.content())
                    .withStyle(ChatFormatting.LIGHT_PURPLE);

            if (onlineMaid != null) {
                onlineMaid.sendSystemMessage(maidMsg);
                if (!reply.isEmpty()) {
                    onlineMaid.sendSystemMessage(Component.translatable(
                            "message.companion_contract.wish.master_reply_line", reply
                    ).withStyle(ChatFormatting.GOLD));
                }
            } else {
                wishData.queueOfflineNotice(wish.maidUuid(), encodeNotice(maidMsg, registries));
                if (!reply.isEmpty()) {
                    Component replyComp = Component.translatable(
                            "message.companion_contract.wish.master_reply_line", reply
                    ).withStyle(ChatFormatting.GOLD);
                    wishData.queueOfflineNotice(wish.maidUuid(), encodeNotice(replyComp, registries));
                }
            }

            sendWishScreen(actor, MODE_MASTER, validFilter, masterMsg.getString());
        }
    }

    // ==================== 5. Reply Later (no fulfillment) ====================

    public static void replyWish(
            ServerPlayer master,
            UUID wishId,
            String rawReply,
            @Nullable UUID returnFilterMaidUuid
    ) {
        MinecraftServer server = master.getServer();
        if (server == null) {
            return;
        }
        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        ActiveWish wish = wishData.findActiveWish(wishId);
        if (wish == null || wish.selfContract()
                || !MaidRelationManager.isSuperiorMaster(server, master.getUUID(), wish.maidUuid())) {
            sendWishScreen(master, MODE_MASTER, returnFilterMaidUuid, "");
            return;
        }

        String reply = PlayerMaidWishSavedData.sanitizeText(rawReply, PlayerMaidWishSavedData.MAX_REPLY_LENGTH);
        if (reply.isEmpty()) {
            sendWishScreen(master, MODE_MASTER, returnFilterMaidUuid,
                    Component.translatable("message.companion_contract.wish.error.empty_reply").getString());
            return;
        }

        wishData.replaceActiveWish(wish.withReply(reply));
        String masterName = master.getGameProfile().getName();
        Component maidNotice = Component.translatable(
                "message.companion_contract.wish.reply_received",
                masterName,
                wish.content(),
                reply
        ).withStyle(ChatFormatting.GOLD);

        ServerPlayer onlineMaid = server.getPlayerList().getPlayer(wish.maidUuid());
        if (onlineMaid != null) {
            onlineMaid.sendSystemMessage(maidNotice);
            onlineMaid.serverLevel().playSound(null, onlineMaid.getX(), onlineMaid.getY(), onlineMaid.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.5F, 1.2F);
        } else {
            wishData.queueOfflineNotice(wish.maidUuid(), encodeNotice(maidNotice, server.registryAccess()));
        }

        Component masterSent = Component.translatable("message.companion_contract.wish.reply_sent", wish.maidName());
        master.sendSystemMessage(masterSent.copy().withStyle(ChatFormatting.AQUA));
        sendWishScreen(master, MODE_MASTER, returnFilterMaidUuid, masterSent.getString());
    }

    // ==================== 6. Per-Second Expiration Scan ====================

    public static void tickServer(MinecraftServer server) {
        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        List<ActiveWish> snapshot = wishData.getAllActiveWishes();
        if (snapshot.isEmpty()) {
            return;
        }
        long owNow = server.overworld().getGameTime();
        boolean penalty = CompanionCommonConfig.isWishExpireFavorabilityPenalty();
        HolderLookup.Provider registries = server.registryAccess();

        for (ActiveWish wish : snapshot) {
            if (owNow < wish.expireGameTime()) {
                continue;
            }
            wishData.removeActiveWish(wish.wishId());

            ServerPlayer onlineMaid = server.getPlayerList().getPlayer(wish.maidUuid());
            if (penalty) {
                applyFavorabilityDelta(server, wish.maidUuid(), onlineMaid, -EXPIRE_FAV_PENALTY);
            }

            if (onlineMaid != null) {
                broadcastEmoji(onlineMaid, pickRandom(EMOJIS_EXPIRE), 100);
                DiaryManager.onWishExpired(onlineMaid, wish.content(), wish.selfContract());
            }

            if (wish.selfContract()) {
                Component selfMsg = Component.translatable(
                        penalty
                                ? "message.companion_contract.wish.expired_self_penalty"
                                : "message.companion_contract.wish.expired_self",
                        wish.content()
                ).withStyle(ChatFormatting.GRAY);
                if (onlineMaid != null) {
                    onlineMaid.sendSystemMessage(selfMsg);
                } else {
                    wishData.queueOfflineNotice(wish.maidUuid(), encodeNotice(selfMsg, registries));
                }
            } else {
                int maidIdx = 1 + ThreadLocalRandom.current().nextInt(2);
                Component maidMsg = Component.translatable(
                        penalty
                                ? "message.companion_contract.wish.expired_maid_penalty." + maidIdx
                                : "message.companion_contract.wish.expired_maid." + maidIdx,
                        wish.content()
                ).withStyle(ChatFormatting.GRAY);
                if (onlineMaid != null) {
                    onlineMaid.sendSystemMessage(maidMsg);
                } else {
                    wishData.queueOfflineNotice(wish.maidUuid(), encodeNotice(maidMsg, registries));
                }

                ServerPlayer onlineMaster = server.getPlayerList().getPlayer(wish.masterUuid());
                if (onlineMaster != null) {
                    int masterIdx = 1 + ThreadLocalRandom.current().nextInt(2);
                    Component masterMsg = Component.translatable(
                            penalty
                                    ? "message.companion_contract.wish.expired_master_penalty." + masterIdx
                                    : "message.companion_contract.wish.expired_master." + masterIdx,
                            wish.maidName(),
                            wish.content()
                    ).withStyle(ChatFormatting.YELLOW);
                    onlineMaster.sendSystemMessage(masterMsg);
                }
            }
        }
    }

    // ==================== 7. Login Delivery & Pending Summary ====================

    public static void onPlayerLogin(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        PlayerMaidWishSavedData wishData = PlayerMaidWishSavedData.get(server);
        HolderLookup.Provider registries = server.registryAccess();

        // 1. Deliver queued offline wish gifts
        List<ItemStack> queuedGifts = wishData.pollPendingGifts(player.getUUID());
        if (!queuedGifts.isEmpty()) {
            deliverStacksToPlayer(player, queuedGifts);
            Map<Item, Integer> grouped = new LinkedHashMap<>();
            for (ItemStack s : queuedGifts) {
                if (!s.isEmpty()) {
                    grouped.merge(s.getItem(), s.getCount(), Integer::sum);
                }
            }
            for (Map.Entry<Item, Integer> entry : grouped.entrySet()) {
                player.sendSystemMessage(Component.translatable(
                        "message.companion_contract.wish.offline_gift_received",
                        entry.getKey().getDescription(),
                        entry.getValue()
                ).withStyle(ChatFormatting.GOLD));
            }
        }

        // 2. Deliver queued offline notices
        List<String> notices = wishData.pollOfflineNotices(player.getUUID());
        for (String raw : notices) {
            player.sendSystemMessage(decodeNotice(raw, registries));
        }

        // 3. Summarize pending wishes & offline reminds for masters
        Set<UUID> managed = collectManagedNonSelfMaidUuids(server, player.getUUID());
        if (!managed.isEmpty()) {
            List<ActiveWish> pending = wishData.getActiveWishesForMaster(managed, player.getUUID());
            if (!pending.isEmpty()) {
                player.sendSystemMessage(Component.translatable(
                        "message.companion_contract.wish.login_pending_summary",
                        pending.size()
                ).withStyle(ChatFormatting.GOLD));

                for (ActiveWish w : pending) {
                    if (w.pendingOfflineRemind() && w.masterUuid().equals(player.getUUID())) {
                        wishData.replaceActiveWish(w.withPendingOfflineRemind(false));
                        player.sendSystemMessage(Component.translatable(
                                "message.companion_contract.wish.login_offline_remind",
                                w.maidName(),
                                w.content()
                        ).withStyle(ChatFormatting.YELLOW));
                    }
                }
            }
        }
    }

    // ==================== Query Helpers for Maid Roster ====================

    public static int countPendingWishesForMaid(MinecraftServer server, UUID maidUuid) {
        return PlayerMaidWishSavedData.get(server).countActiveWishesForMaid(maidUuid);
    }

    public static boolean hasAnyManagedPlayerMaid(MinecraftServer server, UUID masterUuid) {
        return !collectManagedNonSelfMaidUuids(server, masterUuid).isEmpty();
    }

    public static Set<UUID> collectManagedNonSelfMaidUuids(MinecraftServer server, UUID masterUuid) {
        Set<UUID> result = new LinkedHashSet<>();
        for (MaidRelationManager.ManagedMaidInfo info : MaidRelationManager.collectManagedMaids(server, masterUuid)) {
            if (!info.selfContract() && !info.maidUuid().equals(masterUuid)) {
                result.add(info.maidUuid());
            }
        }
        return result;
    }

    // ==================== Internal Utilities ====================

    private static void applyFavorabilityDelta(
            MinecraftServer server,
            UUID maidUuid,
            @Nullable ServerPlayer onlineMaid,
            int delta
    ) {
        if (delta == 0) {
            return;
        }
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

    private static void broadcastEmoji(ServerPlayer maid, String emojiName, int durationTicks) {
        ResourceLocation tex = ResourceLocation.fromNamespaceAndPath(
                "touhou_little_maid",
                "textures/chat_bubble/maid_emoji/" + emojiName + ".png"
        );
        SyncMaidEmojiPayload payload = new SyncMaidEmojiPayload(maid.getUUID(), tex, durationTicks);
        ServerLevel level = maid.serverLevel();
        for (ServerPlayer viewer : level.players()) {
            if (viewer == maid || viewer.distanceToSqr(maid) <= EMOJI_BROADCAST_RANGE_SQR) {
                PacketDistributor.sendToPlayer(viewer, payload);
            }
        }
    }

    @Nullable
    public static Item resolveGiftItem(@Nullable String itemId) {
        if (itemId == null || itemId.isBlank()) {
            return null;
        }
        ResourceLocation loc = ResourceLocation.tryParse(itemId);
        if (loc == null || !BuiltInRegistries.ITEM.containsKey(loc)) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.get(loc);
        return item == Items.AIR ? null : item;
    }

    public static int countItemInInventory(Inventory inventory, Item item) {
        int total = 0;
        for (ItemStack stack : inventory.items) {
            if (!stack.isEmpty() && stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static void consumeItemFromInventory(Inventory inventory, Item item, int count) {
        int remaining = count;
        for (int i = 0; i < inventory.items.size() && remaining > 0; i++) {
            ItemStack stack = inventory.items.get(i);
            if (!stack.isEmpty() && stack.is(item)) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                if (stack.isEmpty()) {
                    inventory.items.set(i, ItemStack.EMPTY);
                }
                remaining -= take;
            }
        }
    }

    private static List<ItemStack> splitStacks(Item item, int totalCount) {
        List<ItemStack> stacks = new ArrayList<>();
        int maxStack = Math.max(1, item.getDefaultMaxStackSize());
        int rem = totalCount;
        while (rem > 0) {
            int n = Math.min(rem, maxStack);
            stacks.add(new ItemStack(item, n));
            rem -= n;
        }
        return stacks;
    }

    private static void deliverStacksToPlayer(ServerPlayer player, List<ItemStack> stacks) {
        for (ItemStack stack : stacks) {
            if (stack.isEmpty()) {
                continue;
            }
            ItemStack copy = stack.copy();
            if (!player.getInventory().add(copy) && !copy.isEmpty()) {
                player.drop(copy, false);
            }
        }
        player.inventoryMenu.broadcastChanges();
    }

    private static String resolvePlayerName(MinecraftServer server, UUID playerUuid) {
        ServerPlayer online = server.getPlayerList().getPlayer(playerUuid);
        if (online != null) {
            return online.getGameProfile().getName();
        }
        PlayerMaidSavedData.MaidEntry saved = PlayerMaidSavedData.get(server).getMaid(playerUuid);
        if (saved != null && !saved.maidName().isEmpty()) {
            return saved.maidName();
        }
        if (server.getProfileCache() != null) {
            var opt = server.getProfileCache().get(playerUuid);
            if (opt.isPresent() && opt.get().getName() != null && !opt.get().getName().isBlank()) {
                return opt.get().getName();
            }
        }
        return playerUuid.toString().substring(0, 8);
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

    private static String pickRandom(String[] arr) {
        return arr[ThreadLocalRandom.current().nextInt(arr.length)];
    }

    private static String encodeNotice(Component comp, HolderLookup.Provider registries) {
        try {
            return COMP_PREFIX + Component.Serializer.toJson(comp, registries);
        } catch (Exception e) {
            return comp.getString();
        }
    }

    private static Component decodeNotice(String raw, HolderLookup.Provider registries) {
        if (raw != null && raw.startsWith(COMP_PREFIX)) {
            try {
                Component parsed = Component.Serializer.fromJson(raw.substring(COMP_PREFIX.length()), registries);
                if (parsed != null) {
                    return parsed;
                }
            } catch (Exception ignored) {
            }
        }
        return Component.literal(raw == null ? "" : raw);
    }
}
