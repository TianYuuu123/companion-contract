package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.wish.WishManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * C2S packet requesting to open or switch view of the Star Wish Ema screen.
 * Aligned with 1.21.1 {@code RequestOpenWishPayload}.
 */
public record RequestOpenWishPacket(
        @Nullable UUID targetMaidUuid,
        boolean masterView
) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(this.masterView);
        buf.writeBoolean(this.targetMaidUuid != null);
        if (this.targetMaidUuid != null) {
            buf.writeUUID(this.targetMaidUuid);
        }
    }

    public static RequestOpenWishPacket decode(FriendlyByteBuf buf) {
        boolean masterView = buf.readBoolean();
        UUID targetMaidUuid = buf.readBoolean() ? buf.readUUID() : null;
        return new RequestOpenWishPacket(targetMaidUuid, masterView);
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                try {
                    WishManager.handleOpenRequest(sender, this.targetMaidUuid, this.masterView);
                } catch (Exception e) {
                    PlayerMaidMod.LOGGER.warn("[StarWish] Failed to handle RequestOpenWishPacket from {}",
                            sender.getGameProfile().getName(), e);
                }
            }
        });
        ctx.setPacketHandled(true);
    }
}
