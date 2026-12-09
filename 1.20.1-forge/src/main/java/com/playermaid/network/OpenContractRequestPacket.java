package com.playermaid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * S2C packet asking the target player's client to open the cake contract confirmation screen.
 */
public record OpenContractRequestPacket(UUID masterUuid, String masterName, int timeoutSeconds) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.masterUuid);
        buf.writeUtf(this.masterName);
        buf.writeVarInt(this.timeoutSeconds);
    }

    public static OpenContractRequestPacket decode(FriendlyByteBuf buf) {
        UUID masterUuid = buf.readUUID();
        String masterName = buf.readUtf();
        int timeoutSeconds = buf.readVarInt();
        return new OpenContractRequestPacket(masterUuid, masterName, timeoutSeconds);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleOpenContractRequest(this)));
        ctx.setPacketHandled(true);
    }
}
