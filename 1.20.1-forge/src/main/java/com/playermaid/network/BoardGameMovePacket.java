package com.playermaid.network;

import com.playermaid.game.BoardGameSessionManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S packet submitting a move on a Gomoku / Chinese Chess / Western Chess board.
 */
public record BoardGameMovePacket(
        ResourceLocation dimension,
        BlockPos centerPos,
        int from,
        int to
) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeResourceLocation(this.dimension);
        buf.writeBlockPos(this.centerPos);
        buf.writeVarInt(this.from);
        buf.writeVarInt(this.to);
    }

    public static BoardGameMovePacket decode(FriendlyByteBuf buf) {
        ResourceLocation dimension = buf.readResourceLocation();
        BlockPos centerPos = buf.readBlockPos();
        int from = buf.readVarInt();
        int to = buf.readVarInt();
        return new BoardGameMovePacket(dimension, centerPos, from, to);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null) {
                BoardGameSessionManager.handleMove(player, this.dimension, this.centerPos, this.from, this.to);
            }
        });
        ctx.setPacketHandled(true);
    }
}
