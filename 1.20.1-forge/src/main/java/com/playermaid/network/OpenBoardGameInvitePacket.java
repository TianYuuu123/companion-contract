package com.playermaid.network;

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
 * S2C packet opening a 30-second board game invitation dialog on the player maid's client.
 */
public record OpenBoardGameInvitePacket(
        ResourceLocation dimension,
        BlockPos centerPos,
        BoardGameType gameType,
        UUID hostUuid,
        String hostName,
        int timeoutSeconds
) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeResourceLocation(this.dimension);
        buf.writeBlockPos(this.centerPos);
        this.gameType.writeToBuf(buf);
        buf.writeUUID(this.hostUuid);
        buf.writeUtf(this.hostName);
        buf.writeVarInt(this.timeoutSeconds);
    }

    public static OpenBoardGameInvitePacket decode(FriendlyByteBuf buf) {
        ResourceLocation dimension = buf.readResourceLocation();
        BlockPos centerPos = buf.readBlockPos();
        BoardGameType gameType = BoardGameType.readFromBuf(buf);
        UUID hostUuid = buf.readUUID();
        String hostName = buf.readUtf();
        int timeoutSeconds = buf.readVarInt();
        return new OpenBoardGameInvitePacket(dimension, centerPos, gameType, hostUuid, hostName, timeoutSeconds);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleOpenBoardGameInvite(this)));
        ctx.setPacketHandled(true);
    }
}
