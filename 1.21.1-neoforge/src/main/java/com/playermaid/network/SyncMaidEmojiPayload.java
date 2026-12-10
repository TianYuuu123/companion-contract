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
 * S2C payload broadcasting a player maid's overhead Touhou Little Maid emoji bubble to nearby clients.
 */
public record SyncMaidEmojiPayload(
        UUID playerUuid,
        ResourceLocation emojiTexture,
        int durationTicks
) implements CustomPacketPayload {

    public static final Type<SyncMaidEmojiPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "sync_maid_emoji"));

    public static final StreamCodec<ByteBuf, SyncMaidEmojiPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC,
            SyncMaidEmojiPayload::playerUuid,
            ResourceLocation.STREAM_CODEC,
            SyncMaidEmojiPayload::emojiTexture,
            ByteBufCodecs.VAR_INT,
            SyncMaidEmojiPayload::durationTicks,
            SyncMaidEmojiPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(SyncMaidEmojiPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleSyncMaidEmoji(payload));
    }
}
