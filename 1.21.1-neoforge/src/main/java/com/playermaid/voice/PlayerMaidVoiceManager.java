package com.playermaid.voice;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.TTSCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.site.AvailableSites;
import com.github.tartaricacid.touhoulittlemaid.ai.service.SupportModelSelect;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.TTSConfig;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.TTSSite;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.TTSSystemServices;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.fishaudio.TTSFishAudioSite;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.gptsovits.TTSGptSovitsSite;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.minimax.TTSMiniMaxSite;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.player2.TTSPlayer2Site;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.siliconflow.TTSSiliconflowSite;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.system.TTSSystemSite;
import com.github.tartaricacid.touhoulittlemaid.config.subconfig.AIConfig;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitSounds;
import com.playermaid.PlayerMaidMod;
import com.playermaid.attachment.MaidRelationData;
import com.playermaid.config.CompanionCommonConfig;
import com.playermaid.network.SyncMaidTtsAudioPayload;
import com.playermaid.network.SyncMaidVoiceBubblePayload;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.net.http.HttpRequest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Server-side chat bubble and dual-mode voice dispatcher for contracted player maids.
 * Triggered ONLY on public chat messages (never on commands or idle/ambient timers):
 * - Always pops up an overhead Touhou Little Maid style text bubble (48-block broadcast).
 * - If Touhou Little Maid TTS AI is enabled and a valid TTS site is configured, synthesizes
 *   the spoken chat line asynchronously (with automatic fallback to a random TLM voice pack clip).
 * - Otherwise plays a random casual voice line from the maid's selected TLM sound pack.
 */
public final class PlayerMaidVoiceManager {

    private static final double BROADCAST_RANGE_SQR = 48.0D * 48.0D;
    private static final long VOICE_COOLDOWN_TICKS = 20L;
    private static final int CHAT_BUBBLE_DURATION_TICKS = 100;
    private static final int MAX_BUBBLE_CHARS = 60;
    private static final int MAX_TTS_TEXT_CHARS = 240;

    private static final List<SoundEvent> CHAT_FALLBACK_SOUNDS = List.of(
            InitSounds.MAID_IDLE.get(),
            InitSounds.MAID_MORNING.get(),
            InitSounds.MAID_NIGHT.get(),
            InitSounds.MAID_TAMED.get(),
            InitSounds.MAID_FEED.get(),
            InitSounds.MAID_ITEM_GET.get(),
            InitSounds.MAID_PLAYER.get()
    );

    private static final Map<UUID, Long> LAST_VOICE_TICK = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> BYPASS_STOP_CHAT = new ThreadLocal<>();

    private PlayerMaidVoiceManager() {
    }

    public static void markStopChatBypass() {
        BYPASS_STOP_CHAT.set(Boolean.TRUE);
    }

    public static boolean consumeStopChatBypass() {
        Boolean flag = BYPASS_STOP_CHAT.get();
        if (flag != null) {
            BYPASS_STOP_CHAT.remove();
            return flag;
        }
        return false;
    }

    /**
     * Broadcasts an overhead text bubble only (no audio), used for muted maids or cooldown refreshes.
     */
    public static void broadcastTextBubbleOnly(ServerPlayer maid, Component text, int durationTicks) {
        if (maid == null || !maid.isAlive() || maid.isSpectator() || text == null) {
            return;
        }
        String raw = text.getString();
        if (raw == null || raw.isBlank()) {
            return;
        }
        SyncMaidVoiceBubblePayload payload = new SyncMaidVoiceBubblePayload(
                maid.getUUID(),
                "",
                "",
                truncateBubbleComponent(text),
                Math.max(20, durationTicks)
        );
        broadcastToNearby(maid, payload);
    }

    /**
     * Triggered when an unmuted contracted player maid with {@code voiceEnabled == true}
     * sends a public chat message.
     */
    public static void onPlayerChat(ServerPlayer maid, MaidRelationData relation, String spokenText) {
        if (maid == null || !maid.isAlive() || maid.isSpectator() || relation == null || !relation.voiceEnabled()) {
            return;
        }
        if (spokenText == null || spokenText.isBlank()) {
            return;
        }
        String trimmed = spokenText.trim();
        Component bubbleComp = Component.literal(truncateText(trimmed, MAX_BUBBLE_CHARS));
        String packId = relation.soundPackId();
        UUID maidUuid = maid.getUUID();

        MinecraftServer server = maid.getServer();
        if (server == null) {
            return;
        }

        // Enforce 20-tick audio cooldown to avoid flooding TTS APIs, while still refreshing the text bubble immediately
        long now = server.getTickCount();
        Long lastTick = LAST_VOICE_TICK.get(maidUuid);
        if (lastTick != null && now - lastTick < VOICE_COOLDOWN_TICKS) {
            broadcastToNearby(maid, new SyncMaidVoiceBubblePayload(
                    maidUuid, "", packId, bubbleComp, CHAT_BUBBLE_DURATION_TICKS
            ));
            return;
        }
        LAST_VOICE_TICK.put(maidUuid, now);

        TTSSite ttsSite = resolveAvailableTtsSite();
        if (ttsSite == null) {
            // Branch C: No TLM TTS AI available -> simultaneous bubble + random TLM sound pack voice
            broadcastToNearby(maid, new SyncMaidVoiceBubblePayload(
                    maidUuid,
                    randomChatSoundId(),
                    packId,
                    bubbleComp,
                    CHAT_BUBBLE_DURATION_TICKS
            ));
            return;
        }

        String ttsInput = truncateText(trimmed, MAX_TTS_TEXT_CHARS);
        String model = resolveTtsModel(ttsSite);
        String lang = resolveTtsLanguage();

        if (ttsSite instanceof TTSSystemSite || ttsSite.client() instanceof TTSSystemServices) {
            // Branch B: Client-side System/Player2 TTS -> immediate bubble + client TTS dispatch
            broadcastToNearby(maid, new SyncMaidVoiceBubblePayload(
                    maidUuid, "", packId, bubbleComp, CHAT_BUBBLE_DURATION_TICKS
            ));
            broadcastTtsToNearby(maid, new SyncMaidTtsAudioPayload(
                    maidUuid,
                    new byte[0],
                    ttsSite.id(),
                    ttsInput,
                    model,
                    lang
            ));
            return;
        }

        // Branch A: Online TLM TTS AI -> immediate bubble + async synthesis with automatic fallback
        broadcastToNearby(maid, new SyncMaidVoiceBubblePayload(
                maidUuid, "", packId, bubbleComp, CHAT_BUBBLE_DURATION_TICKS
        ));

        TTSConfig ttsConfig = new TTSConfig(model, lang);
        AtomicBoolean settled = new AtomicBoolean(false);
        TTSCallback callback = new TTSCallback(null, ttsInput, -1L) {
            @Override
            public EntityMaid getMaid() {
                PlayerMaidVoiceManager.markStopChatBypass();
                return null;
            }

            @Override
            public void onSuccess(byte[] data) {
                if (!settled.compareAndSet(false, true)) {
                    return;
                }
                if (data == null || data.length == 0 || data.length > SyncMaidTtsAudioPayload.MAX_AUDIO_BYTES) {
                    PlayerMaidMod.LOGGER.warn(
                            "[PlayerMaidVoice] Online TTS returned invalid audio size ({}) for {}, falling back to sound pack",
                            data == null ? 0 : data.length,
                            maidUuid
                    );
                    scheduleFallbackVoice(server, maidUuid, packId);
                    return;
                }
                server.execute(() -> {
                    ServerPlayer onlineMaid = server.getPlayerList().getPlayer(maidUuid);
                    if (onlineMaid != null && onlineMaid.isAlive() && !onlineMaid.isSpectator()) {
                        broadcastTtsToNearby(onlineMaid, new SyncMaidTtsAudioPayload(
                                maidUuid, data, "", "", "", ""
                        ));
                    }
                });
            }

            @Override
            public void onFailure(HttpRequest request, Throwable throwable, int errorCode) {
                if (!settled.compareAndSet(false, true)) {
                    return;
                }
                PlayerMaidMod.LOGGER.warn(
                        "[PlayerMaidVoice] Online TTS synthesis failed (code={}) for {}: {}",
                        errorCode,
                        maidUuid,
                        throwable != null ? throwable.getMessage() : "unknown error"
                );
                scheduleFallbackVoice(server, maidUuid, packId);
            }
        };

        CompletableFuture.delayedExecutor(25L, TimeUnit.SECONDS).execute(() -> {
            if (settled.compareAndSet(false, true)) {
                PlayerMaidMod.LOGGER.warn(
                        "[PlayerMaidVoice] Online TTS timed out after 25s for {}, falling back to sound pack",
                        maidUuid
                );
                scheduleFallbackVoice(server, maidUuid, packId);
            }
        });

        try {
            ttsSite.client().play(ttsInput, ttsConfig, callback);
        } catch (Throwable t) {
            if (settled.compareAndSet(false, true)) {
                PlayerMaidMod.LOGGER.warn("[PlayerMaidVoice] Failed to invoke TLM TTS client: {}", t.getMessage());
                scheduleFallbackVoice(server, maidUuid, packId);
            }
        }
    }

    private static void scheduleFallbackVoice(MinecraftServer server, UUID maidUuid, String packId) {
        server.execute(() -> {
            ServerPlayer onlineMaid = server.getPlayerList().getPlayer(maidUuid);
            if (onlineMaid != null && onlineMaid.isAlive() && !onlineMaid.isSpectator()) {
                broadcastToNearby(onlineMaid, new SyncMaidVoiceBubblePayload(
                        maidUuid,
                        randomChatSoundId(),
                        packId,
                        Component.empty(),
                        0
                ));
            }
        });
    }

    public static boolean hasAvailableTtsSite() {
        return resolveAvailableTtsSite() != null;
    }

    @Nullable
    public static TTSSite resolveAvailableTtsSite() {
        try {
            if (!Boolean.TRUE.equals(AIConfig.TTS_ENABLED.get())) {
                return null;
            }
            Map<String, TTSSite> sites = AvailableSites.TTS_SITES;
            if (sites == null || sites.isEmpty()) {
                return null;
            }

            String preferredId = CompanionCommonConfig.getVoiceTtsSiteId();
            if (!preferredId.isEmpty()) {
                TTSSite preferred = sites.get(preferredId);
                if (isUsableTtsSite(preferred)) {
                    return preferred;
                }
            }

            TTSSite systemFallback = null;
            for (TTSSite site : sites.values()) {
                if (site == null || !site.enabled()) {
                    continue;
                }
                if (site instanceof TTSSystemSite || site.client() instanceof TTSSystemServices) {
                    if (systemFallback == null && isUsableTtsSite(site)) {
                        systemFallback = site;
                    }
                } else if (isUsableOnlineTtsSite(site)) {
                    return site;
                }
            }
            return systemFallback;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean isUsableTtsSite(@Nullable TTSSite site) {
        if (site == null || !site.enabled()) {
            return false;
        }
        if (site instanceof TTSSystemSite) {
            return true;
        }
        if (site instanceof TTSPlayer2Site p2) {
            return !isBlank(p2.url()) && p2.models() != null && !p2.models().isEmpty();
        }
        if (site.client() instanceof TTSSystemServices) {
            return true;
        }
        return isUsableOnlineTtsSite(site);
    }

    private static boolean isUsableOnlineTtsSite(TTSSite site) {
        if (!site.enabled() || isBlank(site.url())) {
            return false;
        }
        if (site instanceof TTSFishAudioSite fish) {
            return !isBlank(fish.secretKey()) && fish.models() != null && !fish.models().isEmpty();
        }
        if (site instanceof TTSMiniMaxSite miniMax) {
            return !isBlank(miniMax.secretKey()) && miniMax.models() != null && !miniMax.models().isEmpty();
        }
        if (site instanceof TTSSiliconflowSite sf) {
            return !isBlank(sf.secretKey()) && sf.models() != null && !sf.models().isEmpty();
        }
        if (site instanceof TTSGptSovitsSite sovits) {
            return !isBlank(sovits.refAudioPath());
        }
        if (site instanceof TTSPlayer2Site p2) {
            return p2.models() != null && !p2.models().isEmpty();
        }
        if (site instanceof SupportModelSelect sms) {
            return sms.models() != null && !sms.models().isEmpty();
        }
        return true;
    }

    private static String resolveTtsModel(TTSSite site) {
        String configured = CompanionCommonConfig.getVoiceTtsModel();
        if (!configured.isEmpty()) {
            return configured;
        }
        if (site instanceof SupportModelSelect sms && sms.models() != null && !sms.models().isEmpty()) {
            return sms.models().keySet().iterator().next();
        }
        return "";
    }

    private static String resolveTtsLanguage() {
        try {
            String lang = AIConfig.TTS_LANGUAGE.get();
            return lang == null ? "zh" : lang;
        } catch (Throwable t) {
            return "zh";
        }
    }

    public static String randomChatSoundId() {
        SoundEvent sound = CHAT_FALLBACK_SOUNDS.get(ThreadLocalRandom.current().nextInt(CHAT_FALLBACK_SOUNDS.size()));
        return sound.getLocation().toString();
    }

    private static void broadcastToNearby(ServerPlayer source, SyncMaidVoiceBubblePayload payload) {
        ServerLevel level = source.serverLevel();
        for (ServerPlayer viewer : level.players()) {
            if (viewer == source || viewer.distanceToSqr(source) <= BROADCAST_RANGE_SQR) {
                PacketDistributor.sendToPlayer(viewer, payload);
            }
        }
    }

    private static void broadcastTtsToNearby(ServerPlayer source, SyncMaidTtsAudioPayload payload) {
        ServerLevel level = source.serverLevel();
        for (ServerPlayer viewer : level.players()) {
            if (viewer == source || viewer.distanceToSqr(source) <= BROADCAST_RANGE_SQR) {
                PacketDistributor.sendToPlayer(viewer, payload);
            }
        }
    }

    private static Component truncateBubbleComponent(Component original) {
        String s = original.getString();
        if (s.length() <= MAX_BUBBLE_CHARS) {
            return original;
        }
        return Component.literal(truncateText(s, MAX_BUBBLE_CHARS));
    }

    private static String truncateText(String text, int maxChars) {
        if (text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars) + "...";
    }

    private static boolean isBlank(@Nullable String s) {
        return s == null || s.isBlank();
    }

    public static void clearForPlayer(UUID uuid) {
        LAST_VOICE_TICK.remove(uuid);
    }

    public static void clearAll() {
        LAST_VOICE_TICK.clear();
    }
}
