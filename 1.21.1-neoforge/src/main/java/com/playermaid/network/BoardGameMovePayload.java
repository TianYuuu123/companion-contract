package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.game.BoardGameSessionManager;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S payload submitting a move on a Gomoku / Chinese Chess / Western Chess board.
 */
public record BoardGameMovePayload(
        ResourceLocation dimension,
        BlockPos centerPos,
        int from,
        int to
) implements CustomPacketPayload {

    public static final Type<BoardGameMovePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "board_game_move"));

    public static final StreamCodec<ByteBuf, BoardGameMovePayload> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            BoardGameMovePayload::dimension,
            BlockPos.STREAM_CODEC,
            BoardGameMovePayload::centerPos,
            ByteBufCodecs.VAR_INT,
            BoardGameMovePayload::from,
            ByteBufCodecs.VAR_INT,
            BoardGameMovePayload::to,
            BoardGameMovePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(BoardGameMovePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                BoardGameSessionManager.handleMove(player, payload.dimension(), payload.centerPos(), payload.from(), payload.to());
            }
        });
    }
}
