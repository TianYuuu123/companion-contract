package com.playermaid.network;

import com.playermaid.relation.MaidRelationManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S packet to switch between the Maid Inventory tab (0) and Maid Baubles tab (1).
 */
public record SwitchMaidTabPacket(int maidEntityId, int tabIndex) {

    public static final int TAB_BACKPACK = 0;
    public static final int TAB_BAUBLES = 1;

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(this.maidEntityId);
        buf.writeVarInt(this.tabIndex);
    }

    public static SwitchMaidTabPacket decode(FriendlyByteBuf buf) {
        int maidEntityId = buf.readVarInt();
        int tabIndex = buf.readVarInt();
        return new SwitchMaidTabPacket(maidEntityId, tabIndex);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer master = ctx.getSender();
            if (master != null) {
                MaidRelationManager.handleSwitchMaidTab(master, this.maidEntityId, this.tabIndex);
            }
        });
        ctx.setPacketHandled(true);
    }
}
