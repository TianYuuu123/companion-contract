package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.relation.MaidRelationManager;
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
 * C2S payload sent when a target player accepts or declines a cake contract request.
 */
public record ContractResponsePayload(UUID masterUuid, boolean accepted) implements CustomPacketPayload {

    public static final Type<ContractResponsePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "contract_response"));

    public static final StreamCodec<ByteBuf, ContractResponsePayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC,
            ContractResponsePayload::masterUuid,
            ByteBufCodecs.BOOL,
            ContractResponsePayload::accepted,
            ContractResponsePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(ContractResponsePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer maidPlayer) {
                MaidRelationManager.handleContractResponse(maidPlayer, payload.masterUuid(), payload.accepted());
            }
        });
    }
}
