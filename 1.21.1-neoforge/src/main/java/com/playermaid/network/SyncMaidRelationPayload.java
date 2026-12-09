package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.attachment.MaidRelationData;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * S2C payload synchronizing a player's maid relation data (by entity ID and UUID) to clients
 * so client-side hierarchy checks work across dimensions and offline intermediate masters.
 */
public record SyncMaidRelationPayload(int entityId, UUID playerUuid, MaidRelationData relation) implements CustomPacketPayload {

    public static final Type<SyncMaidRelationPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "sync_maid_relation"));

    public static final StreamCodec<ByteBuf, SyncMaidRelationPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            SyncMaidRelationPayload::entityId,
            UUIDUtil.STREAM_CODEC,
            SyncMaidRelationPayload::playerUuid,
            MaidRelationData.STREAM_CODEC,
            SyncMaidRelationPayload::relation,
            SyncMaidRelationPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(SyncMaidRelationPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleSyncMaidRelation(payload));
    }
}
