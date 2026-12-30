package com.playermaid.client.sound;

import com.github.tartaricacid.touhoulittlemaid.client.sound.CustomSoundLoader;
import com.github.tartaricacid.touhoulittlemaid.client.sound.data.SoundCache;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.DefaultMaidSoundPack;
import com.mojang.blaze3d.audio.SoundBuffer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Tickable 3D sound instance that tracks a player maid's position and resolves audio buffers
 * from Touhou Little Maid's loaded sound packs ({@link CustomSoundLoader}).
 * Intentionally does NOT implement TLM's {@code ICustomSoundBuffer} so {@link PlayerMaidVoiceClient}
 * exclusively attaches the static buffer without double-playing.
 */
public class PlayerMaidSoundInstance extends AbstractTickableSoundInstance {

    private final String soundPackId;
    private final Player player;

    public PlayerMaidSoundInstance(SoundEvent soundEvent, String soundPackId, Player player) {
        super(soundEvent, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.soundPackId = soundPackId == null ? "" : soundPackId;
        this.player = player;
        this.volume = 0.85F;
        this.pitch = 1.0F;
        this.attenuation = Attenuation.LINEAR;
        this.x = player.getX();
        this.y = player.getY();
        this.z = player.getZ();
    }

    @Override
    public boolean canPlaySound() {
        return this.player != null && !this.player.isSilent() && !this.player.isRemoved();
    }

    @Override
    public void tick() {
        if (this.player == null || this.player.isRemoved() || !this.player.isAlive()) {
            this.stop();
            return;
        }
        this.x = this.player.getX();
        this.y = this.player.getY();
        this.z = this.player.getZ();
    }

    @Nullable
    public SoundBuffer getSoundBuffer() {
        if (!this.soundPackId.isEmpty()) {
            SoundBuffer buf = lookupBuffer(this.soundPackId);
            if (buf != null) {
                return buf;
            }
        }
        SoundBuffer peco = lookupBuffer(DefaultMaidSoundPack.PECO_SOUND_PACK_ID);
        if (peco != null) {
            return peco;
        }
        SoundBuffer def = lookupBuffer(DefaultMaidSoundPack.DEFAULT_SOUND_PACK_ID);
        if (def != null) {
            return def;
        }
        for (SoundCache cache : CustomSoundLoader.CACHE.values()) {
            if (cache != null) {
                SoundBuffer buf = cache.getBuffer(this.location);
                if (buf != null) {
                    return buf;
                }
            }
        }
        return null;
    }

    @Nullable
    private SoundBuffer lookupBuffer(String packId) {
        SoundCache cache = CustomSoundLoader.getSoundCache(packId);
        return cache != null ? cache.getBuffer(this.location) : null;
    }
}
