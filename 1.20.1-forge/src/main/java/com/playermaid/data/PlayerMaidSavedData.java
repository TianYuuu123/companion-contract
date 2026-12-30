package com.playermaid.data;

import com.playermaid.capability.MaidRangeMode;
import com.playermaid.capability.MaidRelationData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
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
 * World-level index of all contracted player maids (including offline ones),
 * pending activity range updates, pending offline contract releases,
 * and pending bauble items queued for offline masters.
 */
public class PlayerMaidSavedData extends SavedData {

    private static final String DATA_NAME = "companion_contract_data";
    private static final String TAG_MAIDS = "Maids";
    private static final String TAG_PENDING_RETURNS = "PendingReturns";
    private static final String TAG_PENDING_RELEASES = "PendingReleases";

    private final Map<UUID, MaidEntry> entries = new HashMap<>();
    private final Map<UUID, List<ItemStack>> pendingReturnItems = new HashMap<>();
    private final Map<UUID, UUID> pendingOfflineReleases = new HashMap<>();

    public record MaidEntry(
            UUID maidUuid,
            UUID masterUuid,
            String maidName,
            MaidRangeMode rangeMode,
            int rangeRadius,
            BlockPos anchorPos,
            ResourceLocation anchorDimension,
            boolean pendingRangeUpdate,
            String chatSuffix,
            int favorability,
            boolean voiceEnabled,
            String soundPackId,
            boolean friendlyFireProtected
    ) {
        public MaidEntry {
            maidName = maidName == null ? "" : maidName;
            rangeMode = rangeMode == null ? MaidRangeMode.NONE : rangeMode;
            rangeRadius = MaidRelationData.clampRadius(rangeRadius);
            anchorPos = anchorPos == null ? MaidRelationData.DEFAULT_ANCHOR_POS : anchorPos.immutable();
            anchorDimension = anchorDimension == null ? MaidRelationData.DEFAULT_ANCHOR_DIMENSION : anchorDimension;
            chatSuffix = MaidRelationData.sanitizeChatSuffix(chatSuffix);
            favorability = MaidRelationData.clampFavorability(favorability);
            soundPackId = MaidRelationData.sanitizeSoundPackId(soundPackId);
        }

        public MaidEntry withRange(
                MaidRangeMode mode,
                int radius,
                BlockPos pos,
                ResourceLocation dimension,
                @Nullable String newChatSuffix,
                boolean pending
        ) {
            return new MaidEntry(
                    this.maidUuid,
                    this.masterUuid,
                    this.maidName,
                    mode,
                    MaidRelationData.clampRadius(radius),
                    pos,
                    dimension,
                    pending,
                    MaidRelationData.sanitizeChatSuffix(newChatSuffix),
                    this.favorability,
                    this.voiceEnabled,
                    this.soundPackId,
                    this.friendlyFireProtected
            );
        }

        public MaidEntry withFavorability(int newFavorability) {
            return new MaidEntry(
                    this.maidUuid,
                    this.masterUuid,
                    this.maidName,
                    this.rangeMode,
                    this.rangeRadius,
                    this.anchorPos,
                    this.anchorDimension,
                    this.pendingRangeUpdate,
                    this.chatSuffix,
                    MaidRelationData.clampFavorability(newFavorability),
                    this.voiceEnabled,
                    this.soundPackId,
                    this.friendlyFireProtected
            );
        }

        public MaidEntry withVoiceSettings(boolean newVoiceEnabled, @Nullable String newSoundPackId, boolean pending) {
            return new MaidEntry(
                    this.maidUuid,
                    this.masterUuid,
                    this.maidName,
                    this.rangeMode,
                    this.rangeRadius,
                    this.anchorPos,
                    this.anchorDimension,
                    pending || this.pendingRangeUpdate,
                    this.chatSuffix,
                    this.favorability,
                    newVoiceEnabled,
                    MaidRelationData.sanitizeSoundPackId(newSoundPackId),
                    this.friendlyFireProtected
            );
        }

        public MaidEntry withFriendlyFireProtected(boolean newProtected, boolean pending) {
            return new MaidEntry(
                    this.maidUuid,
                    this.masterUuid,
                    this.maidName,
                    this.rangeMode,
                    this.rangeRadius,
                    this.anchorPos,
                    this.anchorDimension,
                    pending || this.pendingRangeUpdate,
                    this.chatSuffix,
                    this.favorability,
                    this.voiceEnabled,
                    this.soundPackId,
                    newProtected
            );
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("MaidUuid", this.maidUuid);
            tag.putUUID("MasterUuid", this.masterUuid);
            tag.putString("MaidName", this.maidName);
            tag.putString("RangeMode", this.rangeMode.getSerializedName());
            tag.putInt("RangeRadius", this.rangeRadius);
            tag.putInt("AnchorX", this.anchorPos.getX());
            tag.putInt("AnchorY", this.anchorPos.getY());
            tag.putInt("AnchorZ", this.anchorPos.getZ());
            tag.putString("AnchorDim", this.anchorDimension.toString());
            tag.putBoolean("PendingRangeUpdate", this.pendingRangeUpdate);
            tag.putString("ChatSuffix", this.chatSuffix);
            tag.putInt("Favorability", this.favorability);
            tag.putBoolean("VoiceEnabled", this.voiceEnabled);
            tag.putString("SoundPackId", this.soundPackId);
            tag.putBoolean("FriendlyFireProtected", this.friendlyFireProtected);
            return tag;
        }

        @Nullable
        public static MaidEntry fromTag(CompoundTag tag) {
            if (!tag.hasUUID("MaidUuid") || !tag.hasUUID("MasterUuid")) {
                return null;
            }
            UUID maidUuid = tag.getUUID("MaidUuid");
            UUID masterUuid = tag.getUUID("MasterUuid");
            String maidName = tag.getString("MaidName");
            MaidRangeMode mode = MaidRangeMode.byName(tag.getString("RangeMode"));
            int radius = tag.contains("RangeRadius", Tag.TAG_INT)
                    ? tag.getInt("RangeRadius")
                    : MaidRelationData.DEFAULT_RANGE_RADIUS;
            BlockPos pos = new BlockPos(
                    tag.getInt("AnchorX"),
                    tag.getInt("AnchorY"),
                    tag.getInt("AnchorZ")
            );
            ResourceLocation dim = ResourceLocation.tryParse(tag.getString("AnchorDim"));
            if (dim == null) {
                dim = MaidRelationData.DEFAULT_ANCHOR_DIMENSION;
            }
            boolean pending = tag.getBoolean("PendingRangeUpdate");
            String chatSuffix = tag.contains("ChatSuffix", Tag.TAG_STRING)
                    ? MaidRelationData.sanitizeChatSuffix(tag.getString("ChatSuffix"))
                    : MaidRelationData.DEFAULT_CHAT_SUFFIX;
            int favorability = tag.contains("Favorability", Tag.TAG_INT)
                    ? MaidRelationData.clampFavorability(tag.getInt("Favorability"))
                    : MaidRelationData.MIN_FAVORABILITY;
            boolean voiceEnabled = !tag.contains("VoiceEnabled") || tag.getBoolean("VoiceEnabled");
            String soundPackId = tag.contains("SoundPackId", Tag.TAG_STRING)
                    ? MaidRelationData.sanitizeSoundPackId(tag.getString("SoundPackId"))
                    : MaidRelationData.DEFAULT_SOUND_PACK_ID;
            boolean friendlyFireProtected = !tag.contains("FriendlyFireProtected")
                    || tag.getBoolean("FriendlyFireProtected");
            return new MaidEntry(
                    maidUuid, masterUuid, maidName, mode, radius, pos, dim,
                    pending, chatSuffix, favorability, voiceEnabled, soundPackId, friendlyFireProtected
            );
        }
    }

    public static PlayerMaidSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                PlayerMaidSavedData::load,
                PlayerMaidSavedData::new,
                DATA_NAME
        );
    }

    public static PlayerMaidSavedData load(CompoundTag tag) {
        PlayerMaidSavedData data = new PlayerMaidSavedData();

        ListTag list = tag.getList(TAG_MAIDS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            MaidEntry entry = MaidEntry.fromTag(list.getCompound(i));
            if (entry != null) {
                data.entries.put(entry.maidUuid(), entry);
            }
        }

        ListTag returnsList = tag.getList(TAG_PENDING_RETURNS, Tag.TAG_COMPOUND);
        for (int i = 0; i < returnsList.size(); i++) {
            CompoundTag ownerTag = returnsList.getCompound(i);
            if (!ownerTag.hasUUID("MasterUuid")) {
                continue;
            }
            UUID masterUuid = ownerTag.getUUID("MasterUuid");
            ListTag itemsTag = ownerTag.getList("Items", Tag.TAG_COMPOUND);
            List<ItemStack> stacks = new ArrayList<>();
            for (int j = 0; j < itemsTag.size(); j++) {
                ItemStack stack = ItemStack.of(itemsTag.getCompound(j));
                if (!stack.isEmpty()) {
                    stacks.add(stack);
                }
            }
            if (!stacks.isEmpty()) {
                data.pendingReturnItems.put(masterUuid, stacks);
            }
        }

        ListTag releasesList = tag.getList(TAG_PENDING_RELEASES, Tag.TAG_COMPOUND);
        for (int i = 0; i < releasesList.size(); i++) {
            CompoundTag relTag = releasesList.getCompound(i);
            if (relTag.hasUUID("MaidUuid") && relTag.hasUUID("OldMasterUuid")) {
                data.pendingOfflineReleases.put(relTag.getUUID("MaidUuid"), relTag.getUUID("OldMasterUuid"));
            }
        }

        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (MaidEntry entry : this.entries.values()) {
            list.add(entry.toTag());
        }
        tag.put(TAG_MAIDS, list);

        ListTag returnsList = new ListTag();
        for (Map.Entry<UUID, List<ItemStack>> e : this.pendingReturnItems.entrySet()) {
            if (e.getValue().isEmpty()) {
                continue;
            }
            CompoundTag ownerTag = new CompoundTag();
            ownerTag.putUUID("MasterUuid", e.getKey());
            ListTag itemsTag = new ListTag();
            for (ItemStack stack : e.getValue()) {
                if (!stack.isEmpty()) {
                    itemsTag.add(stack.save(new CompoundTag()));
                }
            }
            ownerTag.put("Items", itemsTag);
            returnsList.add(ownerTag);
        }
        tag.put(TAG_PENDING_RETURNS, returnsList);

        ListTag releasesList = new ListTag();
        for (Map.Entry<UUID, UUID> e : this.pendingOfflineReleases.entrySet()) {
            CompoundTag relTag = new CompoundTag();
            relTag.putUUID("MaidUuid", e.getKey());
            relTag.putUUID("OldMasterUuid", e.getValue());
            releasesList.add(relTag);
        }
        tag.put(TAG_PENDING_RELEASES, releasesList);

        return tag;
    }

    public void putMaid(
            UUID maidUuid,
            UUID masterUuid,
            String maidName,
            MaidRangeMode mode,
            int radius,
            BlockPos anchorPos,
            ResourceLocation anchorDimension,
            boolean pendingRangeUpdate
    ) {
        putMaid(maidUuid, masterUuid, maidName, mode, radius, anchorPos, anchorDimension, pendingRangeUpdate,
                MaidRelationData.DEFAULT_CHAT_SUFFIX);
    }

    public void putMaid(
            UUID maidUuid,
            UUID masterUuid,
            String maidName,
            MaidRangeMode mode,
            int radius,
            BlockPos anchorPos,
            ResourceLocation anchorDimension,
            boolean pendingRangeUpdate,
            @Nullable String chatSuffix
    ) {
        MaidEntry existing = this.entries.get(maidUuid);
        int existingFav = existing != null ? existing.favorability() : MaidRelationData.MIN_FAVORABILITY;
        putMaid(maidUuid, masterUuid, maidName, mode, radius, anchorPos, anchorDimension,
                pendingRangeUpdate, chatSuffix, existingFav);
    }

    public void putMaid(
            UUID maidUuid,
            UUID masterUuid,
            String maidName,
            MaidRangeMode mode,
            int radius,
            BlockPos anchorPos,
            ResourceLocation anchorDimension,
            boolean pendingRangeUpdate,
            @Nullable String chatSuffix,
            int favorability
    ) {
        MaidEntry existing = this.entries.get(maidUuid);
        boolean existingVoice = existing != null ? existing.voiceEnabled() : MaidRelationData.DEFAULT_VOICE_ENABLED;
        String existingPack = existing != null ? existing.soundPackId() : MaidRelationData.DEFAULT_SOUND_PACK_ID;
        putMaid(maidUuid, masterUuid, maidName, mode, radius, anchorPos, anchorDimension,
                pendingRangeUpdate, chatSuffix, favorability, existingVoice, existingPack);
    }

    public void putMaid(
            UUID maidUuid,
            UUID masterUuid,
            String maidName,
            MaidRangeMode mode,
            int radius,
            BlockPos anchorPos,
            ResourceLocation anchorDimension,
            boolean pendingRangeUpdate,
            @Nullable String chatSuffix,
            int favorability,
            boolean voiceEnabled,
            @Nullable String soundPackId
    ) {
        MaidEntry existing = this.entries.get(maidUuid);
        boolean existingFf = existing != null
                ? existing.friendlyFireProtected()
                : MaidRelationData.DEFAULT_FRIENDLY_FIRE_PROTECTED;
        putMaid(maidUuid, masterUuid, maidName, mode, radius, anchorPos, anchorDimension,
                pendingRangeUpdate, chatSuffix, favorability, voiceEnabled, soundPackId, existingFf);
    }

    public void putMaid(
            UUID maidUuid,
            UUID masterUuid,
            String maidName,
            MaidRangeMode mode,
            int radius,
            BlockPos anchorPos,
            ResourceLocation anchorDimension,
            boolean pendingRangeUpdate,
            @Nullable String chatSuffix,
            int favorability,
            boolean voiceEnabled,
            @Nullable String soundPackId,
            boolean friendlyFireProtected
    ) {
        this.entries.put(maidUuid, new MaidEntry(
                maidUuid, masterUuid, maidName, mode, radius, anchorPos, anchorDimension,
                pendingRangeUpdate, chatSuffix, favorability, voiceEnabled, soundPackId, friendlyFireProtected
        ));
        this.pendingOfflineReleases.remove(maidUuid);
        this.setDirty();
    }

    public void updateFriendlyFireProtected(UUID maidUuid, boolean friendlyFireProtected, boolean pending) {
        MaidEntry existing = this.entries.get(maidUuid);
        if (existing != null) {
            this.entries.put(maidUuid, existing.withFriendlyFireProtected(friendlyFireProtected, pending));
            this.setDirty();
        }
    }

    public void updateVoiceSettings(UUID maidUuid, boolean voiceEnabled, @Nullable String soundPackId) {
        updateVoiceSettings(maidUuid, voiceEnabled, soundPackId, true);
    }

    public void updateVoiceSettings(UUID maidUuid, boolean voiceEnabled, @Nullable String soundPackId, boolean pending) {
        MaidEntry existing = this.entries.get(maidUuid);
        if (existing != null) {
            this.entries.put(maidUuid, existing.withVoiceSettings(voiceEnabled, soundPackId, pending));
            this.setDirty();
        }
    }

    public void updateFavorability(UUID maidUuid, int favorability) {
        MaidEntry existing = this.entries.get(maidUuid);
        if (existing != null) {
            int clamped = MaidRelationData.clampFavorability(favorability);
            if (existing.favorability() != clamped) {
                this.entries.put(maidUuid, existing.withFavorability(clamped));
                this.setDirty();
            }
        }
    }

    public void putEntry(MaidEntry entry) {
        this.entries.put(entry.maidUuid(), entry);
        this.pendingOfflineReleases.remove(entry.maidUuid());
        this.setDirty();
    }

    public void removeMaid(UUID maidUuid) {
        if (this.entries.remove(maidUuid) != null) {
            this.setDirty();
        }
    }

    @Nullable
    public MaidEntry getMaid(UUID maidUuid) {
        return this.entries.get(maidUuid);
    }

    public List<MaidEntry> getMaidsForMaster(UUID masterUuid) {
        List<MaidEntry> result = new ArrayList<>();
        for (MaidEntry entry : this.entries.values()) {
            if (entry.masterUuid().equals(masterUuid)) {
                result.add(entry);
            }
        }
        return result;
    }

    public Map<UUID, MaidEntry> getAllEntries() {
        return Collections.unmodifiableMap(this.entries);
    }

    public void queueReturnItems(UUID masterUuid, List<ItemStack> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        List<ItemStack> queue = this.pendingReturnItems.computeIfAbsent(masterUuid, k -> new ArrayList<>());
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) {
                queue.add(stack.copy());
            }
        }
        this.setDirty();
    }

    public List<ItemStack> pollReturnItems(UUID masterUuid) {
        List<ItemStack> items = this.pendingReturnItems.remove(masterUuid);
        if (items != null && !items.isEmpty()) {
            this.setDirty();
            return items;
        }
        return List.of();
    }

    public void markOfflineRelease(UUID maidUuid, UUID oldMasterUuid) {
        this.pendingOfflineReleases.put(maidUuid, oldMasterUuid);
        this.setDirty();
    }

    @Nullable
    public UUID pollOfflineRelease(UUID maidUuid) {
        UUID oldMaster = this.pendingOfflineReleases.remove(maidUuid);
        if (oldMaster != null) {
            this.setDirty();
        }
        return oldMaster;
    }
}
