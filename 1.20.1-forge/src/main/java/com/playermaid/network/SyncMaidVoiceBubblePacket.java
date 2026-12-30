package com.playermaid.network;

import com.playermaid.capability.MaidRelationData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * S2C packet triggering an overhead chat text bubble and/or a local Touhou Little Maid
 * sound pack clip above a contracted player maid.
 * - {@code soundEventId} non-empty: plays that TLM sound event from {@code soundPackId} (empty = default pack).
 * - {@code text} non-empty and {@code durationTicks > 0}: shows/refreshes the overhead text bubble.
 */
public record SyncMaidVoiceBubblePacket(
        UUID playerUuid,
        String soundEventId,
        String soundPackId,
        Component text,
        int durationTicks
) {

    public SyncMaidVoiceBubblePacket {
        soundEventId = soundEventId == null ? "" : soundEventId;
        soundPackId = MaidRelationData.sanitizeSoundPackId(soundPackId);
        text = text == null ? Component.empty() : text;
        durationTicks = Math.max(0, durationTicks);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.playerUuid);
        buf.writeUtf(this.soundEventId, 128);
        buf.writeUtf(this.soundPackId, MaidRelationData.MAX_SOUND_PACK_ID_LENGTH);
        buf.writeComponent(this.text);
        buf.writeVarInt(this.durationTicks);
    }

    public static SyncMaidVoiceBubblePacket decode(FriendlyByteBuf buf) {
        UUID playerUuid = buf.readUUID();
        String soundEventId = buf.readUtf(128);
        String soundPackId = MaidRelationData.sanitizeSoundPackId(buf.readUtf(MaidRelationData.MAX_SOUND_PACK_ID_LENGTH));
        Component text = buf.readComponent();
        int durationTicks = buf.readVarInt();
        return new SyncMaidVoiceBubblePacket(playerUuid, soundEventId, soundPackId, text, durationTicks);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleSyncMaidVoiceBubble(this)));
        ctx.setPacketHandled(true);
    }
}
