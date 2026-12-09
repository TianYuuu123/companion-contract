package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.relation.MaidRelationManager;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S payload to switch between the Maid Inventory tab (0) and Maid Baubles tab (1).
 */
public record SwitchMaidTabPayload(int maidEntityId, int tabIndex) implements CustomPacketPayload {

    public static final int TAB_BACKPACK = 0;
    public static final int TAB_BAUBLES = 1;

    public static final Type<SwitchMaidTabPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "switch_maid_tab"));

    public static final StreamCodec<ByteBuf, SwitchMaidTabPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            SwitchMaidTabPayload::maidEntityId,
            ByteBufCodecs.VAR_INT,
            SwitchMaidTabPayload::tabIndex,
            SwitchMaidTabPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(SwitchMaidTabPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer master) {
                MaidRelationManager.handleSwitchMaidTab(master, payload.maidEntityId(), payload.tabIndex());
            }
        });
    }
}
