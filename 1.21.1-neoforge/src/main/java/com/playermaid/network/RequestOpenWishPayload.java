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
 * C2S payload requesting to open (or switch perspective in) the Star Wish Ema screen.
 */
public record RequestOpenWishPayload(
        @Nullable UUID targetMaidUuid,
        boolean masterView
) implements CustomPacketPayload {

    public static final Type<RequestOpenWishPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "request_open_wish"));

    public static final StreamCodec<FriendlyByteBuf, RequestOpenWishPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeBoolean(payload.targetMaidUuid() != null);
                if (payload.targetMaidUuid() != null) {
                    UUIDUtil.STREAM_CODEC.encode(buf, payload.targetMaidUuid());
                }
                buf.writeBoolean(payload.masterView());
            },
            buf -> {
                UUID target = buf.readBoolean() ? UUIDUtil.STREAM_CODEC.decode(buf) : null;
                boolean masterView = buf.readBoolean();
                return new RequestOpenWishPayload(target, masterView);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(RequestOpenWishPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer) {
                WishManager.handleOpenRequest(serverPlayer, payload.targetMaidUuid(), payload.masterView());
            }
        });
    }
}
