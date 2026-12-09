package com.playermaid.network;

import com.playermaid.relation.MaidRelationManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * C2S packet sent when a target player accepts or declines a cake contract request.
 */
public record ContractResponsePacket(UUID masterUuid, boolean accepted) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.masterUuid);
        buf.writeBoolean(this.accepted);
    }

    public static ContractResponsePacket decode(FriendlyByteBuf buf) {
        UUID masterUuid = buf.readUUID();
        boolean accepted = buf.readBoolean();
        return new ContractResponsePacket(masterUuid, accepted);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer maidPlayer = ctx.getSender();
            if (maidPlayer != null) {
                MaidRelationManager.handleContractResponse(maidPlayer, this.masterUuid, this.accepted);
            }
        });
        ctx.setPacketHandled(true);
    }
}
