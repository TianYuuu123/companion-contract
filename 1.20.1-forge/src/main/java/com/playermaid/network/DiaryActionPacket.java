package com.playermaid.network;

import com.playermaid.diary.DiaryManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * C2S packet for diary UI actions (star/unstar entry, toggle AI writing mode).
 */
public record DiaryActionPacket(UUID targetMaidUuid, int action, long entryId) {

    public static final int ACTION_TOGGLE_STAR = 1;
    public static final int ACTION_TOGGLE_AI = 2;

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.targetMaidUuid);
        buf.writeVarInt(this.action);
        buf.writeVarLong(this.entryId);
    }

    public static DiaryActionPacket decode(FriendlyByteBuf buf) {
        return new DiaryActionPacket(buf.readUUID(), buf.readVarInt(), buf.readVarLong());
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                DiaryManager.handleDiaryAction(sender, this.targetMaidUuid, this.action, this.entryId);
            }
        });
        ctx.setPacketHandled(true);
    }
}
