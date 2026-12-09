package com.playermaid.network;

import com.playermaid.game.BoardGameSessionManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S packet answering a board game invitation.
 */
public record BoardGameInviteResponsePacket(
        ResourceLocation dimension,
        BlockPos centerPos,
        boolean accepted
) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeResourceLocation(this.dimension);
        buf.writeBlockPos(this.centerPos);
        buf.writeBoolean(this.accepted);
    }

    public static BoardGameInviteResponsePacket decode(FriendlyByteBuf buf) {
        ResourceLocation dimension = buf.readResourceLocation();
        BlockPos centerPos = buf.readBlockPos();
        boolean accepted = buf.readBoolean();
        return new BoardGameInviteResponsePacket(dimension, centerPos, accepted);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer maid = ctx.getSender();
            if (maid != null) {
                BoardGameSessionManager.handleInviteResponse(maid, this.dimension, this.centerPos, this.accepted);
            }
        });
        ctx.setPacketHandled(true);
    }
}
