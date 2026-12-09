package com.playermaid.network;

import com.playermaid.game.BoardGameStatus;
import com.playermaid.game.BoardGameType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * S2C packet carrying full synchronized state for Gomoku, Chinese Chess, or Western Chess.
 */
public record SyncBoardGamePacket(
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
) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeResourceLocation(this.dimension);
        buf.writeBlockPos(this.centerPos);
        this.gameType.writeToBuf(buf);
        buf.writeUUID(this.firstPlayerUuid);
        buf.writeUtf(this.firstPlayerName);
        buf.writeUUID(this.secondPlayerUuid);
        buf.writeUtf(this.secondPlayerName);
        buf.writeBoolean(this.firstPlayerTurn);
        this.status.writeToBuf(buf);
        buf.writeBoolean(this.inCheck);
        buf.writeVarInt(this.lastFrom);
        buf.writeVarInt(this.lastTo);
        buf.writeUtf(this.boardState);
        buf.writeBoolean(this.openScreen);
    }

    public static SyncBoardGamePacket decode(FriendlyByteBuf buf) {
        ResourceLocation dim = buf.readResourceLocation();
        BlockPos pos = buf.readBlockPos();
        BoardGameType type = BoardGameType.readFromBuf(buf);
        UUID firstUuid = buf.readUUID();
        String firstName = buf.readUtf();
        UUID secondUuid = buf.readUUID();
        String secondName = buf.readUtf();
        boolean firstTurn = buf.readBoolean();
        BoardGameStatus status = BoardGameStatus.readFromBuf(buf);
        boolean inCheck = buf.readBoolean();
        int lastFrom = buf.readVarInt();
        int lastTo = buf.readVarInt();
        String boardState = buf.readUtf();
        boolean openScreen = buf.readBoolean();
        return new SyncBoardGamePacket(
                dim, pos, type, firstUuid, firstName, secondUuid, secondName,
                firstTurn, status, inCheck, lastFrom, lastTo, boardState, openScreen
        );
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleSyncBoardGame(this)));
        ctx.setPacketHandled(true);
    }
}
