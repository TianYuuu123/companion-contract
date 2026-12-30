package com.playermaid.network;

import com.playermaid.relation.MaidRelationManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * C2S packet toggling bidirectional Master-Maid friendly fire protection for a player maid.
 */
public record UpdateMaidFriendlyFirePacket(
        UUID maidUuid,
        boolean friendlyFireProtected
) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.maidUuid);
        buf.writeBoolean(this.friendlyFireProtected);
    }

    public static UpdateMaidFriendlyFirePacket decode(FriendlyByteBuf buf) {
        return new UpdateMaidFriendlyFirePacket(buf.readUUID(), buf.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                MaidRelationManager.handleUpdateMaidFriendlyFire(sender, this.maidUuid, this.friendlyFireProtected);
            }
        });
        ctx.setPacketHandled(true);
    }
}
