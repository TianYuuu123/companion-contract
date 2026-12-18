package com.playermaid.network;

import com.playermaid.diary.DiaryManager;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * C2S packet sent when a contracted player maid (including Water Mirror self-contract)
 * selects a Touhou Little Maid emoji to display as an overhead bubble.
 */
public record SendMaidEmojiPacket(ResourceLocation emojiTexture) {

    private static final String ALLOWED_NAMESPACE = "touhou_little_maid";
    private static final String ALLOWED_PREFIX = "textures/chat_bubble/maid_emoji/";
    private static final long COOLDOWN_TICKS = 20L;
    private static final int BUBBLE_DURATION_TICKS = 80; // 4 seconds
    private static final double BROADCAST_RANGE_SQR = 48.0D * 48.0D;

    private static final Map<UUID, Long> LAST_EMOJI_TICK = new ConcurrentHashMap<>();

    public void encode(FriendlyByteBuf buf) {
        buf.writeResourceLocation(this.emojiTexture);
    }

    public static SendMaidEmojiPacket decode(FriendlyByteBuf buf) {
        return new SendMaidEmojiPacket(buf.readResourceLocation());
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                handleServer(sender, this.emojiTexture);
            }
        });
        ctx.setPacketHandled(true);
    }

    public static boolean isValidEmojiTexture(@Nullable ResourceLocation loc) {
        if (loc == null) {
            return false;
        }
        if (!ALLOWED_NAMESPACE.equals(loc.getNamespace())) {
            return false;
        }
        String path = loc.getPath();
        return path.startsWith(ALLOWED_PREFIX)
                && path.endsWith(".png")
                && !path.contains("..")
                && path.length() > ALLOWED_PREFIX.length() + 4;
    }

    private static void handleServer(ServerPlayer sender, ResourceLocation emojiTexture) {
        if (!sender.isAlive() || sender.isSpectator()) {
            return;
        }
        if (!MaidRelationManager.getRelation(sender).hasMaster()) {
            sender.displayClientMessage(
                    Component.translatable("message.companion_contract.emoji.only_maid")
                            .withStyle(ChatFormatting.YELLOW),
                    true
            );
            return;
        }
        if (!isValidEmojiTexture(emojiTexture)) {
            return;
        }

        ServerLevel level = sender.serverLevel();
        long now = level.getGameTime();
        Long last = LAST_EMOJI_TICK.get(sender.getUUID());
        if (last != null && (now - last) < COOLDOWN_TICKS) {
            return;
        }
        LAST_EMOJI_TICK.put(sender.getUUID(), now);
        DiaryManager.onEmojiSent(sender);

        SyncMaidEmojiPacket syncPacket = new SyncMaidEmojiPacket(
                sender.getUUID(),
                emojiTexture,
                BUBBLE_DURATION_TICKS
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer == sender || viewer.distanceToSqr(sender) <= BROADCAST_RANGE_SQR) {
                ModNetwork.sendToPlayer(viewer, syncPacket);
            }
        }

        level.playSound(
                null,
                sender.getX(),
                sender.getY() + 1.5D,
                sender.getZ(),
                SoundEvents.EXPERIENCE_ORB_PICKUP,
                SoundSource.PLAYERS,
                0.35F,
                1.5F
        );
    }

    public static void clearForPlayer(UUID uuid) {
        LAST_EMOJI_TICK.remove(uuid);
    }

    public static void clearAll() {
        LAST_EMOJI_TICK.clear();
    }
}
