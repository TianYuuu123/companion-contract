package com.playermaid.network;

import com.playermaid.game.BoardGameSessionManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S packet for resigning (0) or restarting (1) an active board game session.
 */
public record BoardGameActionPacket(
        ResourceLocation dimension,
        BlockPos centerPos,
        int action
) {

    public static final int ACTION_RESIGN = 0;
    public static final int ACTION_RESTART = 1;

    public void encode(FriendlyByteBuf buf) {
        buf.writeResourceLocation(this.dimension);
        buf.writeBlockPos(this.centerPos);
        buf.writeVarInt(this.action);
    }

    public static BoardGameActionPacket decode(FriendlyByteBuf buf) {
        ResourceLocation dimension = buf.readResourceLocation();
        BlockPos centerPos = buf.readBlockPos();
        int action = buf.readVarInt();
        return new BoardGameActionPacket(dimension, centerPos, action);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null) {
                BoardGameSessionManager.handleAction(player, this.dimension, this.centerPos, this.action);
            }
        });
        ctx.setPacketHandled(true);
    }
}
