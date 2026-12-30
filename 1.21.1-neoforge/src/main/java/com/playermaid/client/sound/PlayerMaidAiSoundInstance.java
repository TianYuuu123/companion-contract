package com.playermaid.client.sound;

import com.github.tartaricacid.touhoulittlemaid.client.sound.OggReader;
import com.github.tartaricacid.touhoulittlemaid.client.sound.data.Mp3AudioStream;
import com.github.tartaricacid.touhoulittlemaid.client.sound.data.OpusAudioStream;
import com.github.tartaricacid.touhoulittlemaid.init.InitSounds;
import com.playermaid.PlayerMaidMod;
import net.minecraft.Util;
import net.minecraft.client.resources.sounds.EntityBoundSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.ByteArrayInputStream;
import java.util.concurrent.CompletableFuture;

/**
 * 3D entity-bound streaming sound instance for playing synthesized TTS audio bytes
 * (MP3 / Ogg Opus / Ogg Vorbis) bound to a speaking player maid.
 */
public class PlayerMaidAiSoundInstance extends EntityBoundSoundInstance {

    private final byte[] data;

    public PlayerMaidAiSoundInstance(Player player, byte[] data) {
        super(InitSounds.MAID_AI_CHAT.get(), SoundSource.NEUTRAL, 1.0F, 1.0F, player, player.getId());
        this.data = data;
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary soundBuffers, Sound sound, boolean looping) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return new Mp3AudioStream(this.data);
            } catch (UnsupportedAudioFileException ignored) {
                try {
                    OggReader.Type type = OggReader.getOggType(this.data);
                    if (OggReader.Type.OPUS.equals(type)) {
                        return new OpusAudioStream(this.data);
                    }
                    if (OggReader.Type.VORBIS.equals(type)) {
                        return new JOrbisAudioStream(new ByteArrayInputStream(this.data));
                    }
                } catch (Exception e) {
                    PlayerMaidMod.LOGGER.warn("[PlayerMaidVoice] Failed to decode OGG TTS audio: {}", e.getMessage());
                }
            } catch (Exception e) {
                PlayerMaidMod.LOGGER.warn("[PlayerMaidVoice] Failed to decode TTS audio stream: {}", e.getMessage());
            }
            return null;
        }, Util.backgroundExecutor());
    }
}
