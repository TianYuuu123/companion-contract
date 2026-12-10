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
 * online status, dimension, coordinates, recent 2-minute death count, and Dream Cat Crystal
 * revival status for the bottom HUD overlay.
 */
public record SyncMasterStatusPayload(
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
) implements CustomPacketPayload {

    public static final Type<SyncMasterStatusPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "sync_master_status"));

    public static final StreamCodec<ByteBuf, SyncMasterStatusPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                ByteBufCodecs.BOOL.encode(buf, payload.online());
                ByteBufCodecs.BOOL.encode(buf, payload.sameDimension());
                ByteBufCodecs.DOUBLE.encode(buf, payload.masterX());
                ByteBufCodecs.DOUBLE.encode(buf, payload.masterY());
                ByteBufCodecs.DOUBLE.encode(buf, payload.masterZ());
                ResourceLocation.STREAM_CODEC.encode(buf, payload.masterDimension());
                ByteBufCodecs.VAR_INT.encode(buf, payload.recentDeathCount());
                ByteBufCodecs.BOOL.encode(buf, payload.hasDreamCatCrystal());
                ByteBufCodecs.VAR_INT.encode(buf, payload.reviveChancePercent());
                ByteBufCodecs.VAR_INT.encode(buf, payload.reviveInvulnSeconds());
                ByteBufCodecs.VAR_INT.encode(buf, payload.reviveRecoverSeconds());
                ByteBufCodecs.BOOL.encode(buf, payload.muted());
            },
            buf -> new SyncMasterStatusPayload(
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.DOUBLE.decode(buf),
                    ByteBufCodecs.DOUBLE.decode(buf),
                    ByteBufCodecs.DOUBLE.decode(buf),
                    ResourceLocation.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(SyncMasterStatusPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleSyncMasterStatus(payload));
    }
}
