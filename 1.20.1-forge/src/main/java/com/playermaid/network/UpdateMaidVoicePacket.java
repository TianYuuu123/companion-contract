package com.playermaid.network;

import com.playermaid.capability.MaidRelationData;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * C2S packet sent by a direct/superior master (or Water Mirror self-contracted player)
 * to toggle a player maid's chat voice/bubble output or change their TLM sound pack ID.
 */
public record UpdateMaidVoicePacket(
        UUID maidUuid,
        boolean voiceEnabled,
        String soundPackId
) {

    public UpdateMaidVoicePacket {
        soundPackId = MaidRelationData.sanitizeSoundPackId(soundPackId);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.maidUuid);
        buf.writeBoolean(this.voiceEnabled);
        buf.writeUtf(this.soundPackId, MaidRelationData.MAX_SOUND_PACK_ID_LENGTH);
    }

    public static UpdateMaidVoicePacket decode(FriendlyByteBuf buf) {
        UUID maidUuid = buf.readUUID();
        boolean voiceEnabled = buf.readBoolean();
        String soundPackId = MaidRelationData.sanitizeSoundPackId(buf.readUtf(MaidRelationData.MAX_SOUND_PACK_ID_LENGTH));
        return new UpdateMaidVoicePacket(maidUuid, voiceEnabled, soundPackId);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context ctx = contextSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer operator = ctx.getSender();
            if (operator != null) {
                MinecraftServer server = operator.getServer();
                if (server != null) {
                    MaidRelationManager.updateVoiceSettings(
                            server,
                            operator,
                            this.maidUuid,
                            this.voiceEnabled,
                            this.soundPackId
                    );
                }
            }
        });
        ctx.setPacketHandled(true);
    }
}
