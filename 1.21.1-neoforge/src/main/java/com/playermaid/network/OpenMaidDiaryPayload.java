package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.data.PlayerMaidDiarySavedData.DiaryEntry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * S2C payload carrying a player maid's Teatime Diary snapshot (today draft + history entries).
 */
public record OpenMaidDiaryPayload(
        UUID maidUuid,
        String maidName,
        boolean peekMode,
        boolean wearingDiary,
        boolean useAi,
        boolean aiAvailable,
        String todayDraftSummary,
        List<DiaryEntry> entries
) implements CustomPacketPayload {

    public static final Type<OpenMaidDiaryPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "open_maid_diary"));

    public static final StreamCodec<FriendlyByteBuf, OpenMaidDiaryPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                UUIDUtil.STREAM_CODEC.encode(buf, payload.maidUuid());
                buf.writeUtf(payload.maidName(), 64);
                buf.writeBoolean(payload.peekMode());
                buf.writeBoolean(payload.wearingDiary());
                buf.writeBoolean(payload.useAi());
                buf.writeBoolean(payload.aiAvailable());
                buf.writeUtf(payload.todayDraftSummary(), 32767);
                buf.writeVarInt(payload.entries().size());
                for (DiaryEntry entry : payload.entries()) {
                    buf.writeVarLong(entry.id());
                    buf.writeVarLong(entry.gameDay());
                    buf.writeUtf(entry.weatherKey(), 32);
                    buf.writeUtf(entry.dimensionKey(), 128);
                    buf.writeUtf(entry.biomeName(), 128);
                    buf.writeVarInt(entry.favLevel());
                    buf.writeBoolean(entry.selfContract());
                    buf.writeBoolean(entry.aiGenerated());
                    buf.writeBoolean(entry.starred());
                    buf.writeUtf(entry.content(), 32767);
                    buf.writeUtf(entry.peekLine(), 8192);
                }
            },
            buf -> {
                UUID maidUuid = UUIDUtil.STREAM_CODEC.decode(buf);
                String maidName = buf.readUtf(64);
                boolean peekMode = buf.readBoolean();
                boolean wearingDiary = buf.readBoolean();
                boolean useAi = buf.readBoolean();
                boolean aiAvailable = buf.readBoolean();
                String todayDraftSummary = buf.readUtf(32767);
                int count = buf.readVarInt();
                List<DiaryEntry> entries = new ArrayList<>(Math.min(count, 128));
                for (int i = 0; i < count; i++) {
                    entries.add(new DiaryEntry(
                            buf.readVarLong(),
                            buf.readVarLong(),
                            buf.readUtf(32),
                            buf.readUtf(128),
                            buf.readUtf(128),
                            buf.readVarInt(),
                            buf.readBoolean(),
                            buf.readBoolean(),
                            buf.readBoolean(),
                            buf.readUtf(32767),
                            buf.readUtf(8192)
                    ));
                }
                return new OpenMaidDiaryPayload(
                        maidUuid,
                        maidName,
                        peekMode,
                        wearingDiary,
                        useAi,
                        aiAvailable,
                        todayDraftSummary,
                        entries
                );
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(OpenMaidDiaryPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandlers.handleOpenMaidDiary(payload));
    }
}
