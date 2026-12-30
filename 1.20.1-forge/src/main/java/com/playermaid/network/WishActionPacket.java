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
 * C2S packet executing Star Wish Ema actions:
 * CREATE, REMIND, CANCEL, FULFILL, REPLY.
 * Aligned with 1.21.1 {@code WishActionPayload}.
 */
public record WishActionPacket(
        int action,
        long wishId,
        String content,
        String giftItemId,
        int giftCount,
        String replyText,
        @Nullable UUID returnFilterMaidUuid
) {

    public static final int ACTION_CREATE = 0;
    public static final int ACTION_REMIND = 1;
    public static final int ACTION_CANCEL = 2;
    public static final int ACTION_FULFILL = 3;
    public static final int ACTION_REPLY = 4;

    public WishActionPacket {
        content = content == null ? "" : content;
        giftItemId = giftItemId == null ? "" : giftItemId;
        replyText = replyText == null ? "" : replyText;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(this.action);
        buf.writeVarLong(this.wishId);
        buf.writeUtf(this.content, 256);
        buf.writeUtf(this.giftItemId, 128);
        buf.writeVarInt(this.giftCount);
        buf.writeUtf(this.replyText, 256);
        buf.writeBoolean(this.returnFilterMaidUuid != null);
        if (this.returnFilterMaidUuid != null) {
            buf.writeUUID(this.returnFilterMaidUuid);
        }
    }

    public static WishActionPacket decode(FriendlyByteBuf buf) {
        int action = buf.readVarInt();
        long wishId = buf.readVarLong();
        String content = buf.readUtf(256);
        String giftItemId = buf.readUtf(128);
        int giftCount = buf.readVarInt();
        String replyText = buf.readUtf(256);
        UUID returnFilterMaidUuid = buf.readBoolean() ? buf.readUUID() : null;
        return new WishActionPacket(action, wishId, content, giftItemId, giftCount, replyText, returnFilterMaidUuid);
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                try {
                    WishManager.handleAction(sender, this);
                } catch (Exception e) {
                    PlayerMaidMod.LOGGER.warn("[StarWish] Failed to handle WishActionPacket action={} from {}",
                            this.action, sender.getGameProfile().getName(), e);
                }
            }
        });
        ctx.setPacketHandled(true);
    }
}
