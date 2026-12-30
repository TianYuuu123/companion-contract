package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * S2C payload triggering an overhead chat text bubble and/or a local Touhou Little Maid
 * sound pack clip above a contracted player maid.
 * - {@code soundEventId} non-empty: plays that TLM sound event from {@code soundPackId} (empty = default pack).
 * - {@code text} non-empty and {@code durationTicks > 0}: shows/refreshes the overhead text bubble.
 */
public record SyncMaidVoiceBubblePayload(
        UUID playerUuid,
        String soundEventId,
        String soundPackId,
        Component text,
        int durationTicks
) implements CustomPacketPayload {

    public static final Type<SyncMaidVoiceBubblePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "sync_maid_voice_bubble"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SyncMaidVoiceBubblePayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC,
            SyncMaidVoiceBubblePayload::playerUuid,
            ByteBufCodecs.STRING_UTF8,
            SyncMaidVoiceBubblePayload::soundEventId,
            ByteBufCodecs.STRING_UTF8,
            SyncMaidVoiceBubblePayload::soundPackId,
            ComponentSerialization.TRUSTED_STREAM_CODEC,
            SyncMaidVoiceBubblePayload::text,
            ByteBufCodecs.VAR_INT,
            SyncMaidVoiceBubblePayload::durationTicks,
            SyncMaidVoiceBubblePayload::new
    );

    public SyncMaidVoiceBubblePayload {
        soundEventId = soundEventId == null ? "" : soundEventId;
        soundPackId = soundPackId == null ? "" : soundPackId;
        text = text == null ? Component.empty() : text;
        durationTicks = Math.max(0, durationTicks);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(SyncMaidVoiceBubblePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleSyncMaidVoiceBubble(payload));
    }
}
