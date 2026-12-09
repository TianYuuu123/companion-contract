package com.playermaid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Lightweight S2C packet synchronizing MaidSpell visual/movement bauble states
 * (Transmog Necklace halo style + Floating/Molten Fox Leaf fluid-walk flags) for a player.
 * Contains zero references to Touhou Little Maid: Spell classes.
 */
public record SyncMaidSpellStatePacket(
        int entityId,
        int haloStyle,
        boolean waterWalk,
        boolean lavaWalk
) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeVarInt(this.haloStyle);
        buf.writeBoolean(this.waterWalk);
        buf.writeBoolean(this.lavaWalk);
    }

    public static SyncMaidSpellStatePacket decode(FriendlyByteBuf buf) {
        return new SyncMaidSpellStatePacket(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readBoolean()
        );
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleSyncMaidSpellState(this)
        ));
        ctx.setPacketHandled(true);
    }
}
