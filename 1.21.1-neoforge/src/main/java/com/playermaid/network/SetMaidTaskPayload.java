package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.task.PlayerMaidTask;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S payload sent when a master selects a task for their player maid.
 */
public record SetMaidTaskPayload(int maidEntityId, PlayerMaidTask task) implements CustomPacketPayload {

    public static final Type<SetMaidTaskPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "set_maid_task"));

    public static final StreamCodec<ByteBuf, SetMaidTaskPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            SetMaidTaskPayload::maidEntityId,
            PlayerMaidTask.STREAM_CODEC,
            SetMaidTaskPayload::task,
            SetMaidTaskPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(SetMaidTaskPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer master) {
                MaidRelationManager.handleSetMaidTask(master, payload.maidEntityId(), payload.task());
            }
        });
    }
}
