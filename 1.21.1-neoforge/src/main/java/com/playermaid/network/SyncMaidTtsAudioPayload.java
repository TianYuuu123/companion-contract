package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * S2C payload delivering synthesized TTS audio bytes (from Touhou Little Maid online TTS sites)
 * or client-side System TTS parameters to players within 48 blocks of the speaking player maid.
 */
public record SyncMaidTtsAudioPayload(
        UUID playerUuid,
        byte[] audioBytes,
        String systemTtsSiteId,
        String systemTtsText,
        String systemTtsModel,
        String systemTtsLang
) implements CustomPacketPayload {

    public static final int MAX_AUDIO_BYTES = 2 * 1024 * 1024;

    public static final Type<SyncMaidTtsAudioPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "sync_maid_tts_audio"));

    public static final StreamCodec<FriendlyByteBuf, SyncMaidTtsAudioPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                UUIDUtil.STREAM_CODEC.encode(buf, payload.playerUuid());
                byte[] bytes = payload.audioBytes() == null ? new byte[0] : payload.audioBytes();
                buf.writeByteArray(bytes);
                buf.writeUtf(payload.systemTtsSiteId() == null ? "" : payload.systemTtsSiteId(), 64);
                buf.writeUtf(payload.systemTtsText() == null ? "" : payload.systemTtsText(), 512);
                buf.writeUtf(payload.systemTtsModel() == null ? "" : payload.systemTtsModel(), 128);
                buf.writeUtf(payload.systemTtsLang() == null ? "" : payload.systemTtsLang(), 32);
            },
            buf -> new SyncMaidTtsAudioPayload(
                    UUIDUtil.STREAM_CODEC.decode(buf),
                    buf.readByteArray(MAX_AUDIO_BYTES),
                    buf.readUtf(64),
                    buf.readUtf(512),
                    buf.readUtf(128),
                    buf.readUtf(32)
            )
    );

    public SyncMaidTtsAudioPayload {
        audioBytes = audioBytes == null ? new byte[0] : audioBytes;
        systemTtsSiteId = systemTtsSiteId == null ? "" : systemTtsSiteId;
        systemTtsText = systemTtsText == null ? "" : systemTtsText;
        systemTtsModel = systemTtsModel == null ? "" : systemTtsModel;
        systemTtsLang = systemTtsLang == null ? "" : systemTtsLang;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(SyncMaidTtsAudioPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleSyncMaidTtsAudio(payload));
    }
}
