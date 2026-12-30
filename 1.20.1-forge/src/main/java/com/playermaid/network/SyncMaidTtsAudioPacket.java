package com.playermaid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * S2C packet delivering synthesized TTS audio bytes (from Touhou Little Maid online TTS sites)
 * or client-side System TTS parameters to players within 48 blocks of the speaking player maid.
 */
public record SyncMaidTtsAudioPacket(
        UUID playerUuid,
        byte[] audioBytes,
        String systemTtsSiteId,
        String systemTtsText,
        String systemTtsModel,
        String systemTtsLang
) {

    public static final int MAX_AUDIO_BYTES = 2 * 1024 * 1024;

    public SyncMaidTtsAudioPacket {
        audioBytes = audioBytes == null ? new byte[0] : audioBytes;
        systemTtsSiteId = systemTtsSiteId == null ? "" : systemTtsSiteId;
        systemTtsText = systemTtsText == null ? "" : systemTtsText;
        systemTtsModel = systemTtsModel == null ? "" : systemTtsModel;
        systemTtsLang = systemTtsLang == null ? "" : systemTtsLang;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.playerUuid);
        buf.writeByteArray(this.audioBytes);
        buf.writeUtf(this.systemTtsSiteId, 64);
        buf.writeUtf(this.systemTtsText, 512);
        buf.writeUtf(this.systemTtsModel, 128);
        buf.writeUtf(this.systemTtsLang, 32);
    }

    public static SyncMaidTtsAudioPacket decode(FriendlyByteBuf buf) {
        UUID playerUuid = buf.readUUID();
        byte[] audioBytes = buf.readByteArray(MAX_AUDIO_BYTES);
        String systemTtsSiteId = buf.readUtf(64);
        String systemTtsText = buf.readUtf(512);
        String systemTtsModel = buf.readUtf(128);
        String systemTtsLang = buf.readUtf(32);
        return new SyncMaidTtsAudioPacket(
                playerUuid,
                audioBytes,
                systemTtsSiteId,
                systemTtsText,
                systemTtsModel,
                systemTtsLang
        );
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleSyncMaidTtsAudio(this)));
        ctx.setPacketHandled(true);
    }
}
