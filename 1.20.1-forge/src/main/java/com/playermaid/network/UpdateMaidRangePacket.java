package com.playermaid.network;

import com.playermaid.capability.MaidRangeMode;
import com.playermaid.capability.MaidRelationData;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * C2S packet sent from MaidRosterScreen to update an owned player maid's activity range configuration.
 */
public record UpdateMaidRangePacket(
        UUID maidUuid,
        MaidRangeMode rangeMode,
        int rangeRadius,
        BlockPos anchorPos,
        ResourceLocation anchorDimension,
        String chatSuffix
) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.maidUuid);
        this.rangeMode.writeToBuf(buf);
        buf.writeVarInt(this.rangeRadius);
        buf.writeBlockPos(this.anchorPos);
        buf.writeResourceLocation(this.anchorDimension);
        buf.writeUtf(this.chatSuffix == null ? "" : this.chatSuffix, MaidRelationData.MAX_CHAT_SUFFIX_LENGTH);
    }

    public static UpdateMaidRangePacket decode(FriendlyByteBuf buf) {
        UUID maidUuid = buf.readUUID();
        MaidRangeMode rangeMode = MaidRangeMode.readFromBuf(buf);
        int rangeRadius = buf.readVarInt();
        BlockPos anchorPos = buf.readBlockPos();
        ResourceLocation anchorDimension = buf.readResourceLocation();
        String chatSuffix = buf.readUtf(MaidRelationData.MAX_CHAT_SUFFIX_LENGTH);
        return new UpdateMaidRangePacket(maidUuid, rangeMode, rangeRadius, anchorPos, anchorDimension, chatSuffix);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer master = ctx.getSender();
            if (master != null) {
                MaidRelationManager.handleUpdateMaidRange(master, this);
            }
        });
        ctx.setPacketHandled(true);
    }
}
