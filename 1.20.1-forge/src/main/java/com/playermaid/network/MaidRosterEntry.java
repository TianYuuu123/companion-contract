package com.playermaid.network;

import com.playermaid.capability.MaidRangeMode;
import com.playermaid.capability.MaidRelationData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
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
        int favorability
) {

    public static final double DISTANCE_UNKNOWN = -1.0D;
    public static final double DISTANCE_OTHER_DIMENSION = -2.0D;

    public void writeToBuf(FriendlyByteBuf buf) {
        buf.writeBoolean(this.isPlayerMaid);
        buf.writeBoolean(this.isSelfContract);
        buf.writeUUID(this.maidUuid);
        buf.writeUtf(this.maidName == null ? "" : this.maidName);
        buf.writeBoolean(this.online);
        buf.writeBoolean(this.canRemoteBackpack);
        buf.writeBoolean(this.canRelease);
        buf.writeUtf(this.directMasterName == null ? "" : this.directMasterName);
        buf.writeFloat(this.health);
        buf.writeFloat(this.maxHealth);
        buf.writeVarInt(this.foodLevel);
        buf.writeDouble(this.distance);
        this.rangeMode.writeToBuf(buf);
        buf.writeVarInt(this.rangeRadius);
        buf.writeBlockPos(this.anchorPos);
        buf.writeResourceLocation(this.anchorDimension);
        buf.writeUtf(this.chatSuffix == null ? "" : this.chatSuffix, MaidRelationData.MAX_CHAT_SUFFIX_LENGTH);
        buf.writeVarInt(this.favorability);
    }

    public static MaidRosterEntry readFromBuf(FriendlyByteBuf buf) {
        boolean isPlayerMaid = buf.readBoolean();
        boolean isSelfContract = buf.readBoolean();
        UUID maidUuid = buf.readUUID();
        String maidName = buf.readUtf();
        boolean online = buf.readBoolean();
        boolean canRemoteBackpack = buf.readBoolean();
        boolean canRelease = buf.readBoolean();
        String directMasterName = buf.readUtf();
        float health = buf.readFloat();
        float maxHealth = buf.readFloat();
        int foodLevel = buf.readVarInt();
        double distance = buf.readDouble();
        MaidRangeMode rangeMode = MaidRangeMode.readFromBuf(buf);
        int rangeRadius = buf.readVarInt();
        BlockPos anchorPos = buf.readBlockPos();
        ResourceLocation anchorDimension = buf.readResourceLocation();
        String chatSuffix = buf.readUtf(MaidRelationData.MAX_CHAT_SUFFIX_LENGTH);
        int favorability = MaidRelationData.clampFavorability(buf.readVarInt());
        return new MaidRosterEntry(
                isPlayerMaid, isSelfContract, maidUuid, maidName, online, canRemoteBackpack,
                canRelease, directMasterName,
                health, maxHealth, foodLevel, distance,
                rangeMode, rangeRadius, anchorPos, anchorDimension, chatSuffix, favorability
        );
    }
}
