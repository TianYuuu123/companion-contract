package com.playermaid.data;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * World-level persistent storage for the Star Wish Ema system ({@code companion_contract_wishes}).
 * All wish timestamps use overworld {@code getGameTime()} so timers pause when the server/world is closed.
 */
public class PlayerMaidWishSavedData extends SavedData {

    private static final String DATA_NAME = "companion_contract_wishes";

    public static final int MAX_ACTIVE_WISHES_PER_MAID = 3;
    public static final int MAX_MEMORIES_PER_MAID = 20;
    public static final int MAX_CONTENT_LENGTH = 60;
    public static final int MAX_REPLY_LENGTH = 40;
    public static final int MAX_GIFT_COUNT = 64;

    private static final String TAG_ACTIVE = "ActiveWishes";
    private static final String TAG_MEMORIES = "Memories";
    private static final String TAG_PENDING_GIFTS = "PendingWishGifts";
    private static final String TAG_PENDING_NOTICES = "PendingOfflineNotices";
    private static final String TAG_LAST_FAV_REWARD = "LastFavReward";

    private final List<ActiveWish> activeWishes = new ArrayList<>();
    private final Map<UUID, List<WishMemory>> memoriesByMaid = new HashMap<>();
    private final Map<UUID, List<ItemStack>> pendingWishGifts = new HashMap<>();
    private final Map<UUID, List<String>> pendingOfflineNotices = new HashMap<>();
    private final Map<UUID, Long> lastFavRewardGameTime = new HashMap<>();

    public record ActiveWish(
            UUID wishId,
            UUID maidUuid,
            String maidName,
            UUID masterUuid,
            boolean selfContract,
            String content,
            String giftItemId,
            int giftCount,
            long createdGameTime,
            long expireGameTime,
            long lastRemindGameTime,
            String lastMasterReply,
            boolean pendingOfflineRemind
    ) {
        public ActiveWish {
            maidName = maidName == null ? "" : maidName;
            content = sanitizeText(content, MAX_CONTENT_LENGTH);
            giftItemId = giftItemId == null ? "" : giftItemId.trim();
            giftCount = giftItemId.isEmpty() ? 0 : Math.clamp(giftCount, 1, MAX_GIFT_COUNT);
            lastMasterReply = sanitizeText(lastMasterReply, MAX_REPLY_LENGTH);
        }

        public boolean hasGift() {
            return !this.giftItemId.isEmpty() && this.giftCount > 0;
        }

        public ActiveWish withRemind(long remindTick, boolean pendingOffline) {
            return new ActiveWish(
                    wishId, maidUuid, maidName, masterUuid, selfContract,
                    content, giftItemId, giftCount, createdGameTime, expireGameTime,
                    remindTick, lastMasterReply, pendingOffline
            );
        }

        public ActiveWish withReply(String reply) {
            return new ActiveWish(
                    wishId, maidUuid, maidName, masterUuid, selfContract,
                    content, giftItemId, giftCount, createdGameTime, expireGameTime,
                    lastRemindGameTime, sanitizeText(reply, MAX_REPLY_LENGTH), pendingOfflineRemind
            );
        }

        public ActiveWish withPendingOfflineRemind(boolean pending) {
            return new ActiveWish(
                    wishId, maidUuid, maidName, masterUuid, selfContract,
                    content, giftItemId, giftCount, createdGameTime, expireGameTime,
                    lastRemindGameTime, lastMasterReply, pending
            );
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("WishId", wishId);
            tag.putUUID("MaidUuid", maidUuid);
            tag.putString("MaidName", maidName);
            tag.putUUID("MasterUuid", masterUuid);
            tag.putBoolean("SelfContract", selfContract);
            tag.putString("Content", content);
            tag.putString("GiftItemId", giftItemId);
            tag.putInt("GiftCount", giftCount);
            tag.putLong("CreatedGameTime", createdGameTime);
            tag.putLong("ExpireGameTime", expireGameTime);
            tag.putLong("LastRemindGameTime", lastRemindGameTime);
            tag.putString("LastMasterReply", lastMasterReply);
            tag.putBoolean("PendingOfflineRemind", pendingOfflineRemind);
            return tag;
        }

        @Nullable
        public static ActiveWish fromTag(CompoundTag tag) {
            if (!tag.hasUUID("WishId") || !tag.hasUUID("MaidUuid") || !tag.hasUUID("MasterUuid")) {
                return null;
            }
            return new ActiveWish(
                    tag.getUUID("WishId"),
                    tag.getUUID("MaidUuid"),
                    tag.getString("MaidName"),
                    tag.getUUID("MasterUuid"),
                    tag.getBoolean("SelfContract"),
                    tag.getString("Content"),
                    tag.getString("GiftItemId"),
                    tag.getInt("GiftCount"),
                    tag.getLong("CreatedGameTime"),
                    tag.getLong("ExpireGameTime"),
                    tag.contains("LastRemindGameTime", Tag.TAG_LONG) ? tag.getLong("LastRemindGameTime") : -1L,
                    tag.getString("LastMasterReply"),
                    tag.getBoolean("PendingOfflineRemind")
            );
        }
    }

    public record WishMemory(
            String content,
            String giftItemId,
            int giftCount,
            String masterName,
            String masterReply,
            long fulfilledGameTime,
            boolean selfContract
    ) {
        public WishMemory {
            content = sanitizeText(content, MAX_CONTENT_LENGTH);
            giftItemId = giftItemId == null ? "" : giftItemId.trim();
            giftCount = giftItemId.isEmpty() ? 0 : Math.clamp(giftCount, 1, MAX_GIFT_COUNT);
            masterName = masterName == null ? "" : masterName;
            masterReply = sanitizeText(masterReply, MAX_REPLY_LENGTH);
        }

        public boolean hasGift() {
            return !this.giftItemId.isEmpty() && this.giftCount > 0;
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putString("Content", content);
            tag.putString("GiftItemId", giftItemId);
            tag.putInt("GiftCount", giftCount);
            tag.putString("MasterName", masterName);
            tag.putString("MasterReply", masterReply);
            tag.putLong("FulfilledGameTime", fulfilledGameTime);
            tag.putBoolean("SelfContract", selfContract);
            return tag;
        }

        public static WishMemory fromTag(CompoundTag tag) {
            return new WishMemory(
                    tag.getString("Content"),
                    tag.getString("GiftItemId"),
                    tag.getInt("GiftCount"),
                    tag.getString("MasterName"),
                    tag.getString("MasterReply"),
                    tag.getLong("FulfilledGameTime"),
                    tag.getBoolean("SelfContract")
            );
        }
    }

    public static String sanitizeText(@Nullable String raw, int maxLen) {
        if (raw == null) {
            return "";
        }
        String cleaned = raw.replace("\r", " ").replace("\n", " ").trim();
        if (cleaned.length() > maxLen) {
            return cleaned.substring(0, maxLen).trim();
        }
        return cleaned;
    }

    public static SavedData.Factory<PlayerMaidWishSavedData> factory() {
        return new SavedData.Factory<>(PlayerMaidWishSavedData::new, PlayerMaidWishSavedData::load);
    }

    public static PlayerMaidWishSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(factory(), DATA_NAME);
    }

    public static PlayerMaidWishSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        PlayerMaidWishSavedData data = new PlayerMaidWishSavedData();

        ListTag activeTag = tag.getList(TAG_ACTIVE, Tag.TAG_COMPOUND);
        for (int i = 0; i < activeTag.size(); i++) {
            ActiveWish wish = ActiveWish.fromTag(activeTag.getCompound(i));
            if (wish != null) {
                data.activeWishes.add(wish);
            }
        }

        ListTag memOwnerList = tag.getList(TAG_MEMORIES, Tag.TAG_COMPOUND);
        for (int i = 0; i < memOwnerList.size(); i++) {
            CompoundTag ownerTag = memOwnerList.getCompound(i);
            if (!ownerTag.hasUUID("MaidUuid")) {
                continue;
            }
            UUID maidUuid = ownerTag.getUUID("MaidUuid");
            ListTag memsTag = ownerTag.getList("Entries", Tag.TAG_COMPOUND);
            List<WishMemory> mems = new ArrayList<>();
            for (int j = 0; j < memsTag.size() && j < MAX_MEMORIES_PER_MAID; j++) {
                mems.add(WishMemory.fromTag(memsTag.getCompound(j)));
            }
            if (!mems.isEmpty()) {
                data.memoriesByMaid.put(maidUuid, mems);
            }
        }

        ListTag giftsList = tag.getList(TAG_PENDING_GIFTS, Tag.TAG_COMPOUND);
        for (int i = 0; i < giftsList.size(); i++) {
            CompoundTag ownerTag = giftsList.getCompound(i);
            if (!ownerTag.hasUUID("MaidUuid")) {
                continue;
            }
            UUID maidUuid = ownerTag.getUUID("MaidUuid");
            ListTag itemsTag = ownerTag.getList("Items", Tag.TAG_COMPOUND);
            List<ItemStack> stacks = new ArrayList<>();
            for (int j = 0; j < itemsTag.size(); j++) {
                ItemStack.parse(registries, itemsTag.getCompound(j)).ifPresent(s -> {
                    if (!s.isEmpty()) {
                        stacks.add(s);
                    }
                });
            }
            if (!stacks.isEmpty()) {
                data.pendingWishGifts.put(maidUuid, stacks);
            }
        }

        ListTag noticesList = tag.getList(TAG_PENDING_NOTICES, Tag.TAG_COMPOUND);
        for (int i = 0; i < noticesList.size(); i++) {
            CompoundTag ownerTag = noticesList.getCompound(i);
            if (!ownerTag.hasUUID("PlayerUuid")) {
                continue;
            }
            UUID playerUuid = ownerTag.getUUID("PlayerUuid");
            ListTag msgsTag = ownerTag.getList("Messages", Tag.TAG_STRING);
            List<String> msgs = new ArrayList<>();
            for (int j = 0; j < msgsTag.size(); j++) {
                String m = msgsTag.getString(j);
                if (!m.isEmpty()) {
                    msgs.add(m);
                }
            }
            if (!msgs.isEmpty()) {
                data.pendingOfflineNotices.put(playerUuid, msgs);
            }
        }

        ListTag favList = tag.getList(TAG_LAST_FAV_REWARD, Tag.TAG_COMPOUND);
        for (int i = 0; i < favList.size(); i++) {
            CompoundTag entryTag = favList.getCompound(i);
            if (entryTag.hasUUID("MaidUuid")) {
                data.lastFavRewardGameTime.put(entryTag.getUUID("MaidUuid"), entryTag.getLong("Tick"));
            }
        }

        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag activeTag = new ListTag();
        for (ActiveWish wish : this.activeWishes) {
            activeTag.add(wish.toTag());
        }
        tag.put(TAG_ACTIVE, activeTag);

        ListTag memOwnerList = new ListTag();
        for (Map.Entry<UUID, List<WishMemory>> entry : this.memoriesByMaid.entrySet()) {
            if (entry.getValue().isEmpty()) {
                continue;
            }
            CompoundTag ownerTag = new CompoundTag();
            ownerTag.putUUID("MaidUuid", entry.getKey());
            ListTag memsTag = new ListTag();
            for (WishMemory mem : entry.getValue()) {
                memsTag.add(mem.toTag());
            }
            ownerTag.put("Entries", memsTag);
            memOwnerList.add(ownerTag);
        }
        tag.put(TAG_MEMORIES, memOwnerList);

        ListTag giftsList = new ListTag();
        for (Map.Entry<UUID, List<ItemStack>> entry : this.pendingWishGifts.entrySet()) {
            if (entry.getValue().isEmpty()) {
                continue;
            }
            CompoundTag ownerTag = new CompoundTag();
            ownerTag.putUUID("MaidUuid", entry.getKey());
            ListTag itemsTag = new ListTag();
            for (ItemStack stack : entry.getValue()) {
                if (!stack.isEmpty()) {
                    itemsTag.add(stack.save(registries));
                }
            }
            ownerTag.put("Items", itemsTag);
            giftsList.add(ownerTag);
        }
        tag.put(TAG_PENDING_GIFTS, giftsList);

        ListTag noticesList = new ListTag();
        for (Map.Entry<UUID, List<String>> entry : this.pendingOfflineNotices.entrySet()) {
            if (entry.getValue().isEmpty()) {
                continue;
            }
            CompoundTag ownerTag = new CompoundTag();
            ownerTag.putUUID("PlayerUuid", entry.getKey());
            ListTag msgsTag = new ListTag();
            for (String msg : entry.getValue()) {
                msgsTag.add(StringTag.valueOf(msg));
            }
            ownerTag.put("Messages", msgsTag);
            noticesList.add(ownerTag);
        }
        tag.put(TAG_PENDING_NOTICES, noticesList);

        ListTag favList = new ListTag();
        for (Map.Entry<UUID, Long> entry : this.lastFavRewardGameTime.entrySet()) {
            CompoundTag entryTag = new CompoundTag();
            entryTag.putUUID("MaidUuid", entry.getKey());
            entryTag.putLong("Tick", entry.getValue());
            favList.add(entryTag);
        }
        tag.put(TAG_LAST_FAV_REWARD, favList);

        return tag;
    }

    // ==================== Query & Mutation Methods ====================

    public List<ActiveWish> getAllActiveWishes() {
        return new ArrayList<>(this.activeWishes);
    }

    public List<ActiveWish> getActiveWishesForMaid(UUID maidUuid) {
        List<ActiveWish> result = new ArrayList<>();
        for (ActiveWish wish : this.activeWishes) {
            if (wish.maidUuid().equals(maidUuid)) {
                result.add(wish);
            }
        }
        return result;
    }

    public int countActiveWishesForMaid(UUID maidUuid) {
        int count = 0;
        for (ActiveWish wish : this.activeWishes) {
            if (wish.maidUuid().equals(maidUuid)) {
                count++;
            }
        }
        return count;
    }

    public List<ActiveWish> getActiveWishesForMaster(Set<UUID> managedNonSelfMaidUuids, UUID masterUuid) {
        List<ActiveWish> result = new ArrayList<>();
        for (ActiveWish wish : this.activeWishes) {
            if (wish.selfContract()) {
                continue;
            }
            if (wish.masterUuid().equals(masterUuid) || managedNonSelfMaidUuids.contains(wish.maidUuid())) {
                result.add(wish);
            }
        }
        return result;
    }

    @Nullable
    public ActiveWish findActiveWish(UUID wishId) {
        for (ActiveWish wish : this.activeWishes) {
            if (wish.wishId().equals(wishId)) {
                return wish;
            }
        }
        return null;
    }

    public void addActiveWish(ActiveWish wish) {
        this.activeWishes.add(wish);
        this.setDirty();
    }

    public boolean replaceActiveWish(ActiveWish updated) {
        for (int i = 0; i < this.activeWishes.size(); i++) {
            if (this.activeWishes.get(i).wishId().equals(updated.wishId())) {
                this.activeWishes.set(i, updated);
                this.setDirty();
                return true;
            }
        }
        return false;
    }

    @Nullable
    public ActiveWish removeActiveWish(UUID wishId) {
        Iterator<ActiveWish> it = this.activeWishes.iterator();
        while (it.hasNext()) {
            ActiveWish w = it.next();
            if (w.wishId().equals(wishId)) {
                it.remove();
                this.setDirty();
                return w;
            }
        }
        return null;
    }

    public List<WishMemory> getMemories(UUID maidUuid) {
        List<WishMemory> list = this.memoriesByMaid.get(maidUuid);
        return list == null ? List.of() : new ArrayList<>(list);
    }

    public void addMemory(UUID maidUuid, WishMemory memory) {
        List<WishMemory> list = this.memoriesByMaid.computeIfAbsent(maidUuid, k -> new ArrayList<>());
        list.add(0, memory);
        while (list.size() > MAX_MEMORIES_PER_MAID) {
            list.remove(list.size() - 1);
        }
        this.setDirty();
    }

    public void queuePendingGift(UUID maidUuid, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        this.pendingWishGifts.computeIfAbsent(maidUuid, k -> new ArrayList<>()).add(stack.copy());
        this.setDirty();
    }

    public List<ItemStack> pollPendingGifts(UUID maidUuid) {
        List<ItemStack> gifts = this.pendingWishGifts.remove(maidUuid);
        if (gifts != null && !gifts.isEmpty()) {
            this.setDirty();
            return gifts;
        }
        return List.of();
    }

    public void queueOfflineNotice(UUID playerUuid, String encodedMessage) {
        if (encodedMessage == null || encodedMessage.isEmpty()) {
            return;
        }
        List<String> list = this.pendingOfflineNotices.computeIfAbsent(playerUuid, k -> new ArrayList<>());
        if (list.size() >= 30) {
            list.remove(0);
        }
        list.add(encodedMessage);
        this.setDirty();
    }

    public List<String> pollOfflineNotices(UUID playerUuid) {
        List<String> list = this.pendingOfflineNotices.remove(playerUuid);
        if (list != null && !list.isEmpty()) {
            this.setDirty();
            return list;
        }
        return List.of();
    }

    public long getLastFavRewardGameTime(UUID maidUuid) {
        return this.lastFavRewardGameTime.getOrDefault(maidUuid, -1L);
    }

    public void setLastFavRewardGameTime(UUID maidUuid, long gameTime) {
        this.lastFavRewardGameTime.put(maidUuid, gameTime);
        this.setDirty();
    }
}
