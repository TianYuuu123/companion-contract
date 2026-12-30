package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.data.PlayerMaidWishSavedData.ActiveWish;
import com.playermaid.data.PlayerMaidWishSavedData.WishMemory;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * S2C payload opening or live-refreshing the Star Wish Ema screen with active wishes,
 * fulfilled memories, server overworld gameTime, and current config parameters.
 */
public record OpenWishScreenPayload(
        int viewMode,
        boolean canSwitchToMaster,
        boolean canSwitchToMaid,
        String headerTargetName,
        @Nullable UUID filterMaidUuid,
        long serverGameTime,
        int expireMinutes,
        boolean expirePenaltyEnabled,
        List<ActiveWish> activeWishes,
        List<WishMemory> memories,
        String feedbackMessage
) implements CustomPacketPayload {

    public static final Type<OpenWishScreenPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "open_wish_screen"));

    public static final StreamCodec<FriendlyByteBuf, OpenWishScreenPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.viewMode());
                buf.writeBoolean(payload.canSwitchToMaster());
                buf.writeBoolean(payload.canSwitchToMaid());
                buf.writeUtf(payload.headerTargetName() == null ? "" : payload.headerTargetName(), 64);
                buf.writeBoolean(payload.filterMaidUuid() != null);
                if (payload.filterMaidUuid() != null) {
                    UUIDUtil.STREAM_CODEC.encode(buf, payload.filterMaidUuid());
                }
                buf.writeVarLong(payload.serverGameTime());
                buf.writeVarInt(payload.expireMinutes());
                buf.writeBoolean(payload.expirePenaltyEnabled());

                buf.writeVarInt(payload.activeWishes().size());
                for (ActiveWish w : payload.activeWishes()) {
                    UUIDUtil.STREAM_CODEC.encode(buf, w.wishId());
                    UUIDUtil.STREAM_CODEC.encode(buf, w.maidUuid());
                    buf.writeUtf(w.maidName(), 64);
                    UUIDUtil.STREAM_CODEC.encode(buf, w.masterUuid());
                    buf.writeBoolean(w.selfContract());
                    buf.writeUtf(w.content(), 256);
                    buf.writeUtf(w.giftItemId(), 128);
                    buf.writeVarInt(w.giftCount());
                    buf.writeVarLong(w.createdGameTime());
                    buf.writeVarLong(w.expireGameTime());
                    buf.writeLong(w.lastRemindGameTime());
                    buf.writeUtf(w.lastMasterReply(), 256);
                    buf.writeBoolean(w.pendingOfflineRemind());
                }

                buf.writeVarInt(payload.memories().size());
                for (WishMemory m : payload.memories()) {
                    buf.writeUtf(m.content(), 256);
                    buf.writeUtf(m.giftItemId(), 128);
                    buf.writeVarInt(m.giftCount());
                    buf.writeUtf(m.masterName(), 64);
                    buf.writeUtf(m.masterReply(), 256);
                    buf.writeVarLong(m.fulfilledGameTime());
                    buf.writeBoolean(m.selfContract());
                }

                buf.writeUtf(payload.feedbackMessage() == null ? "" : payload.feedbackMessage(), 512);
            },
            buf -> {
                int viewMode = buf.readVarInt();
                boolean canSwitchToMaster = buf.readBoolean();
                boolean canSwitchToMaid = buf.readBoolean();
                String headerTargetName = buf.readUtf(64);
                UUID filterMaidUuid = buf.readBoolean() ? UUIDUtil.STREAM_CODEC.decode(buf) : null;
                long serverGameTime = buf.readVarLong();
                int expireMinutes = buf.readVarInt();
                boolean expirePenaltyEnabled = buf.readBoolean();

                int activeCount = buf.readVarInt();
                List<ActiveWish> activeWishes = new ArrayList<>(Math.min(activeCount, 128));
                for (int i = 0; i < activeCount; i++) {
                    activeWishes.add(new ActiveWish(
                            UUIDUtil.STREAM_CODEC.decode(buf),
                            UUIDUtil.STREAM_CODEC.decode(buf),
                            buf.readUtf(64),
                            UUIDUtil.STREAM_CODEC.decode(buf),
                            buf.readBoolean(),
                            buf.readUtf(256),
                            buf.readUtf(128),
                            buf.readVarInt(),
                            buf.readVarLong(),
                            buf.readVarLong(),
                            buf.readLong(),
                            buf.readUtf(256),
                            buf.readBoolean()
                    ));
                }

                int memCount = buf.readVarInt();
                List<WishMemory> memories = new ArrayList<>(Math.min(memCount, 64));
                for (int i = 0; i < memCount; i++) {
                    memories.add(new WishMemory(
                            buf.readUtf(256),
                            buf.readUtf(128),
                            buf.readVarInt(),
                            buf.readUtf(64),
                            buf.readUtf(256),
                            buf.readVarLong(),
                            buf.readBoolean()
                    ));
                }

                String feedbackMessage = buf.readUtf(512);
                return new OpenWishScreenPayload(
                        viewMode,
                        canSwitchToMaster,
                        canSwitchToMaid,
                        headerTargetName,
                        filterMaidUuid,
                        serverGameTime,
                        expireMinutes,
                        expirePenaltyEnabled,
                        activeWishes,
                        memories,
                        feedbackMessage
                );
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(OpenWishScreenPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleOpenWishScreen(payload));
    }
}
