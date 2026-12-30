package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/**
 * S2C payload carrying maid counts, owned player maid list, and selected anchor coordinates
 * to open or refresh the Maid Roster UI.
 */
public record OpenMaidRosterPayload(
        int tlmMaidCount,
        List<MaidRosterEntry> playerMaids,
        boolean hasSelectedPos,
        BlockPos selectedPos,
        ResourceLocation selectedDimension,
        boolean serverTtsReady
) implements CustomPacketPayload {

    public static final Type<OpenMaidRosterPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "open_maid_roster"));

    public static final StreamCodec<ByteBuf, OpenMaidRosterPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            OpenMaidRosterPayload::tlmMaidCount,
            MaidRosterEntry.STREAM_CODEC.apply(ByteBufCodecs.list()),
            OpenMaidRosterPayload::playerMaids,
            ByteBufCodecs.BOOL,
            OpenMaidRosterPayload::hasSelectedPos,
            BlockPos.STREAM_CODEC,
            OpenMaidRosterPayload::selectedPos,
            ResourceLocation.STREAM_CODEC,
            OpenMaidRosterPayload::selectedDimension,
            ByteBufCodecs.BOOL,
            OpenMaidRosterPayload::serverTtsReady,
            OpenMaidRosterPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(OpenMaidRosterPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleOpenMaidRoster(payload));
    }
}
