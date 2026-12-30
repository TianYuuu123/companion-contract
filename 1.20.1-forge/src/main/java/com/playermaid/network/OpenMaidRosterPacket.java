package com.playermaid.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * S2C packet carrying maid counts, owned maid list, and selected anchor coordinates
 * to open or refresh the Maid Roster book UI.
 */
public record OpenMaidRosterPacket(
        int tlmMaidCount,
        List<MaidRosterEntry> playerMaids,
        boolean hasSelectedPos,
        BlockPos selectedPos,
        ResourceLocation selectedDimension,
        boolean serverTtsReady
) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(this.tlmMaidCount);
        buf.writeVarInt(this.playerMaids.size());
        for (MaidRosterEntry entry : this.playerMaids) {
            entry.writeToBuf(buf);
        }
        buf.writeBoolean(this.hasSelectedPos);
        buf.writeBlockPos(this.selectedPos);
        buf.writeResourceLocation(this.selectedDimension);
        buf.writeBoolean(this.serverTtsReady);
    }

    public static OpenMaidRosterPacket decode(FriendlyByteBuf buf) {
        int tlmMaidCount = buf.readVarInt();
        int size = buf.readVarInt();
        List<MaidRosterEntry> entries = new ArrayList<>(Math.max(0, size));
        for (int i = 0; i < size; i++) {
            entries.add(MaidRosterEntry.readFromBuf(buf));
        }
        boolean hasSelectedPos = buf.readBoolean();
        BlockPos selectedPos = buf.readBlockPos();
        ResourceLocation selectedDimension = buf.readResourceLocation();
        boolean serverTtsReady = buf.readBoolean();
        return new OpenMaidRosterPacket(
                tlmMaidCount, entries, hasSelectedPos, selectedPos, selectedDimension, serverTtsReady
        );
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleOpenMaidRoster(this)));
        ctx.setPacketHandled(true);
    }
}
