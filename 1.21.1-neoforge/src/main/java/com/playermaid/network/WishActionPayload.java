package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.wish.WishManager;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * C2S payload dispatching wish actions (create, remind, cancel, fulfill, reply).
 */
public record WishActionPayload(
        int action,
        UUID wishId,
        String content,
        String giftItemId,
        int giftCount,
        String replyText,
        @Nullable UUID returnFilterMaidUuid
) implements CustomPacketPayload {

    public static final int ACTION_CREATE = 0;
    public static final int ACTION_REMIND = 1;
    public static final int ACTION_CANCEL = 2;
    public static final int ACTION_FULFILL = 3;
    public static final int ACTION_REPLY = 4;

    public static final UUID ZERO_UUID = new UUID(0L, 0L);

    public static final Type<WishActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "wish_action"));

    public static final StreamCodec<FriendlyByteBuf, WishActionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.action());
                UUIDUtil.STREAM_CODEC.encode(buf, payload.wishId() == null ? ZERO_UUID : payload.wishId());
                buf.writeUtf(payload.content() == null ? "" : payload.content(), 256);
                buf.writeUtf(payload.giftItemId() == null ? "" : payload.giftItemId(), 128);
                buf.writeVarInt(payload.giftCount());
                buf.writeUtf(payload.replyText() == null ? "" : payload.replyText(), 256);
                buf.writeBoolean(payload.returnFilterMaidUuid() != null);
                if (payload.returnFilterMaidUuid() != null) {
                    UUIDUtil.STREAM_CODEC.encode(buf, payload.returnFilterMaidUuid());
                }
            },
            buf -> {
                int action = buf.readVarInt();
                UUID wishId = UUIDUtil.STREAM_CODEC.decode(buf);
                String content = buf.readUtf(256);
                String giftItemId = buf.readUtf(128);
                int giftCount = buf.readVarInt();
                String replyText = buf.readUtf(256);
                UUID returnFilter = buf.readBoolean() ? UUIDUtil.STREAM_CODEC.decode(buf) : null;
                return new WishActionPayload(action, wishId, content, giftItemId, giftCount, replyText, returnFilter);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(WishActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer) {
                WishManager.handleAction(serverPlayer, payload);
            }
        });
    }
}
