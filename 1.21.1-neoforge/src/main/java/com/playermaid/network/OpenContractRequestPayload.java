package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * S2C payload asking the target player's client to open the cake contract confirmation screen.
 */
public record OpenContractRequestPayload(UUID masterUuid, String masterName, int timeoutSeconds)
        implements CustomPacketPayload {

    public static final Type<OpenContractRequestPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "open_contract_request"));

    public static final StreamCodec<ByteBuf, OpenContractRequestPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC,
            OpenContractRequestPayload::masterUuid,
            ByteBufCodecs.STRING_UTF8,
            OpenContractRequestPayload::masterName,
            ByteBufCodecs.VAR_INT,
            OpenContractRequestPayload::timeoutSeconds,
            OpenContractRequestPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(OpenContractRequestPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleOpenContractRequest(payload));
    }
}
