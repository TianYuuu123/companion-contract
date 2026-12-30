package com.playermaid.network;

import com.playermaid.attachment.MaidRangeMode;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Snapshot of a single maid (either a contracted player maid or a regular Touhou Little Maid EntityMaid)
 * shown in the Maid Roster book screen.
 */
public record MaidRosterEntry(
        boolean isPlayerMaid,
        boolean isSelfContract,
        UUID maidUuid,
        String maidName,
        boolean online,
        boolean canRemoteBackpack,
        boolean canRelease,
        String directMasterName,
        float health,
        float maxHealth,
        int foodLevel,
        double distance,
        MaidRangeMode rangeMode,
        int rangeRadius,
        BlockPos anchorPos,
        ResourceLocation anchorDimension,
        String chatSuffix,
        int favorability,
        boolean voiceEnabled,
        String soundPackId,
        int pendingWishCount,
        boolean friendlyFireProtected
) {

    public static final double DISTANCE_UNKNOWN = -1.0D;
    public static final double DISTANCE_OTHER_DIMENSION = -2.0D;

    public static final StreamCodec<ByteBuf, MaidRosterEntry> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public MaidRosterEntry decode(ByteBuf buf) {
            boolean isPlayerMaid = ByteBufCodecs.BOOL.decode(buf);
            boolean isSelfContract = ByteBufCodecs.BOOL.decode(buf);
            UUID maidUuid = UUIDUtil.STREAM_CODEC.decode(buf);
            String maidName = ByteBufCodecs.STRING_UTF8.decode(buf);
            boolean online = ByteBufCodecs.BOOL.decode(buf);
            boolean canRemoteBackpack = ByteBufCodecs.BOOL.decode(buf);
            boolean canRelease = ByteBufCodecs.BOOL.decode(buf);
            String directMasterName = ByteBufCodecs.STRING_UTF8.decode(buf);
            float health = ByteBufCodecs.FLOAT.decode(buf);
            float maxHealth = ByteBufCodecs.FLOAT.decode(buf);
            int foodLevel = ByteBufCodecs.VAR_INT.decode(buf);
            double distance = ByteBufCodecs.DOUBLE.decode(buf);
            MaidRangeMode rangeMode = MaidRangeMode.STREAM_CODEC.decode(buf);
            int rangeRadius = ByteBufCodecs.VAR_INT.decode(buf);
            BlockPos anchorPos = BlockPos.STREAM_CODEC.decode(buf);
            ResourceLocation anchorDimension = ResourceLocation.STREAM_CODEC.decode(buf);
            String chatSuffix = ByteBufCodecs.STRING_UTF8.decode(buf);
            int favorability = ByteBufCodecs.VAR_INT.decode(buf);
            boolean voiceEnabled = ByteBufCodecs.BOOL.decode(buf);
            String soundPackId = ByteBufCodecs.STRING_UTF8.decode(buf);
            int pendingWishCount = ByteBufCodecs.VAR_INT.decode(buf);
            boolean friendlyFireProtected = ByteBufCodecs.BOOL.decode(buf);
            return new MaidRosterEntry(
                    isPlayerMaid, isSelfContract, maidUuid, maidName, online, canRemoteBackpack,
                    canRelease, directMasterName,
                    health, maxHealth, foodLevel, distance,
                    rangeMode, rangeRadius, anchorPos, anchorDimension, chatSuffix, favorability,
                    voiceEnabled, soundPackId, pendingWishCount, friendlyFireProtected
            );
        }

        @Override
        public void encode(ByteBuf buf, MaidRosterEntry entry) {
            ByteBufCodecs.BOOL.encode(buf, entry.isPlayerMaid());
            ByteBufCodecs.BOOL.encode(buf, entry.isSelfContract());
            UUIDUtil.STREAM_CODEC.encode(buf, entry.maidUuid());
            ByteBufCodecs.STRING_UTF8.encode(buf, entry.maidName());
            ByteBufCodecs.BOOL.encode(buf, entry.online());
            ByteBufCodecs.BOOL.encode(buf, entry.canRemoteBackpack());
            ByteBufCodecs.BOOL.encode(buf, entry.canRelease());
            ByteBufCodecs.STRING_UTF8.encode(buf, entry.directMasterName() == null ? "" : entry.directMasterName());
            ByteBufCodecs.FLOAT.encode(buf, entry.health());
            ByteBufCodecs.FLOAT.encode(buf, entry.maxHealth());
            ByteBufCodecs.VAR_INT.encode(buf, entry.foodLevel());
            ByteBufCodecs.DOUBLE.encode(buf, entry.distance());
            MaidRangeMode.STREAM_CODEC.encode(buf, entry.rangeMode());
            ByteBufCodecs.VAR_INT.encode(buf, entry.rangeRadius());
            BlockPos.STREAM_CODEC.encode(buf, entry.anchorPos());
            ResourceLocation.STREAM_CODEC.encode(buf, entry.anchorDimension());
            ByteBufCodecs.STRING_UTF8.encode(buf, entry.chatSuffix() == null ? "" : entry.chatSuffix());
            ByteBufCodecs.VAR_INT.encode(buf, entry.favorability());
            ByteBufCodecs.BOOL.encode(buf, entry.voiceEnabled());
            ByteBufCodecs.STRING_UTF8.encode(buf, entry.soundPackId() == null ? "" : entry.soundPackId());
            ByteBufCodecs.VAR_INT.encode(buf, entry.pendingWishCount());
            ByteBufCodecs.BOOL.encode(buf, entry.friendlyFireProtected());
        }
    };

    public MaidRosterEntry withVoiceSettings(boolean newVoiceEnabled, String newSoundPackId) {
        return new MaidRosterEntry(
                isPlayerMaid, isSelfContract, maidUuid, maidName, online, canRemoteBackpack,
                canRelease, directMasterName, health, maxHealth, foodLevel, distance,
                rangeMode, rangeRadius, anchorPos, anchorDimension, chatSuffix, favorability,
                newVoiceEnabled, newSoundPackId == null ? "" : newSoundPackId, pendingWishCount, friendlyFireProtected
        );
    }

    public MaidRosterEntry withFriendlyFireProtected(boolean newFriendlyFireProtected) {
        return new MaidRosterEntry(
                isPlayerMaid, isSelfContract, maidUuid, maidName, online, canRemoteBackpack,
                canRelease, directMasterName, health, maxHealth, foodLevel, distance,
                rangeMode, rangeRadius, anchorPos, anchorDimension, chatSuffix, favorability,
                voiceEnabled, soundPackId, pendingWishCount, newFriendlyFireProtected
        );
    }
}
