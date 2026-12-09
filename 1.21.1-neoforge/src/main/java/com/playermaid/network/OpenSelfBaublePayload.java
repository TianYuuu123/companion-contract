package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.relation.MaidRelationManager;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S payload sent when a player maid presses the hotkey (default C) to open their own bauble screen.
 */
public enum OpenSelfBaublePayload implements CustomPacketPayload {
    INSTANCE;

    public static final Type<OpenSelfBaublePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "open_self_bauble"));

    public static final StreamCodec<ByteBuf, OpenSelfBaublePayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(OpenSelfBaublePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                MaidRelationManager.handleOpenSelfBaubles(player);
            }
        });
    }
}
