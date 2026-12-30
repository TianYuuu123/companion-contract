package com.playermaid.data;

import com.playermaid.relation.MaidRelationManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * World-level SavedData for the Star Wish Ema ({@code companion_contract_wishes}) system (1.20.1 Forge).
 * All wish timers strictly use overworld running gameTime ({@code server.overworld().getGameTime()})
 * so wishes never tick down while the world/server is closed.
 */
public class PlayerMaidWishSavedData extends SavedData {

    private static final String DATA_NAME = "companion_contract_wishes";

    public static final int MAX_ACTIVE_WISHES_PER_MAID = 3;
    public static final int MAX_MEMORIES_PER_MAID = 20;
    public static final int MAX_CONTENT_LENGTH = 60;
    public static final int MAX_REPLY_LENGTH = 40;
    public static final int MAX_GIFT_COUNT = 64;
    private static final int MAX_OFFLINE_NOTICES_PER_PLAYER = 32;

    private long nextWishId = 1L;
    private final List<ActiveWish> activeWishes = new ArrayList<>();
    private final Map<UUID, List<WishMemory>> memoriesByMaid = new HashMap<>();
    private final Map<UUID, List<ItemStack>> pendingWishGifts = new HashMap<>();
    private final Map<UUID, List<String>> pendingOfflineNotices = new HashMap<>();
    private final Map<UUID, Long> lastFavRewardGameTime = new HashMap<>();

    public record ActiveWish(
            long wishId,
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
            giftCount = giftItemId.isEmpty() ? 0 : Mth.clamp(giftCount, 1, MAX_GIFT_COUNT);
            lastMasterReply = sanitizeText(lastMasterReply, MAX_REPLY_LENGTH);
        }

        public boolean hasGift() {
            return !this.giftItemId.isEmpty() && this.giftCount > 0;
        }

        public ActiveWish withRemind(long remindGameTime, boolean offlinePending) {
            return new ActiveWish(
                    wishId, maidUuid, maidName, masterUuid, selfContract, content,
                    giftItemId, giftCount, createdGameTime, expireGameTime,
                    remindGameTime, lastMasterReply, offlinePending
            );
        }

        public ActiveWish withMasterReply(String reply) {
            return new ActiveWish(
                    wishId, maidUuid, maidName, masterUuid, selfContract, content,
                    giftItemId, giftCount, createdGameTime, expireGameTime,
                    lastRemindGameTime, sanitizeText(reply, MAX_REPLY_LENGTH), pendingOfflineRemind
            );
        }

        public ActiveWish withPendingOfflineRemind(boolean offlinePending) {
            return new ActiveWish(
                    wishId, maidUuid, maidName, masterUuid, selfContract, content,
                    giftItemId, giftCount, createdGameTime, expireGameTime,
                    lastRemindGameTime, lastMasterReply, offlinePending
            );
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("WishId", wishId);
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
            if (!tag.hasUUID("MaidUuid") || !tag.hasUUID("MasterUuid")) {
                return null;
            }
            long lastRemind = tag.contains("LastRemindGameTime") ? tag.getLong("LastRemindGameTime") : -1L;
            return new ActiveWish(
                    tag.getLong("WishId"),
                    tag.getUUID("MaidUuid"),
                    tag.getString("MaidName"),
                    tag.getUUID("MasterUuid"),
                    tag.getBoolean("SelfContract"),
                    tag.getString("Content"),
                    tag.getString("GiftItemId"),
                    tag.getInt("GiftCount"),
                    tag.getLong("CreatedGameTime"),
                    tag.getLong("ExpireGameTime"),
                    lastRemind,
                    tag.getString("LastMasterReply"),
                    tag.getBoolean("PendingOfflineRemind")
            );
        }

        public void writeToBuf(FriendlyByteBuf buf) {
            buf.writeVarLong(wishId);
            buf.writeUUID(maidUuid);
            buf.writeUtf(maidName, 64);
            buf.writeUUID(masterUuid);
            buf.writeBoolean(selfContract);
            buf.writeUtf(content, 256);
            buf.writeUtf(giftItemId, 128);
            buf.writeVarInt(giftCount);
            buf.writeLong(createdGameTime);
            buf.writeLong(expireGameTime);
            buf.writeLong(lastRemindGameTime);
            buf.writeUtf(lastMasterReply, 256);
            buf.writeBoolean(pendingOfflineRemind);
        }

        public static ActiveWish readFromBuf(FriendlyByteBuf buf) {
            return new ActiveWish(
                    buf.readVarLong(),
                    buf.readUUID(),
                    buf.readUtf(64),
                    buf.readUUID(),
                    buf.readBoolean(),
                    buf.readUtf(256),
                    buf.readUtf(128),
                    buf.readVarInt(),
                    buf.readLong(),
                    buf.readLong(),
                    buf.readLong(),
                    buf.readUtf(256),
                    buf.readBoolean()
            );
        }
    }

    public record WishMemory(
            long wishId,
            UUID maidUuid,
            String maidName,
            String masterName,
            boolean selfContract,
            String content,
            String giftItemId,
            int giftCount,
            String masterReply,
            long fulfilledGameTime,
            long fulfilledGameDay
    ) {
        public WishMemory {
            maidName = maidName == null ? "" : maidName;
            masterName = masterName == null ? "" : masterName;
            content = sanitizeText(content, MAX_CONTENT_LENGTH);
            giftItemId = giftItemId == null ? "" : giftItemId.trim();
            giftCount = giftItemId.isEmpty() ? 0 : Mth.clamp(giftCount, 1, MAX_GIFT_COUNT);
            masterReply = sanitizeText(masterReply, MAX_REPLY_LENGTH);
        }

        public boolean hasGift() {
            return !this.giftItemId.isEmpty() && this.giftCount > 0;
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("WishId", wishId);
            tag.putUUID("MaidUuid", maidUuid);
            tag.putString("MaidName", maidName);
            tag.putString("MasterName", masterName);
            tag.putBoolean("SelfContract", selfContract);
            tag.putString("Content", content);
            tag.putString("GiftItemId", giftItemId);
            tag.putInt("GiftCount", giftCount);
            tag.putString("MasterReply", masterReply);
            tag.putLong("FulfilledGameTime", fulfilledGameTime);
            tag.putLong("FulfilledGameDay", fulfilledGameDay);
            return tag;
        }

        @Nullable
        public static WishMemory fromTag(CompoundTag tag) {
            if (!tag.hasUUID("MaidUuid")) {
                return null;
            }
            return new WishMemory(
                    tag.getLong("WishId"),
                    tag.getUUID("MaidUuid"),
                    tag.getString("MaidName"),
                    tag.getString("MasterName"),
                    tag.getBoolean("SelfContract"),
                    tag.getString("Content"),
                    tag.getString("GiftItemId"),
                    tag.getInt("GiftCount"),
                    tag.getString("MasterReply"),
                    tag.getLong("FulfilledGameTime"),
                    tag.getLong("FulfilledGameDay")
            );
        }

        public void writeToBuf(FriendlyByteBuf buf) {
            buf.writeVarLong(wishId);
            buf.writeUUID(maidUuid);
            buf.writeUtf(maidName, 64);
            buf.writeUtf(masterName, 64);
            buf.writeBoolean(selfContract);
            buf.writeUtf(content, 256);
            buf.writeUtf(giftItemId, 128);
            buf.writeVarInt(giftCount);
            buf.writeUtf(masterReply, 256);
            buf.writeLong(fulfilledGameTime);
            buf.writeLong(fulfilledGameDay);
        }

        public static WishMemory readFromBuf(FriendlyByteBuf buf) {
            return new WishMemory(
                    buf.readVarLong(),
                    buf.readUUID(),
                    buf.readUtf(64),
                    buf.readUtf(64),
                    buf.readBoolean(),
                    buf.readUtf(256),
                    buf.readUtf(128),
                    buf.readVarInt(),
                    buf.readUtf(256),
                    buf.readLong(),
                    buf.readLong()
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

    public static PlayerMaidWishSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                PlayerMaidWishSavedData::load,
                PlayerMaidWishSavedData::new,
                DATA_NAME
        );
    }

    public static PlayerMaidWishSavedData load(CompoundTag tag) {
        PlayerMaidWishSavedData data = new PlayerMaidWishSavedData();
        data.nextWishId = Math.max(1L, tag.getLong("NextWishId"));

        ListTag activeList = tag.getList("ActiveWishes", Tag.TAG_COMPOUND);
        for (int i = 0; i < activeList.size(); i++) {
            ActiveWish wish = ActiveWish.fromTag(activeList.getCompound(i));
            if (wish != null) {
                data.activeWishes.add(wish);
                if (wish.wishId() >= data.nextWishId) {
                    data.nextWishId = wish.wishId() + 1L;
                }
            }
        }

        ListTag memGroups = tag.getList("Memories", Tag.TAG_COMPOUND);
        for (int i = 0; i < memGroups.size(); i++) {
            CompoundTag groupTag = memGroups.getCompound(i);
            if (!groupTag.hasUUID("MaidUuid")) {
                continue;
            }
            UUID maidUuid = groupTag.getUUID("MaidUuid");
            ListTag items = groupTag.getList("Entries", Tag.TAG_COMPOUND);
            List<WishMemory> list = new ArrayList<>();
            for (int j = 0; j < items.size(); j++) {
                WishMemory mem = WishMemory.fromTag(items.getCompound(j));
                if (mem != null) {
                    list.add(mem);
                    if (mem.wishId() >= data.nextWishId) {
                        data.nextWishId = mem.wishId() + 1L;
                    }
                }
            }
            if (!list.isEmpty()) {
                data.memoriesByMaid.put(maidUuid, list);
            }
        }

        ListTag giftsList = tag.getList("PendingGifts", Tag.TAG_COMPOUND);
        for (int i = 0; i < giftsList.size(); i++) {
            CompoundTag gTag = giftsList.getCompound(i);
            if (!gTag.hasUUID("PlayerUuid")) {
                continue;
            }
            UUID playerUuid = gTag.getUUID("PlayerUuid");
            ListTag stacksTag = gTag.getList("Stacks", Tag.TAG_COMPOUND);
            List<ItemStack> stacks = new ArrayList<>();
            for (int j = 0; j < stacksTag.size(); j++) {
                ItemStack stack = ItemStack.of(stacksTag.getCompound(j));
                if (!stack.isEmpty()) {
                    stacks.add(stack);
                }
            }
            if (!stacks.isEmpty()) {
                data.pendingWishGifts.put(playerUuid, stacks);
            }
        }

        ListTag noticesList = tag.getList("PendingNotices", Tag.TAG_COMPOUND);
        for (int i = 0; i < noticesList.size(); i++) {
            CompoundTag nTag = noticesList.getCompound(i);
            if (!nTag.hasUUID("PlayerUuid")) {
                continue;
            }
            UUID playerUuid = nTag.getUUID("PlayerUuid");
            ListTag linesTag = nTag.getList("Messages", Tag.TAG_STRING);
            List<String> lines = new ArrayList<>();
            for (int j = 0; j < linesTag.size(); j++) {
                String s = linesTag.getString(j);
                if (!s.isEmpty()) {
                    lines.add(s);
                }
            }
            if (!lines.isEmpty()) {
                data.pendingOfflineNotices.put(playerUuid, lines);
            }
        }

        ListTag cdList = tag.getList("FavRewardCooldowns", Tag.TAG_COMPOUND);
        for (int i = 0; i < cdList.size(); i++) {
            CompoundTag cdTag = cdList.getCompound(i);
            if (cdTag.hasUUID("MaidUuid")) {
                data.lastFavRewardGameTime.put(cdTag.getUUID("MaidUuid"), cdTag.getLong("GameTime"));
            }
        }

        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putLong("NextWishId", this.nextWishId);

        ListTag activeList = new ListTag();
        for (ActiveWish wish : this.activeWishes) {
            activeList.add(wish.toTag());
        }
        tag.put("ActiveWishes", activeList);

        ListTag memGroups = new ListTag();
        for (Map.Entry<UUID, List<WishMemory>> e : this.memoriesByMaid.entrySet()) {
            if (e.getValue().isEmpty()) {
                continue;
            }
            CompoundTag groupTag = new CompoundTag();
            groupTag.putUUID("MaidUuid", e.getKey());
            ListTag entries = new ListTag();
            for (WishMemory mem : e.getValue()) {
                entries.add(mem.toTag());
            }
            groupTag.put("Entries", entries);
            memGroups.add(groupTag);
        }
        tag.put("Memories", memGroups);

        ListTag giftsList = new ListTag();
        for (Map.Entry<UUID, List<ItemStack>> e : this.pendingWishGifts.entrySet()) {
            if (e.getValue().isEmpty()) {
                continue;
            }
            CompoundTag gTag = new CompoundTag();
            gTag.putUUID("PlayerUuid", e.getKey());
            ListTag stacksTag = new ListTag();
            for (ItemStack stack : e.getValue()) {
                if (!stack.isEmpty()) {
                    stacksTag.add(stack.save(new CompoundTag()));
                }
            }
            gTag.put("Stacks", stacksTag);
            giftsList.add(gTag);
        }
        tag.put("PendingGifts", giftsList);

        ListTag noticesList = new ListTag();
        for (Map.Entry<UUID, List<String>> e : this.pendingOfflineNotices.entrySet()) {
            if (e.getValue().isEmpty()) {
                continue;
            }
            CompoundTag nTag = new CompoundTag();
            nTag.putUUID("PlayerUuid", e.getKey());
            ListTag linesTag = new ListTag();
            for (String msg : e.getValue()) {
                linesTag.add(StringTag.valueOf(msg));
            }
            nTag.put("Messages", linesTag);
            noticesList.add(nTag);
        }
        tag.put("PendingNotices", noticesList);

        ListTag cdList = new ListTag();
        for (Map.Entry<UUID, Long> e : this.lastFavRewardGameTime.entrySet()) {
            CompoundTag cdTag = new CompoundTag();
            cdTag.putUUID("MaidUuid", e.getKey());
            cdTag.putLong("GameTime", e.getValue());
            cdList.add(cdTag);
        }
        tag.put("FavRewardCooldowns", cdList);

        return tag;
    }

    // ==================== Query & Mutation APIs ====================

    public long allocateWishId() {
        long id = this.nextWishId++;
        this.setDirty();
        return id;
    }

    public List<ActiveWish> getAllActiveWishesSnapshot() {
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

    public List<ActiveWish> getActiveWishesForMaster(MinecraftServer server, UUID masterUuid) {
        List<ActiveWish> result = new ArrayList<>();
        for (ActiveWish wish : this.activeWishes) {
            if (wish.selfContract()) {
                continue;
            }
            if (wish.masterUuid().equals(masterUuid)
                    || MaidRelationManager.isSuperiorMaster(server, masterUuid, wish.maidUuid())) {
                result.add(wish);
            }
        }
        return result;
    }

    @Nullable
    public ActiveWish findActiveWish(long wishId) {
        for (ActiveWish wish : this.activeWishes) {
            if (wish.wishId() == wishId) {
                return wish;
            }
        }
        return null;
    }

    public void addActiveWish(ActiveWish wish) {
        this.activeWishes.add(wish);
        this.setDirty();
    }

    public boolean updateActiveWish(ActiveWish updated) {
        for (int i = 0; i < this.activeWishes.size(); i++) {
            if (this.activeWishes.get(i).wishId() == updated.wishId()) {
                this.activeWishes.set(i, updated);
                this.setDirty();
                return true;
            }
        }
        return false;
    }

    @Nullable
    public ActiveWish removeActiveWish(long wishId) {
        for (int i = 0; i < this.activeWishes.size(); i++) {
            if (this.activeWishes.get(i).wishId() == wishId) {
                ActiveWish removed = this.activeWishes.remove(i);
                this.setDirty();
                return removed;
            }
        }
        return null;
    }

    public void addMemory(UUID maidUuid, WishMemory memory) {
        List<WishMemory> list = this.memoriesByMaid.computeIfAbsent(maidUuid, k -> new ArrayList<>());
        list.add(0, memory);
        while (list.size() > MAX_MEMORIES_PER_MAID) {
            list.remove(list.size() - 1);
        }
        this.setDirty();
    }

    public List<WishMemory> getMemoriesForMaid(UUID maidUuid) {
        List<WishMemory> list = this.memoriesByMaid.get(maidUuid);
        return list == null ? Collections.emptyList() : new ArrayList<>(list);
    }

    public void queuePendingGifts(UUID maidUuid, List<ItemStack> stacks) {
        if (stacks == null || stacks.isEmpty()) {
            return;
        }
        List<ItemStack> queue = this.pendingWishGifts.computeIfAbsent(maidUuid, k -> new ArrayList<>());
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) {
                queue.add(stack.copy());
            }
        }
        this.setDirty();
    }

    public List<ItemStack> pollPendingGifts(UUID maidUuid) {
        List<ItemStack> removed = this.pendingWishGifts.remove(maidUuid);
        if (removed == null || removed.isEmpty()) {
            return Collections.emptyList();
        }
        this.setDirty();
        return removed;
    }

    public void queueOfflineNotice(UUID playerUuid, Component message) {
        if (playerUuid == null || message == null) {
            return;
        }
        List<String> list = this.pendingOfflineNotices.computeIfAbsent(playerUuid, k -> new ArrayList<>());
        list.add(Component.Serializer.toJson(message));
        while (list.size() > MAX_OFFLINE_NOTICES_PER_PLAYER) {
            list.remove(0);
        }
        this.setDirty();
    }

    public List<Component> pollOfflineNotices(UUID playerUuid) {
        List<String> raw = this.pendingOfflineNotices.remove(playerUuid);
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        this.setDirty();
        List<Component> result = new ArrayList<>(raw.size());
        for (String json : raw) {
            try {
                Component parsed = Component.Serializer.fromJson(json);
                if (parsed != null) {
                    result.add(parsed);
                }
            } catch (Exception ignored) {
                result.add(Component.literal(json));
            }
        }
        return result;
    }

    public long getLastFavRewardGameTime(UUID maidUuid) {
        return this.lastFavRewardGameTime.getOrDefault(maidUuid, -1L);
    }

    public void setLastFavRewardGameTime(UUID maidUuid, long gameTime) {
        this.lastFavRewardGameTime.put(maidUuid, gameTime);
        this.setDirty();
    }
}
