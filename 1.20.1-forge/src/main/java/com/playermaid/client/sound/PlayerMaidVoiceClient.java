package com.playermaid.client.sound;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.site.AvailableSites;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.TTSConfig;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.TTSSite;
import com.github.tartaricacid.touhoulittlemaid.client.sound.CustomSoundLoader;
import com.github.tartaricacid.touhoulittlemaid.client.sound.data.SoundCache;
import com.github.tartaricacid.touhoulittlemaid.client.sound.pojo.SoundPackInfo;
import com.github.tartaricacid.touhoulittlemaid.init.InitSounds;
import com.github.tartaricacid.touhoulittlemaid.util.ParseI18n;
import com.mojang.blaze3d.audio.SoundBuffer;
import com.playermaid.PlayerMaidMod;
import com.playermaid.client.render.PlayerMaidTextBubbleRenderer;
import com.playermaid.network.SyncMaidTtsAudioPacket;
import com.playermaid.network.SyncMaidVoiceBubblePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.sound.PlaySoundSourceEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side controller for player maid voice playback (local TLM sound packs + AI TTS audio),
 * overlap prevention, sound pack enumeration/preview, and chat text bubble dispatching.
 */
public final class PlayerMaidVoiceClient {

    private static final Map<UUID, SoundInstance> ACTIVE_SOUNDS = new ConcurrentHashMap<>();

    @SubscribeEvent
    public void onPlaySoundSource(PlaySoundSourceEvent event) {
        if (event.getSound() instanceof PlayerMaidSoundInstance sound) {
            SoundBuffer buf = sound.getSoundBuffer();
            if (buf != null) {
                event.getChannel().attachStaticBuffer(buf);
                event.getChannel().play();
            }
        }
    }

    public static void handleVoiceBubble(SyncMaidVoiceBubblePacket packet) {
        if (packet == null || packet.playerUuid() == null) {
            return;
        }
        String textStr = packet.text().getString();
        if (!textStr.isEmpty() && packet.durationTicks() > 0) {
            PlayerMaidTextBubbleRenderer.showBubble(packet.playerUuid(), packet.text(), packet.durationTicks());
        }
        if (!packet.soundEventId().isEmpty()) {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null) {
                return;
            }
            Player target = level.getPlayerByUUID(packet.playerUuid());
            if (target == null || !target.isAlive() || target.isSpectator()) {
                return;
            }
            ResourceLocation soundLoc = ResourceLocation.tryParse(packet.soundEventId());
            if (soundLoc == null) {
                return;
            }
            SoundEvent soundEvent = BuiltInRegistries.SOUND_EVENT.get(soundLoc);
            if (soundEvent == null) {
                return;
            }
            playTrackedSound(target.getUUID(), new PlayerMaidSoundInstance(soundEvent, packet.soundPackId(), target));
        }
    }

    public static void handleTtsAudio(SyncMaidTtsAudioPacket packet) {
        if (packet == null || packet.playerUuid() == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        Player target = level.getPlayerByUUID(packet.playerUuid());
        if (target == null || !target.isAlive() || target.isSpectator()) {
            return;
        }

        if (packet.audioBytes().length > 0) {
            playTrackedSound(target.getUUID(), new PlayerMaidAiSoundInstance(target, packet.audioBytes()));
            return;
        }

        if (!packet.systemTtsSiteId().isEmpty() && !packet.systemTtsText().isEmpty()) {
            try {
                TTSSite site = AvailableSites.getTTSSite(packet.systemTtsSiteId());
                if (site != null && site.enabled()) {
                    stopTrackedSound(target.getUUID());
                    site.client().play(
                            packet.systemTtsText(),
                            new TTSConfig(packet.systemTtsModel(), packet.systemTtsLang()),
                            null
                    );
                }
            } catch (Throwable t) {
                PlayerMaidMod.LOGGER.warn("[PlayerMaidVoice] Client System TTS playback failed: {}", t.getMessage());
            }
        }
    }

    private static void playTrackedSound(UUID playerUuid, SoundInstance instance) {
        Minecraft mc = Minecraft.getInstance();
        SoundInstance prev = ACTIVE_SOUNDS.put(playerUuid, instance);
        if (prev != null) {
            mc.getSoundManager().stop(prev);
        }
        mc.getSoundManager().play(instance);
    }

    private static void stopTrackedSound(UUID playerUuid) {
        SoundInstance prev = ACTIVE_SOUNDS.remove(playerUuid);
        if (prev != null) {
            Minecraft.getInstance().getSoundManager().stop(prev);
        }
    }

    /**
     * Returns all available sound pack IDs for UI cycling, always starting with "" (auto/default).
     */
    public static List<String> getAvailableSoundPackIds() {
        List<String> loaded = new ArrayList<>();
        for (String key : CustomSoundLoader.CACHE.keySet()) {
            if (key != null && !key.isBlank()) {
                loaded.add(key);
            }
        }
        Collections.sort(loaded);
        List<String> result = new ArrayList<>(loaded.size() + 1);
        result.add("");
        result.addAll(loaded);
        return result;
    }

    public static String cycleNextSoundPackId(String currentPackId) {
        List<String> packs = getAvailableSoundPackIds();
        if (packs.size() <= 1) {
            return "";
        }
        String normalized = currentPackId == null ? "" : currentPackId;
        int idx = packs.indexOf(normalized);
        int nextIdx = (idx + 1) % packs.size();
        return packs.get(nextIdx);
    }

    public static Component getSoundPackDisplayName(String packId) {
        if (packId == null || packId.isEmpty()) {
            return Component.translatable("gui.companion_contract.voice.pack_default");
        }
        SoundCache cache = CustomSoundLoader.getSoundCache(packId);
        if (cache != null) {
            SoundPackInfo info = cache.info();
            if (info != null && info.getPackName() != null && !info.getPackName().isBlank()) {
                Component parsed = ParseI18n.parse(info.getPackName());
                if (parsed != null && !parsed.getString().isBlank()) {
                    return parsed;
                }
            }
        }
        return Component.literal(packId);
    }

    public static void previewSoundPack(String packId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        playTrackedSound(
                mc.player.getUUID(),
                new PlayerMaidSoundInstance(InitSounds.MAID_IDLE.get(), packId == null ? "" : packId, mc.player)
        );
    }

    public static void clear() {
        Minecraft mc = Minecraft.getInstance();
        for (SoundInstance sound : ACTIVE_SOUNDS.values()) {
            if (sound != null) {
                mc.getSoundManager().stop(sound);
            }
        }
        ACTIVE_SOUNDS.clear();
        PlayerMaidTextBubbleRenderer.clear();
    }
}
