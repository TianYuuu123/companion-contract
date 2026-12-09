package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.game.BoardGameType;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * S2C payload opening a 30-second board game invitation dialog on the player maid's client.
 */
public record OpenBoardGameInvitePayload(
        ResourceLocation dimension,
        BlockPos centerPos,
        BoardGameType gameType,
        UUID hostUuid,
        String hostName,
        int timeoutSeconds
) implements CustomPacketPayload {

    public static final Type<OpenBoardGameInvitePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "open_board_game_invite"));

    public static final StreamCodec<ByteBuf, OpenBoardGameInvitePayload> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            OpenBoardGameInvitePayload::dimension,
            BlockPos.STREAM_CODEC,
            OpenBoardGameInvitePayload::centerPos,
            BoardGameType.STREAM_CODEC,
            OpenBoardGameInvitePayload::gameType,
            UUIDUtil.STREAM_CODEC,
            OpenBoardGameInvitePayload::hostUuid,
            ByteBufCodecs.STRING_UTF8,
            OpenBoardGameInvitePayload::hostName,
            ByteBufCodecs.VAR_INT,
            OpenBoardGameInvitePayload::timeoutSeconds,
            OpenBoardGameInvitePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(OpenBoardGameInvitePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleOpenBoardGameInvite(payload));
    }
}
