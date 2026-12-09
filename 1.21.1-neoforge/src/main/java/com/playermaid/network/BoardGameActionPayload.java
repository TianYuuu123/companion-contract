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
 * C2S payload for resigning (0) or restarting (1) an active board game session.
 */
public record BoardGameActionPayload(
        ResourceLocation dimension,
        BlockPos centerPos,
        int action
) implements CustomPacketPayload {

    public static final int ACTION_RESIGN = 0;
    public static final int ACTION_RESTART = 1;

    public static final Type<BoardGameActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "board_game_action"));

    public static final StreamCodec<ByteBuf, BoardGameActionPayload> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            BoardGameActionPayload::dimension,
            BlockPos.STREAM_CODEC,
            BoardGameActionPayload::centerPos,
            ByteBufCodecs.VAR_INT,
            BoardGameActionPayload::action,
            BoardGameActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(BoardGameActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                BoardGameSessionManager.handleAction(player, payload.dimension(), payload.centerPos(), payload.action());
            }
        });
    }
}
