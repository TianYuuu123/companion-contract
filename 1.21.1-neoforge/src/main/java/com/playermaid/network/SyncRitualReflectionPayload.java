package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * S2C payload synchronizing an active Narcissus Water Mirror Self-Contract ritual's
 * reflection position, gaze progress (0.0 ~ 1.0), and player yaw for client rendering.
 */
public record SyncRitualReflectionPayload(
        UUID playerUuid,
        boolean active,
        double waterX,
        double waterY,
        double waterZ,
        float progress,
        float yaw
) implements CustomPacketPayload {

    public static final Type<SyncRitualReflectionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "sync_ritual_reflection"));

    public static final StreamCodec<ByteBuf, SyncRitualReflectionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                UUIDUtil.STREAM_CODEC.encode(buf, payload.playerUuid());
                ByteBufCodecs.BOOL.encode(buf, payload.active());
                ByteBufCodecs.DOUBLE.encode(buf, payload.waterX());
                ByteBufCodecs.DOUBLE.encode(buf, payload.waterY());
                ByteBufCodecs.DOUBLE.encode(buf, payload.waterZ());
                ByteBufCodecs.FLOAT.encode(buf, payload.progress());
                ByteBufCodecs.FLOAT.encode(buf, payload.yaw());
            },
            buf -> new SyncRitualReflectionPayload(
                    UUIDUtil.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.DOUBLE.decode(buf),
                    ByteBufCodecs.DOUBLE.decode(buf),
                    ByteBufCodecs.DOUBLE.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(SyncRitualReflectionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleSyncRitualReflection(payload));
    }
}
