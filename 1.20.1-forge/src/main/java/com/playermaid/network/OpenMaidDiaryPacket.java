package com.playermaid.network;

import com.playermaid.data.PlayerMaidDiarySavedData.DiaryEntry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * S2C packet carrying a player maid's Teatime Diary snapshot (today draft + history entries).
 */
public record OpenMaidDiaryPacket(
        UUID maidUuid,
        String maidName,
        boolean peekMode,
        boolean wearingDiary,
        boolean useAi,
        boolean aiAvailable,
        String todayDraftSummary,
        List<DiaryEntry> entries
) {

    private static final int MAX_ENTRIES = 128;

    private static String clampStr(String s, int maxLen) {
        if (s == null) {
            return "";
        }
        return s.length() > maxLen ? s.substring(0, maxLen) : s;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.maidUuid);
        buf.writeUtf(clampStr(this.maidName, 64), 64);
        buf.writeBoolean(this.peekMode);
        buf.writeBoolean(this.wearingDiary);
        buf.writeBoolean(this.useAi);
        buf.writeBoolean(this.aiAvailable);
        buf.writeUtf(clampStr(this.todayDraftSummary, 32767), 32767);
        int sendCount = Math.min(this.entries.size(), MAX_ENTRIES);
        buf.writeVarInt(sendCount);
        for (int i = 0; i < sendCount; i++) {
            DiaryEntry entry = this.entries.get(i);
            buf.writeVarLong(entry.id());
            buf.writeVarLong(entry.gameDay());
            buf.writeUtf(clampStr(entry.weatherKey(), 32), 32);
            buf.writeUtf(clampStr(entry.dimensionKey(), 128), 128);
            buf.writeUtf(clampStr(entry.biomeName(), 128), 128);
            buf.writeVarInt(entry.favLevel());
            buf.writeBoolean(entry.selfContract());
            buf.writeBoolean(entry.aiGenerated());
            buf.writeBoolean(entry.starred());
            buf.writeUtf(clampStr(entry.content(), 32767), 32767);
            buf.writeUtf(clampStr(entry.peekLine(), 8192), 8192);
        }
    }

    public static OpenMaidDiaryPacket decode(FriendlyByteBuf buf) {
        UUID maidUuid = buf.readUUID();
        String maidName = buf.readUtf(64);
        boolean peekMode = buf.readBoolean();
        boolean wearingDiary = buf.readBoolean();
        boolean useAi = buf.readBoolean();
        boolean aiAvailable = buf.readBoolean();
        String todayDraftSummary = buf.readUtf(32767);
        int count = Math.max(0, Math.min(buf.readVarInt(), MAX_ENTRIES));
        List<DiaryEntry> entries = new ArrayList<>(count);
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
        return new OpenMaidDiaryPacket(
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

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleOpenMaidDiary(this)));
        ctx.setPacketHandled(true);
    }
}
