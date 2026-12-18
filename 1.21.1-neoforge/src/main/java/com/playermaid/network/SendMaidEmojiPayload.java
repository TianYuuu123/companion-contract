package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.diary.DiaryManager;
import com.playermaid.relation.MaidRelationManager;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * C2S payload sent when a contracted player maid (including self-contracted) selects a Touhou Little Maid emoji
 * to display above their head.
 */
public record SendMaidEmojiPayload(ResourceLocation emojiTexture) implements CustomPacketPayload {

    public static final Type<SendMaidEmojiPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "send_maid_emoji"));

    public static final StreamCodec<ByteBuf, SendMaidEmojiPayload> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            SendMaidEmojiPayload::emojiTexture,
            SendMaidEmojiPayload::new
    );

    private static final String EMOJI_NAMESPACE = "touhou_little_maid";
    private static final String EMOJI_PATH_PREFIX = "textures/chat_bubble/maid_emoji/";
    private static final long COOLDOWN_TICKS = 20L;
    private static final int DISPLAY_DURATION_TICKS = 80;
    private static final double BROADCAST_RANGE_SQR = 48.0D * 48.0D;

    private static final Map<UUID, Long> LAST_SEND_TICK = new ConcurrentHashMap<>();

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static boolean isValidEmojiTexture(ResourceLocation loc) {
        if (loc == null || !EMOJI_NAMESPACE.equals(loc.getNamespace())) {
            return false;
        }
        String path = loc.getPath();
        return path.startsWith(EMOJI_PATH_PREFIX)
                && path.endsWith(".png")
                && !path.contains("..")
                && path.length() <= 128;
    }

    public static void handleServer(SendMaidEmojiPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sender) || !sender.isAlive() || sender.isSpectator()) {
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
            if (!isValidEmojiTexture(payload.emojiTexture())) {
                return;
            }

            long now = sender.server.getTickCount();
            Long lastTick = LAST_SEND_TICK.get(sender.getUUID());
            if (lastTick != null && now - lastTick < COOLDOWN_TICKS) {
                return;
            }
            LAST_SEND_TICK.put(sender.getUUID(), now);
            DiaryManager.onEmojiSent(sender);

            ServerLevel level = sender.serverLevel();
            SyncMaidEmojiPayload sync = new SyncMaidEmojiPayload(
                    sender.getUUID(),
                    payload.emojiTexture(),
                    DISPLAY_DURATION_TICKS
            );
            for (ServerPlayer viewer : level.players()) {
                if (viewer == sender || viewer.distanceToSqr(sender) <= BROADCAST_RANGE_SQR) {
                    PacketDistributor.sendToPlayer(viewer, sync);
                }
            }

            level.playSound(
                    null,
                    sender.getX(), sender.getY() + sender.getBbHeight(), sender.getZ(),
                    SoundEvents.EXPERIENCE_ORB_PICKUP,
                    SoundSource.PLAYERS,
                    0.35F,
                    1.5F
            );
        });
    }

    public static void clearForPlayer(UUID uuid) {
        LAST_SEND_TICK.remove(uuid);
    }

    public static void clearAll() {
        LAST_SEND_TICK.clear();
    }
}
