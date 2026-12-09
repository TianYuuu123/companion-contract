package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.relation.MaidRelationManager;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * C2S payload sent from Maid Roster when the master clicks the Ender Pocket remote backpack button
 * for an online owned player maid.
 */
public record OpenRemoteMaidInventoryPayload(UUID maidUuid) implements CustomPacketPayload {

    public static final Type<OpenRemoteMaidInventoryPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "open_remote_maid_inventory"));

    public static final StreamCodec<ByteBuf, OpenRemoteMaidInventoryPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC,
            OpenRemoteMaidInventoryPayload::maidUuid,
            OpenRemoteMaidInventoryPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(OpenRemoteMaidInventoryPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer master) {
                MaidRelationManager.handleOpenRemoteMaidInventory(master, payload.maidUuid());
            }
        });
    }
}
