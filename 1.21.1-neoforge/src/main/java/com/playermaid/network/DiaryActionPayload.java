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
 * C2S payload for diary UI actions (star/unstar entry, toggle AI writing mode).
 */
public record DiaryActionPayload(UUID targetMaidUuid, int action, long entryId) implements CustomPacketPayload {

    public static final int ACTION_TOGGLE_STAR = 1;
    public static final int ACTION_TOGGLE_AI = 2;

    public static final Type<DiaryActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "diary_action"));

    public static final StreamCodec<ByteBuf, DiaryActionPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC,
            DiaryActionPayload::targetMaidUuid,
            ByteBufCodecs.VAR_INT,
            DiaryActionPayload::action,
            ByteBufCodecs.VAR_LONG,
            DiaryActionPayload::entryId,
            DiaryActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(DiaryActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sender) {
                DiaryManager.handleDiaryAction(sender, payload.targetMaidUuid(), payload.action(), payload.entryId());
            }
        });
    }
}
