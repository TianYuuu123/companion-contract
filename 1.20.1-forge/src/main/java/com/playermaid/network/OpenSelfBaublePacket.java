package com.playermaid.network;

import com.playermaid.relation.MaidRelationManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S packet sent when a player maid presses the hotkey (default C) to open their own bauble screen.
 */
public final class OpenSelfBaublePacket {

    public static final OpenSelfBaublePacket INSTANCE = new OpenSelfBaublePacket();

    private OpenSelfBaublePacket() {
    }

    public void encode(FriendlyByteBuf buf) {
        // No payload fields
    }

    public static OpenSelfBaublePacket decode(FriendlyByteBuf buf) {
        return INSTANCE;
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null) {
                MaidRelationManager.handleOpenSelfBaubles(player);
            }
        });
        ctx.setPacketHandled(true);
    }
}
