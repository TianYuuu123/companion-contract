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
 * C2S payload answering a board game invitation.
 */
public record BoardGameInviteResponsePayload(
        ResourceLocation dimension,
        BlockPos centerPos,
        boolean accepted
) implements CustomPacketPayload {

    public static final Type<BoardGameInviteResponsePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "board_game_invite_response"));

    public static final StreamCodec<ByteBuf, BoardGameInviteResponsePayload> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            BoardGameInviteResponsePayload::dimension,
            BlockPos.STREAM_CODEC,
            BoardGameInviteResponsePayload::centerPos,
            ByteBufCodecs.BOOL,
            BoardGameInviteResponsePayload::accepted,
            BoardGameInviteResponsePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(BoardGameInviteResponsePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer maid) {
                BoardGameSessionManager.handleInviteResponse(maid, payload.dimension(), payload.centerPos(), payload.accepted());
            }
        });
    }
}
