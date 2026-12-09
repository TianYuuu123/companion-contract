package com.playermaid.network;

import com.playermaid.capability.MaidRelationData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * S2C packet synchronizing a player's maid relation data (by entity ID and UUID) to clients
 * so client-side hierarchy checks work across dimensions and offline intermediate masters.
 */
public record SyncMaidRelationPacket(int entityId, UUID playerUuid, MaidRelationData relation) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeUUID(this.playerUuid);
        this.relation.writeToBuf(buf);
    }

    public static SyncMaidRelationPacket decode(FriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        UUID playerUuid = buf.readUUID();
        MaidRelationData relation = MaidRelationData.readFromBuf(buf);
        return new SyncMaidRelationPacket(entityId, playerUuid, relation);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleSyncMaidRelation(this)));
        ctx.setPacketHandled(true);
    }
}
