package com.playermaid.network;

import com.playermaid.diary.DiaryManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * C2S packet requesting to open a player maid's Teatime Diary book UI.
 */
public record RequestOpenDiaryPacket(UUID targetMaidUuid, boolean peekMode) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.targetMaidUuid);
        buf.writeBoolean(this.peekMode);
    }

    public static RequestOpenDiaryPacket decode(FriendlyByteBuf buf) {
        return new RequestOpenDiaryPacket(buf.readUUID(), buf.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                DiaryManager.openDiaryForViewer(sender, this.targetMaidUuid, this.peekMode);
            }
        });
        ctx.setPacketHandled(true);
    }
}
