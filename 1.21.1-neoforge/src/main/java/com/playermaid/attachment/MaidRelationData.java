package com.playermaid.attachment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.playermaid.task.PlayerMaidTask;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistent player attachment storing a player's maid contract relationship,
 * activity range config, assigned task, chat suffix, favorability, and voice settings.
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
            0,
            DEFAULT_VOICE_ENABLED,
            DEFAULT_SOUND_PACK_ID,
            DEFAULT_FRIENDLY_FIRE_PROTECTED
    );

    public static final Codec<MaidRelationData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.optionalFieldOf("master_uuid").forGetter(MaidRelationData::masterUuid),
            Codec.STRING.optionalFieldOf("master_name", "").forGetter(MaidRelationData::masterName),
            MaidRangeMode.CODEC.optionalFieldOf("range_mode", MaidRangeMode.NONE).forGetter(MaidRelationData::rangeMode),
            Codec.INT.optionalFieldOf("range_radius", DEFAULT_RANGE_RADIUS).forGetter(MaidRelationData::rangeRadius),
            BlockPos.CODEC.optionalFieldOf("anchor_pos", DEFAULT_ANCHOR_POS).forGetter(MaidRelationData::anchorPos),
            ResourceLocation.CODEC.optionalFieldOf("anchor_dimension", DEFAULT_ANCHOR_DIMENSION)
                    .forGetter(MaidRelationData::anchorDimension),
            PlayerMaidTask.CODEC.optionalFieldOf("task", PlayerMaidTask.IDLE).forGetter(MaidRelationData::task),
            Codec.STRING.optionalFieldOf("chat_suffix", DEFAULT_CHAT_SUFFIX).forGetter(MaidRelationData::chatSuffix),
            Codec.INT.optionalFieldOf("favorability", 0).forGetter(MaidRelationData::favorability),
            Codec.BOOL.optionalFieldOf("voice_enabled", DEFAULT_VOICE_ENABLED).forGetter(MaidRelationData::voiceEnabled),
            Codec.STRING.optionalFieldOf("sound_pack_id", DEFAULT_SOUND_PACK_ID).forGetter(MaidRelationData::soundPackId),
            Codec.BOOL.optionalFieldOf("friendly_fire_protected", DEFAULT_FRIENDLY_FIRE_PROTECTED)
                    .forGetter(MaidRelationData::friendlyFireProtected)
    ).apply(instance, MaidRelationData::new));

    private static final StreamCodec<ByteBuf, Optional<UUID>> OPTIONAL_UUID_CODEC =
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC);

    /**
     * Uses StreamCodec.of because 12 fields exceed StreamCodec.composite's 6-argument overload.
     */
    public static final StreamCodec<ByteBuf, MaidRelationData> STREAM_CODEC = StreamCodec.of(
            (buf, data) -> {
                OPTIONAL_UUID_CODEC.encode(buf, data.masterUuid());
                ByteBufCodecs.STRING_UTF8.encode(buf, data.masterName());
                MaidRangeMode.STREAM_CODEC.encode(buf, data.rangeMode());
                ByteBufCodecs.VAR_INT.encode(buf, data.rangeRadius());
                BlockPos.STREAM_CODEC.encode(buf, data.anchorPos());
                ResourceLocation.STREAM_CODEC.encode(buf, data.anchorDimension());
                PlayerMaidTask.STREAM_CODEC.encode(buf, data.task());
                ByteBufCodecs.STRING_UTF8.encode(buf, data.chatSuffix());
                ByteBufCodecs.VAR_INT.encode(buf, data.favorability());
                ByteBufCodecs.BOOL.encode(buf, data.voiceEnabled());
                ByteBufCodecs.STRING_UTF8.encode(buf, data.soundPackId());
                ByteBufCodecs.BOOL.encode(buf, data.friendlyFireProtected());
            },
            buf -> new MaidRelationData(
                    OPTIONAL_UUID_CODEC.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    MaidRangeMode.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    BlockPos.STREAM_CODEC.decode(buf),
                    ResourceLocation.STREAM_CODEC.decode(buf),
                    PlayerMaidTask.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf)
            )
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
        return Math.clamp(radius, MIN_RANGE_RADIUS, MAX_RANGE_RADIUS);
    }

    public static int clampFavorability(int value) {
        return Math.clamp(value, MIN_FAVORABILITY, MAX_FAVORABILITY);
    }

    public static String sanitizeChatSuffix(String raw) {
        if (raw == null) {
            return DEFAULT_CHAT_SUFFIX;
        }
        String cleaned = raw.replace("\r", "").replace("\n", "");
        if (cleaned.length() > MAX_CHAT_SUFFIX_LENGTH) {
            cleaned = cleaned.substring(0, MAX_CHAT_SUFFIX_LENGTH);
        }
        return cleaned;
    }

    public static String sanitizeSoundPackId(String raw) {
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
     * Creates a new relation with default activity range, IDLE task, default chat suffix,
     * 0 favorability, and default voice settings.
     */
    public static MaidRelationData of(UUID masterUuid, String masterName) {
        return of(masterUuid, masterName, 0);
    }

    /**
     * Creates a new relation preserving an existing favorability point value.
     */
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

    /**
     * Creates an uncontracted record that preserves favorability across contract release.
     */
    public static MaidRelationData emptyWithFavorability(int favorability) {
        int clamped = clampFavorability(favorability);
        if (clamped == 0) {
            return EMPTY;
        }
        return new MaidRelationData(
                Optional.empty(),
                "",
                MaidRangeMode.NONE,
                DEFAULT_RANGE_RADIUS,
                DEFAULT_ANCHOR_POS,
                DEFAULT_ANCHOR_DIMENSION,
                PlayerMaidTask.IDLE,
                DEFAULT_CHAT_SUFFIX,
                clamped,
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

    public MaidRelationData withRangeAndChatSuffix(
            MaidRangeMode mode,
            int radius,
            BlockPos pos,
            ResourceLocation dimension,
            String newChatSuffix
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

    public MaidRelationData withChatSuffix(String newChatSuffix) {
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

    public MaidRelationData withVoiceSettings(boolean newVoiceEnabled, String newSoundPackId) {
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

    public MaidRelationData withFriendlyFireProtected(boolean newFriendlyFireProtected) {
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
                newFriendlyFireProtected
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
}
