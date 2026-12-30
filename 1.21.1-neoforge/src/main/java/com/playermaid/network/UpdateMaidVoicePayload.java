package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import com.playermaid.attachment.MaidRelationData;
import com.playermaid.relation.MaidRelationManager;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * C2S payload sent by a direct/superior master (or Water Mirror self-contracted player)
 * to toggle a player maid's chat voice/bubble output or change their TLM sound pack ID.
 */
public record UpdateMaidVoicePayload(
        UUID maidUuid,
        boolean voiceEnabled,
        String soundPackId
) implements CustomPacketPayload {

    public static final Type<UpdateMaidVoicePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "update_maid_voice"));

    public static final StreamCodec<ByteBuf, UpdateMaidVoicePayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC,
            UpdateMaidVoicePayload::maidUuid,
            ByteBufCodecs.BOOL,
            UpdateMaidVoicePayload::voiceEnabled,
            ByteBufCodecs.STRING_UTF8,
            UpdateMaidVoicePayload::soundPackId,
            UpdateMaidVoicePayload::new
    );

    public UpdateMaidVoicePayload {
        soundPackId = MaidRelationData.sanitizeSoundPackId(soundPackId);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(UpdateMaidVoicePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer operator) {
                MinecraftServer server = operator.getServer();
                if (server != null) {
                    MaidRelationManager.updateVoiceSettings(
                            server,
                            operator,
                            payload.maidUuid(),
                            payload.voiceEnabled(),
                            payload.soundPackId()
                    );
                }
            }
        });
    }
}
