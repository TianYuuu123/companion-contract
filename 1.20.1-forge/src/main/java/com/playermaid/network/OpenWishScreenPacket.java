package com.playermaid.network;

import com.playermaid.data.PlayerMaidWishSavedData.ActiveWish;
import com.playermaid.data.PlayerMaidWishSavedData.WishMemory;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * S2C packet carrying the synchronized snapshot to open or refresh {@link com.playermaid.client.gui.StarWishScreen}.
 * Aligned with 1.21.1 {@code OpenWishScreenPayload}.
 */
public record OpenWishScreenPacket(
        int viewMode,
        boolean canSwitchToMaster,
        boolean canSwitchToMaid,
        String headerTargetName,
        @Nullable UUID filterMaidUuid,
        long serverGameTime,
        int expireMinutes,
        boolean expirePenaltyEnabled,
        List<ActiveWish> activeWishes,
        List<WishMemory> memories,
        String feedbackMessage
) {

    private static final int MAX_WIRE_ACTIVE = 128;
    private static final int MAX_WIRE_MEMORIES = 64;

    public OpenWishScreenPacket {
        headerTargetName = headerTargetName == null ? "" : headerTargetName;
        activeWishes = activeWishes == null ? List.of() : List.copyOf(activeWishes);
        memories = memories == null ? List.of() : List.copyOf(memories);
        feedbackMessage = feedbackMessage == null ? "" : feedbackMessage;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(this.viewMode);
        buf.writeBoolean(this.canSwitchToMaster);
        buf.writeBoolean(this.canSwitchToMaid);
        buf.writeUtf(this.headerTargetName, 128);
        buf.writeBoolean(this.filterMaidUuid != null);
        if (this.filterMaidUuid != null) {
            buf.writeUUID(this.filterMaidUuid);
        }
        buf.writeLong(this.serverGameTime);
        buf.writeVarInt(this.expireMinutes);
        buf.writeBoolean(this.expirePenaltyEnabled);

        int activeCount = Math.min(this.activeWishes.size(), MAX_WIRE_ACTIVE);
        buf.writeVarInt(activeCount);
        for (int i = 0; i < activeCount; i++) {
            this.activeWishes.get(i).writeToBuf(buf);
        }

        int memCount = Math.min(this.memories.size(), MAX_WIRE_MEMORIES);
        buf.writeVarInt(memCount);
        for (int i = 0; i < memCount; i++) {
            this.memories.get(i).writeToBuf(buf);
        }

        buf.writeUtf(this.feedbackMessage, 512);
    }

    public static OpenWishScreenPacket decode(FriendlyByteBuf buf) {
        int viewMode = buf.readVarInt();
        boolean canSwitchToMaster = buf.readBoolean();
        boolean canSwitchToMaid = buf.readBoolean();
        String headerTargetName = buf.readUtf(128);
        UUID filterMaidUuid = buf.readBoolean() ? buf.readUUID() : null;
        long serverGameTime = buf.readLong();
        int expireMinutes = buf.readVarInt();
        boolean expirePenaltyEnabled = buf.readBoolean();

        int activeCount = Math.min(Math.max(0, buf.readVarInt()), MAX_WIRE_ACTIVE);
        List<ActiveWish> active = new ArrayList<>(activeCount);
        for (int i = 0; i < activeCount; i++) {
            active.add(ActiveWish.readFromBuf(buf));
        }

        int memCount = Math.min(Math.max(0, buf.readVarInt()), MAX_WIRE_MEMORIES);
        List<WishMemory> mems = new ArrayList<>(memCount);
        for (int i = 0; i < memCount; i++) {
            mems.add(WishMemory.readFromBuf(buf));
        }

        String feedbackMessage = buf.readUtf(512);
        return new OpenWishScreenPacket(
                viewMode,
                canSwitchToMaster,
                canSwitchToMaid,
                headerTargetName,
                filterMaidUuid,
                serverGameTime,
                expireMinutes,
                expirePenaltyEnabled,
                active,
                mems,
                feedbackMessage
        );
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleOpenWishScreen(this)
        ));
        ctx.setPacketHandled(true);
    }
}
