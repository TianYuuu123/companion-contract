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
 * C2S payload sent when a master clicks the inline Release button on any maid row in the Maid Roster book.
 */
public record MasterReleaseMaidPayload(UUID maidUuid, boolean isPlayerMaid) implements CustomPacketPayload {

    public static final Type<MasterReleaseMaidPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "master_release_maid"));

    public static final StreamCodec<ByteBuf, MasterReleaseMaidPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC,
            MasterReleaseMaidPayload::maidUuid,
            ByteBufCodecs.BOOL,
            MasterReleaseMaidPayload::isPlayerMaid,
            MasterReleaseMaidPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(MasterReleaseMaidPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer master) {
                MaidRelationManager.handleMasterReleaseMaid(master, payload.maidUuid(), payload.isPlayerMaid());
            }
        });
    }
}
