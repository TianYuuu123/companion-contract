package com.playermaid.capability;

import com.playermaid.task.PlayerMaidTask;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistent player capability payload storing a player's maid contract relationship,
 * activity range config, assigned task, chat suffix, and favorability points (0..384).
 */
public record MaidRelationData(
        Optional<UUID> masterUuid,
        String masterName,
        MaidRangeMode rangeMode,
        int rangeRadius,
        BlockPos anchorPos,
        ResourceLocation anchorDimension,
        PlayerMaidTask task,
        String chatSuffix,
        int favorability,
        boolean voiceEnabled,
        String soundPackId,
        boolean friendlyFireProtected
) {

    public static final int DEFAULT_RANGE_RADIUS = 32;
    public static final int MIN_RANGE_RADIUS = 4;
    public static final int MAX_RANGE_RADIUS = 256;
    public static final BlockPos DEFAULT_ANCHOR_POS = BlockPos.ZERO;
    public static final ResourceLocation DEFAULT_ANCHOR_DIMENSION = Level.OVERWORLD.location();
    public static final String DEFAULT_CHAT_SUFFIX = "喵";
    public static final int MAX_CHAT_SUFFIX_LENGTH = 16;
    public static final int MIN_FAVORABILITY = 0;
    public static final int MAX_FAVORABILITY = 384;
    public static final boolean DEFAULT_VOICE_ENABLED = true;
    public static final String DEFAULT_SOUND_PACK_ID = "";
    public static final int MAX_SOUND_PACK_ID_LENGTH = 64;
    public static final boolean DEFAULT_FRIENDLY_FIRE_PROTECTED = true;

    public static final MaidRelationData EMPTY = new MaidRelationData(
            Optional.empty(),
            "",
            MaidRangeMode.NONE,
            DEFAULT_RANGE_RADIUS,
            DEFAULT_ANCHOR_POS,
            DEFAULT_ANCHOR_DIMENSION,
            PlayerMaidTask.IDLE,
            DEFAULT_CHAT_SUFFIX,
            MIN_FAVORABILITY,
            DEFAULT_VOICE_ENABLED,
            DEFAULT_SOUND_PACK_ID,
            DEFAULT_FRIENDLY_FIRE_PROTECTED
    );

    public MaidRelationData {
        masterUuid = masterUuid == null ? Optional.empty() : masterUuid;
        masterName = masterName == null ? "" : masterName;
        rangeMode = rangeMode == null ? MaidRangeMode.NONE : rangeMode;
        rangeRadius = clampRadius(rangeRadius);
        anchorPos = anchorPos == null ? DEFAULT_ANCHOR_POS : anchorPos.immutable();
        anchorDimension = anchorDimension == null ? DEFAULT_ANCHOR_DIMENSION : anchorDimension;
        task = task == null ? PlayerMaidTask.IDLE : task;
        chatSuffix = sanitizeChatSuffix(chatSuffix);
        favorability = clampFavorability(favorability);
        soundPackId = sanitizeSoundPackId(soundPackId);
    }

    public static int clampRadius(int radius) {
        return Mth.clamp(radius, MIN_RANGE_RADIUS, MAX_RANGE_RADIUS);
    }

    public static int clampFavorability(int value) {
        return Mth.clamp(value, MIN_FAVORABILITY, MAX_FAVORABILITY);
    }

    /**
     * Sanitizes a player maid's chat suffix: strips CR/LF and truncates to {@link #MAX_CHAT_SUFFIX_LENGTH}.
     * {@code null} falls back to {@link #DEFAULT_CHAT_SUFFIX}; empty string {@code ""} is preserved (disables suffix).
     */
    public static String sanitizeChatSuffix(@Nullable String raw) {
        if (raw == null) {
            return DEFAULT_CHAT_SUFFIX;
        }
        String cleaned = raw.replace("\r", "").replace("\n", "");
        if (cleaned.length() > MAX_CHAT_SUFFIX_LENGTH) {
            cleaned = cleaned.substring(0, MAX_CHAT_SUFFIX_LENGTH);
        }
        return cleaned;
    }

    public static String sanitizeSoundPackId(@Nullable String raw) {
        if (raw == null) {
            return DEFAULT_SOUND_PACK_ID;
        }
        String cleaned = raw.replace("\r", "").replace("\n", "").trim();
        if (cleaned.length() > MAX_SOUND_PACK_ID_LENGTH) {
            cleaned = cleaned.substring(0, MAX_SOUND_PACK_ID_LENGTH);
        }
        return cleaned;
    }

    /**
     * Creates a new relation with default (unrestricted) activity range, IDLE task, default chat suffix, and 0 favorability.
     */
    public static MaidRelationData of(UUID masterUuid, String masterName) {
        return of(masterUuid, masterName, MIN_FAVORABILITY);
    }

    public static MaidRelationData of(UUID masterUuid, String masterName, int favorability) {
        return new MaidRelationData(
                Optional.of(masterUuid),
                masterName,
                MaidRangeMode.NONE,
                DEFAULT_RANGE_RADIUS,
                DEFAULT_ANCHOR_POS,
                DEFAULT_ANCHOR_DIMENSION,
                PlayerMaidTask.IDLE,
                DEFAULT_CHAT_SUFFIX,
                clampFavorability(favorability),
                DEFAULT_VOICE_ENABLED,
                DEFAULT_SOUND_PACK_ID,
                DEFAULT_FRIENDLY_FIRE_PROTECTED
        );
    }

    public MaidRelationData withRange(MaidRangeMode mode, int radius, BlockPos pos, ResourceLocation dimension) {
        return new MaidRelationData(
                this.masterUuid,
                this.masterName,
                mode,
                clampRadius(radius),
                pos,
                dimension,
                this.task,
                this.chatSuffix,
                this.favorability,
                this.voiceEnabled,
                this.soundPackId,
                this.friendlyFireProtected
        );
    }

    public MaidRelationData withRangeAndSuffix(
            MaidRangeMode mode,
            int radius,
            BlockPos pos,
            ResourceLocation dimension,
            @Nullable String newChatSuffix
    ) {
        return new MaidRelationData(
                this.masterUuid,
                this.masterName,
                mode,
                clampRadius(radius),
                pos,
                dimension,
                this.task,
                sanitizeChatSuffix(newChatSuffix),
                this.favorability,
                this.voiceEnabled,
                this.soundPackId,
                this.friendlyFireProtected
        );
    }

    public MaidRelationData withTask(PlayerMaidTask newTask) {
        return new MaidRelationData(
                this.masterUuid,
                this.masterName,
                this.rangeMode,
                this.rangeRadius,
                this.anchorPos,
                this.anchorDimension,
                newTask,
                this.chatSuffix,
                this.favorability,
                this.voiceEnabled,
                this.soundPackId,
                this.friendlyFireProtected
        );
    }

    public MaidRelationData withChatSuffix(@Nullable String newChatSuffix) {
        return new MaidRelationData(
                this.masterUuid,
                this.masterName,
                this.rangeMode,
                this.rangeRadius,
                this.anchorPos,
                this.anchorDimension,
                this.task,
                sanitizeChatSuffix(newChatSuffix),
                this.favorability,
                this.voiceEnabled,
                this.soundPackId,
                this.friendlyFireProtected
        );
    }

    public MaidRelationData withFavorability(int newFavorability) {
        return new MaidRelationData(
                this.masterUuid,
                this.masterName,
                this.rangeMode,
                this.rangeRadius,
                this.anchorPos,
                this.anchorDimension,
                this.task,
                this.chatSuffix,
                clampFavorability(newFavorability),
                this.voiceEnabled,
                this.soundPackId,
                this.friendlyFireProtected
        );
    }

    public MaidRelationData withVoiceSettings(boolean newVoiceEnabled, @Nullable String newSoundPackId) {
        return new MaidRelationData(
                this.masterUuid,
                this.masterName,
                this.rangeMode,
                this.rangeRadius,
                this.anchorPos,
                this.anchorDimension,
                this.task,
                this.chatSuffix,
                this.favorability,
                newVoiceEnabled,
                sanitizeSoundPackId(newSoundPackId),
                this.friendlyFireProtected
        );
    }

    public MaidRelationData withFriendlyFireProtected(boolean newProtected) {
        return new MaidRelationData(
                this.masterUuid,
                this.masterName,
                this.rangeMode,
                this.rangeRadius,
                this.anchorPos,
                this.anchorDimension,
                this.task,
                this.chatSuffix,
                this.favorability,
                this.voiceEnabled,
                this.soundPackId,
                newProtected
        );
    }

    public boolean hasMaster() {
        return masterUuid.isPresent();
    }

    public boolean isMaster(UUID uuid) {
        return masterUuid.isPresent() && masterUuid.get().equals(uuid);
    }

    public boolean isMaster(Player player) {
        return player != null && isMaster(player.getUUID());
    }

    public boolean isSelfContract(UUID playerUuid) {
        return playerUuid != null && masterUuid.isPresent() && masterUuid.get().equals(playerUuid);
    }

    public boolean isSelfContract(Player player) {
        return player != null && isSelfContract(player.getUUID());
    }

    public CompoundTag toNbt() {
        CompoundTag tag = new CompoundTag();
        this.masterUuid.ifPresent(uuid -> tag.putUUID("MasterUuid", uuid));
        tag.putString("MasterName", this.masterName);
        tag.putString("RangeMode", this.rangeMode.getSerializedName());
        tag.putInt("RangeRadius", this.rangeRadius);
        tag.putInt("AnchorX", this.anchorPos.getX());
        tag.putInt("AnchorY", this.anchorPos.getY());
        tag.putInt("AnchorZ", this.anchorPos.getZ());
        tag.putString("AnchorDim", this.anchorDimension.toString());
        tag.putString("Task", this.task.getSerializedName());
        tag.putString("ChatSuffix", this.chatSuffix);
        tag.putInt("Favorability", this.favorability);
        tag.putBoolean("VoiceEnabled", this.voiceEnabled);
        tag.putString("SoundPackId", this.soundPackId);
        tag.putBoolean("FriendlyFireProtected", this.friendlyFireProtected);
        return tag;
    }

    public static MaidRelationData fromNbt(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return EMPTY;
        }
        Optional<UUID> masterUuid = tag.hasUUID("MasterUuid")
                ? Optional.of(tag.getUUID("MasterUuid"))
                : Optional.empty();
        String masterName = tag.getString("MasterName");
        MaidRangeMode rangeMode = MaidRangeMode.byName(tag.getString("RangeMode"));
        int rangeRadius = tag.contains("RangeRadius", Tag.TAG_INT)
                ? tag.getInt("RangeRadius")
                : DEFAULT_RANGE_RADIUS;
        BlockPos anchorPos = new BlockPos(
                tag.getInt("AnchorX"),
                tag.getInt("AnchorY"),
                tag.getInt("AnchorZ")
        );
        ResourceLocation anchorDim = ResourceLocation.tryParse(tag.getString("AnchorDim"));
        if (anchorDim == null) {
            anchorDim = DEFAULT_ANCHOR_DIMENSION;
        }
        PlayerMaidTask task = PlayerMaidTask.byName(tag.getString("Task"));
        String chatSuffix = tag.contains("ChatSuffix", Tag.TAG_STRING)
                ? sanitizeChatSuffix(tag.getString("ChatSuffix"))
                : DEFAULT_CHAT_SUFFIX;
        int favorability = tag.contains("Favorability", Tag.TAG_INT)
                ? clampFavorability(tag.getInt("Favorability"))
                : MIN_FAVORABILITY;
        boolean voiceEnabled = !tag.contains("VoiceEnabled") || tag.getBoolean("VoiceEnabled");
        String soundPackId = tag.contains("SoundPackId", Tag.TAG_STRING)
                ? sanitizeSoundPackId(tag.getString("SoundPackId"))
                : DEFAULT_SOUND_PACK_ID;
        boolean friendlyFireProtected = !tag.contains("FriendlyFireProtected") || tag.getBoolean("FriendlyFireProtected");
        return new MaidRelationData(
                masterUuid, masterName, rangeMode, rangeRadius, anchorPos, anchorDim,
                task, chatSuffix, favorability, voiceEnabled, soundPackId, friendlyFireProtected
        );
    }

    public void writeToBuf(FriendlyByteBuf buf) {
        buf.writeBoolean(this.masterUuid.isPresent());
        this.masterUuid.ifPresent(buf::writeUUID);
        buf.writeUtf(this.masterName);
        this.rangeMode.writeToBuf(buf);
        buf.writeVarInt(this.rangeRadius);
        buf.writeBlockPos(this.anchorPos);
        buf.writeResourceLocation(this.anchorDimension);
        this.task.writeToBuf(buf);
        buf.writeUtf(this.chatSuffix, MAX_CHAT_SUFFIX_LENGTH);
        buf.writeVarInt(this.favorability);
        buf.writeBoolean(this.voiceEnabled);
        buf.writeUtf(this.soundPackId, MAX_SOUND_PACK_ID_LENGTH);
        buf.writeBoolean(this.friendlyFireProtected);
    }

    public static MaidRelationData readFromBuf(FriendlyByteBuf buf) {
        Optional<UUID> masterUuid = buf.readBoolean() ? Optional.of(buf.readUUID()) : Optional.empty();
        String masterName = buf.readUtf();
        MaidRangeMode rangeMode = MaidRangeMode.readFromBuf(buf);
        int rangeRadius = buf.readVarInt();
        BlockPos anchorPos = buf.readBlockPos();
        ResourceLocation anchorDim = buf.readResourceLocation();
        PlayerMaidTask task = PlayerMaidTask.readFromBuf(buf);
        String chatSuffix = sanitizeChatSuffix(buf.readUtf(MAX_CHAT_SUFFIX_LENGTH));
        int favorability = clampFavorability(buf.readVarInt());
        boolean voiceEnabled = buf.readBoolean();
        String soundPackId = sanitizeSoundPackId(buf.readUtf(MAX_SOUND_PACK_ID_LENGTH));
        boolean friendlyFireProtected = buf.readBoolean();
        return new MaidRelationData(
                masterUuid, masterName, rangeMode, rangeRadius, anchorPos, anchorDim,
                task, chatSuffix, favorability, voiceEnabled, soundPackId, friendlyFireProtected
        );
    }
}
