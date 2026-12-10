package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.attachment.MaidRangeMode;
import com.playermaid.relation.MaidRelationManager;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * C2S payload sent from MaidRosterScreen to update an owned player maid's activity range configuration.
 */
public record UpdateMaidRangePayload(
        UUID maidUuid,
        MaidRangeMode rangeMode,
        int rangeRadius,
        BlockPos anchorPos,
        ResourceLocation anchorDimension,
        String chatSuffix
) implements CustomPacketPayload {

    public static final Type<UpdateMaidRangePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "update_maid_range"));

    public static final StreamCodec<ByteBuf, UpdateMaidRangePayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC,
            UpdateMaidRangePayload::maidUuid,
            MaidRangeMode.STREAM_CODEC,
            UpdateMaidRangePayload::rangeMode,
            ByteBufCodecs.VAR_INT,
            UpdateMaidRangePayload::rangeRadius,
            BlockPos.STREAM_CODEC,
            UpdateMaidRangePayload::anchorPos,
            ResourceLocation.STREAM_CODEC,
            UpdateMaidRangePayload::anchorDimension,
            ByteBufCodecs.STRING_UTF8,
            UpdateMaidRangePayload::chatSuffix,
            UpdateMaidRangePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(UpdateMaidRangePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer master) {
                MaidRelationManager.handleUpdateMaidRange(master, payload);
            }
        });
    }
}
