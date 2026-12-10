package com.playermaid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * S2C packet broadcasting a muted player maid's overhead emoji bubble to nearby players.
 */
public record SyncMaidEmojiPacket(
        UUID playerUuid,
        ResourceLocation emojiTexture,
        int durationTicks
) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.playerUuid);
        buf.writeResourceLocation(this.emojiTexture);
        buf.writeVarInt(this.durationTicks);
    }

    public static SyncMaidEmojiPacket decode(FriendlyByteBuf buf) {
        UUID playerUuid = buf.readUUID();
        ResourceLocation emojiTexture = buf.readResourceLocation();
        int durationTicks = buf.readVarInt();
        return new SyncMaidEmojiPacket(playerUuid, emojiTexture, durationTicks);
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleSyncMaidEmoji(this)
        ));
        ctx.setPacketHandled(true);
    }
}
