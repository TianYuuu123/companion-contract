package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.diary.DiaryManager;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * C2S payload requesting to open a player maid's Teatime Diary book UI.
 */
public record RequestOpenDiaryPayload(UUID targetMaidUuid, boolean peekMode) implements CustomPacketPayload {

    public static final Type<RequestOpenDiaryPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "request_open_diary"));

    public static final StreamCodec<ByteBuf, RequestOpenDiaryPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC,
            RequestOpenDiaryPayload::targetMaidUuid,
            ByteBufCodecs.BOOL,
            RequestOpenDiaryPayload::peekMode,
            RequestOpenDiaryPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(RequestOpenDiaryPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sender) {
                DiaryManager.openDiaryForViewer(sender, payload.targetMaidUuid(), payload.peekMode());
            }
        });
    }
}
