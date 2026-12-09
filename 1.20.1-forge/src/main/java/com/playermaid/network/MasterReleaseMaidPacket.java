package com.playermaid.network;

import com.playermaid.relation.MaidRelationManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * C2S packet sent when a master clicks the inline Release button on any maid row in the Maid Roster book.
 */
public record MasterReleaseMaidPacket(UUID maidUuid, boolean isPlayerMaid) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.maidUuid);
        buf.writeBoolean(this.isPlayerMaid);
    }

    public static MasterReleaseMaidPacket decode(FriendlyByteBuf buf) {
        UUID maidUuid = buf.readUUID();
        boolean isPlayerMaid = buf.readBoolean();
        return new MasterReleaseMaidPacket(maidUuid, isPlayerMaid);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer master = ctx.getSender();
            if (master != null) {
                MaidRelationManager.handleMasterReleaseMaid(master, this.maidUuid, this.isPlayerMaid);
            }
        });
        ctx.setPacketHandled(true);
    }
}
