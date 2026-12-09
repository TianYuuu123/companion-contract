package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.game.BoardGameStatus;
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
 * S2C payload carrying full synchronized state for Gomoku, Chinese Chess, or Western Chess.
 */
public record SyncBoardGamePayload(
        ResourceLocation dimension,
        BlockPos centerPos,
        BoardGameType gameType,
        UUID firstPlayerUuid,
        String firstPlayerName,
        UUID secondPlayerUuid,
        String secondPlayerName,
        boolean firstPlayerTurn,
        BoardGameStatus status,
        boolean inCheck,
        int lastFrom,
        int lastTo,
        String boardState,
        boolean openScreen
) implements CustomPacketPayload {

    public static final Type<SyncBoardGamePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "sync_board_game"));

    public static final StreamCodec<ByteBuf, SyncBoardGamePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public SyncBoardGamePayload decode(ByteBuf buf) {
            ResourceLocation dim = ResourceLocation.STREAM_CODEC.decode(buf);
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            BoardGameType type = BoardGameType.STREAM_CODEC.decode(buf);
            UUID firstUuid = UUIDUtil.STREAM_CODEC.decode(buf);
            String firstName = ByteBufCodecs.STRING_UTF8.decode(buf);
            UUID secondUuid = UUIDUtil.STREAM_CODEC.decode(buf);
            String secondName = ByteBufCodecs.STRING_UTF8.decode(buf);
            boolean firstTurn = ByteBufCodecs.BOOL.decode(buf);
            BoardGameStatus status = BoardGameStatus.STREAM_CODEC.decode(buf);
            boolean inCheck = ByteBufCodecs.BOOL.decode(buf);
            int lastFrom = ByteBufCodecs.VAR_INT.decode(buf);
            int lastTo = ByteBufCodecs.VAR_INT.decode(buf);
            String boardState = ByteBufCodecs.STRING_UTF8.decode(buf);
            boolean openScreen = ByteBufCodecs.BOOL.decode(buf);
            return new SyncBoardGamePayload(
                    dim, pos, type, firstUuid, firstName, secondUuid, secondName,
                    firstTurn, status, inCheck, lastFrom, lastTo, boardState, openScreen
            );
        }

        @Override
        public void encode(ByteBuf buf, SyncBoardGamePayload p) {
            ResourceLocation.STREAM_CODEC.encode(buf, p.dimension());
            BlockPos.STREAM_CODEC.encode(buf, p.centerPos());
            BoardGameType.STREAM_CODEC.encode(buf, p.gameType());
            UUIDUtil.STREAM_CODEC.encode(buf, p.firstPlayerUuid());
            ByteBufCodecs.STRING_UTF8.encode(buf, p.firstPlayerName());
            UUIDUtil.STREAM_CODEC.encode(buf, p.secondPlayerUuid());
            ByteBufCodecs.STRING_UTF8.encode(buf, p.secondPlayerName());
            ByteBufCodecs.BOOL.encode(buf, p.firstPlayerTurn());
            BoardGameStatus.STREAM_CODEC.encode(buf, p.status());
            ByteBufCodecs.BOOL.encode(buf, p.inCheck());
            ByteBufCodecs.VAR_INT.encode(buf, p.lastFrom());
            ByteBufCodecs.VAR_INT.encode(buf, p.lastTo());
            ByteBufCodecs.STRING_UTF8.encode(buf, p.boardState());
            ByteBufCodecs.BOOL.encode(buf, p.openScreen());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(SyncBoardGamePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleSyncBoardGame(payload));
    }
}
