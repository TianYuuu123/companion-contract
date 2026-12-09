package com.playermaid.network;

import com.playermaid.relation.MaidRelationManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * C2S packet sent from Maid Roster when the master clicks the Ender Pocket remote backpack button
 * for an online owned player maid.
 */
public record OpenRemoteMaidInventoryPacket(UUID maidUuid) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.maidUuid);
    }

    public static OpenRemoteMaidInventoryPacket decode(FriendlyByteBuf buf) {
        return new OpenRemoteMaidInventoryPacket(buf.readUUID());
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer master = ctx.getSender();
            if (master != null) {
                MaidRelationManager.handleOpenRemoteMaidInventory(master, this.maidUuid);
            }
        });
        ctx.setPacketHandled(true);
    }
}
