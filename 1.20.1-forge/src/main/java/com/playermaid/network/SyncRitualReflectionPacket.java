package com.playermaid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * S2C packet synchronizing an active Narcissus Water Mirror Self-Contract ritual's
 * reflection position, gaze progress (0.0 ~ 1.0), and player yaw for client rendering.
 */
public record SyncRitualReflectionPacket(
        UUID playerUuid,
        boolean active,
        double waterX,
        double waterY,
        double waterZ,
        float progress,
        float yaw
) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.playerUuid);
        buf.writeBoolean(this.active);
        buf.writeDouble(this.waterX);
        buf.writeDouble(this.waterY);
        buf.writeDouble(this.waterZ);
        buf.writeFloat(this.progress);
        buf.writeFloat(this.yaw);
    }

    public static SyncRitualReflectionPacket decode(FriendlyByteBuf buf) {
        UUID playerUuid = buf.readUUID();
        boolean active = buf.readBoolean();
        double waterX = buf.readDouble();
        double waterY = buf.readDouble();
        double waterZ = buf.readDouble();
        float progress = buf.readFloat();
        float yaw = buf.readFloat();
        return new SyncRitualReflectionPacket(playerUuid, active, waterX, waterY, waterZ, progress, yaw);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleSyncRitualReflection(this)));
        ctx.setPacketHandled(true);
    }
}
