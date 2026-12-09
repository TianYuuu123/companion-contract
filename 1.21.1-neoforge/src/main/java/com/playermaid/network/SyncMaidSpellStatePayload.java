package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Lightweight S2C payload synchronizing MaidSpell visual/movement bauble states
 * (Transmog Necklace halo style + Floating/Molten Fox Leaf fluid-walk flags) for a player.
 * Contains zero references to Touhou Little Maid: Spell classes.
 */
public record SyncMaidSpellStatePayload(
        int entityId,
        int haloStyle,
        boolean waterWalk,
        boolean lavaWalk
) implements CustomPacketPayload {

    public static final Type<SyncMaidSpellStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "sync_maid_spell_state"));

    public static final StreamCodec<ByteBuf, SyncMaidSpellStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            SyncMaidSpellStatePayload::entityId,
            ByteBufCodecs.VAR_INT,
            SyncMaidSpellStatePayload::haloStyle,
            ByteBufCodecs.BOOL,
            SyncMaidSpellStatePayload::waterWalk,
            ByteBufCodecs.BOOL,
            SyncMaidSpellStatePayload::lavaWalk,
            SyncMaidSpellStatePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(SyncMaidSpellStatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleSyncMaidSpellState(payload));
    }
}
