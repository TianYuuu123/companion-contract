package com.playermaid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Lightweight S2C packet periodically synchronizing a contracted player maid's master
 * online status, dimension, coordinates, recent 2-minute death count, and Dream Cat Crystal
 * revival status for the bottom HUD overlay.
 */
public record SyncMasterStatusPacket(
        boolean online,
        boolean sameDimension,
        double masterX,
        double masterY,
        double masterZ,
        ResourceLocation masterDimension,
        int recentDeathCount,
        boolean hasDreamCatCrystal,
        int reviveChancePercent,
        int reviveInvulnSeconds,
        int reviveRecoverSeconds,
        boolean muted
) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(this.online);
        buf.writeBoolean(this.sameDimension);
        buf.writeDouble(this.masterX);
        buf.writeDouble(this.masterY);
        buf.writeDouble(this.masterZ);
        buf.writeResourceLocation(this.masterDimension);
        buf.writeVarInt(this.recentDeathCount);
        buf.writeBoolean(this.hasDreamCatCrystal);
        buf.writeVarInt(this.reviveChancePercent);
        buf.writeVarInt(this.reviveInvulnSeconds);
        buf.writeVarInt(this.reviveRecoverSeconds);
        buf.writeBoolean(this.muted);
    }

    public static SyncMasterStatusPacket decode(FriendlyByteBuf buf) {
        boolean online = buf.readBoolean();
        boolean sameDimension = buf.readBoolean();
        double masterX = buf.readDouble();
        double masterY = buf.readDouble();
        double masterZ = buf.readDouble();
        ResourceLocation masterDimension = buf.readResourceLocation();
        int recentDeathCount = buf.readVarInt();
        boolean hasDreamCatCrystal = buf.readBoolean();
        int reviveChancePercent = buf.readVarInt();
        int reviveInvulnSeconds = buf.readVarInt();
        int reviveRecoverSeconds = buf.readVarInt();
        boolean muted = buf.readBoolean();
        return new SyncMasterStatusPacket(
                online, sameDimension, masterX, masterY, masterZ, masterDimension,
                recentDeathCount, hasDreamCatCrystal, reviveChancePercent, reviveInvulnSeconds, reviveRecoverSeconds,
                muted
        );
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleSyncMasterStatus(this)));
        ctx.setPacketHandled(true);
    }
}
