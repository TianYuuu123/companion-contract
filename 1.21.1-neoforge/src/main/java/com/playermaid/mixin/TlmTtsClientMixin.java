package com.playermaid.mixin;

import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.fishaudio.TTSFishAudioClient;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.gptsovits.TTSGptSovitsClient;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.minimax.TTSMiniMaxClient;
import com.github.tartaricacid.touhoulittlemaid.ai.service.tts.siliconflow.TTSSiliconflowClient;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.playermaid.voice.PlayerMaidVoiceManager;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Overrides {@code Client#shouldStopChat(EntityMaid)} on Touhou Little Maid's online TTS clients
 * so player-maid TTS requests (which intentionally pass a {@code null} {@link EntityMaid} and set a
 * thread-local bypass flag inside {@code TTSCallback#getMaid()}) are not silently discarded before
 * reaching {@code onSuccess} / {@code onFailure}.
 */
@Mixin(value = {
        TTSFishAudioClient.class,
        TTSGptSovitsClient.class,
        TTSMiniMaxClient.class,
        TTSSiliconflowClient.class
}, remap = false)
public abstract class TlmTtsClientMixin {

    public boolean shouldStopChat(EntityMaid maid) {
        if (maid == null && PlayerMaidVoiceManager.consumeStopChatBypass()) {
            return false;
        }
        return maid == null || !maid.isAlive();
    }
}
