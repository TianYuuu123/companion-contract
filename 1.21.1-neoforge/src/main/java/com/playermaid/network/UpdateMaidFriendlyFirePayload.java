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
 * C2S payload sent from the Maid Roster screen to toggle bidirectional master-maid friendly fire protection.
 */
public record UpdateMaidFriendlyFirePayload(
        UUID maidUuid,
        boolean friendlyFireProtected
) implements CustomPacketPayload {

    public static final Type<UpdateMaidFriendlyFirePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "update_maid_friendly_fire"));

    public static final StreamCodec<ByteBuf, UpdateMaidFriendlyFirePayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC,
            UpdateMaidFriendlyFirePayload::maidUuid,
            ByteBufCodecs.BOOL,
            UpdateMaidFriendlyFirePayload::friendlyFireProtected,
            UpdateMaidFriendlyFirePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(UpdateMaidFriendlyFirePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer master) {
                MaidRelationManager.handleUpdateMaidFriendlyFire(master, payload);
            }
        });
    }
}
