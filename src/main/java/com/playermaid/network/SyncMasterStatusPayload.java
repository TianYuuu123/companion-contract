package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Lightweight S2C payload periodically synchronizing a contracted player maid's master
 * online status, dimension, and live coordinates for the bottom HUD overlay.
 */
public record SyncMasterStatusPayload(
        boolean online,
        boolean sameDimension,
        double masterX,
        double masterY,
        double masterZ,
        ResourceLocation masterDimension
) implements CustomPacketPayload {

    public static final Type<SyncMasterStatusPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "sync_master_status"));

    public static final StreamCodec<ByteBuf, SyncMasterStatusPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL,
            SyncMasterStatusPayload::online,
            ByteBufCodecs.BOOL,
            SyncMasterStatusPayload::sameDimension,
            ByteBufCodecs.DOUBLE,
            SyncMasterStatusPayload::masterX,
            ByteBufCodecs.DOUBLE,
            SyncMasterStatusPayload::masterY,
            ByteBufCodecs.DOUBLE,
            SyncMasterStatusPayload::masterZ,
            ResourceLocation.STREAM_CODEC,
            SyncMasterStatusPayload::masterDimension,
            SyncMasterStatusPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(SyncMasterStatusPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleSyncMasterStatus(payload));
    }
}
