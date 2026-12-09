package com.playermaid.network;

import com.playermaid.relation.MaidRelationManager;
import com.playermaid.task.PlayerMaidTask;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S packet sent when a master (or self-contracted player) selects a task for their player maid.
 */
public record SetMaidTaskPacket(int maidEntityId, PlayerMaidTask task) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(this.maidEntityId);
        this.task.writeToBuf(buf);
    }

    public static SetMaidTaskPacket decode(FriendlyByteBuf buf) {
        int maidEntityId = buf.readVarInt();
        PlayerMaidTask task = PlayerMaidTask.readFromBuf(buf);
        return new SetMaidTaskPacket(maidEntityId, task);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer master = ctx.getSender();
            if (master != null) {
                MaidRelationManager.handleSetMaidTask(master, this.maidEntityId, this.task);
            }
        });
        ctx.setPacketHandled(true);
    }
}
