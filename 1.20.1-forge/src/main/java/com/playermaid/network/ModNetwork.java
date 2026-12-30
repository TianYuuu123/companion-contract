package com.playermaid.network;

import com.playermaid.PlayerMaidMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/**
 * Forge 1.20.1 SimpleChannel network layer for Companion Contract.
 */
public final class ModNetwork {

    private static final String PROTOCOL_VERSION = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(PlayerMaidMod.MODID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static int nextPacketId = 0;

    private ModNetwork() {
    }

    public static void register() {
        CHANNEL.registerMessage(
                nextPacketId++,
                SyncMaidRelationPacket.class,
                SyncMaidRelationPacket::encode,
                SyncMaidRelationPacket::decode,
                SyncMaidRelationPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                OpenContractRequestPacket.class,
                OpenContractRequestPacket::encode,
                OpenContractRequestPacket::decode,
                OpenContractRequestPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                ContractResponsePacket.class,
                ContractResponsePacket::encode,
                ContractResponsePacket::decode,
                ContractResponsePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                OpenMaidRosterPacket.class,
                OpenMaidRosterPacket::encode,
                OpenMaidRosterPacket::decode,
                OpenMaidRosterPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                UpdateMaidRangePacket.class,
                UpdateMaidRangePacket::encode,
                UpdateMaidRangePacket::decode,
                UpdateMaidRangePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                SwitchMaidTabPacket.class,
                SwitchMaidTabPacket::encode,
                SwitchMaidTabPacket::decode,
                SwitchMaidTabPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                OpenSelfBaublePacket.class,
                OpenSelfBaublePacket::encode,
                OpenSelfBaublePacket::decode,
                OpenSelfBaublePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                MasterReleaseMaidPacket.class,
                MasterReleaseMaidPacket::encode,
                MasterReleaseMaidPacket::decode,
                MasterReleaseMaidPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                OpenBoardGameInvitePacket.class,
                OpenBoardGameInvitePacket::encode,
                OpenBoardGameInvitePacket::decode,
                OpenBoardGameInvitePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                BoardGameInviteResponsePacket.class,
                BoardGameInviteResponsePacket::encode,
                BoardGameInviteResponsePacket::decode,
                BoardGameInviteResponsePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                SyncBoardGamePacket.class,
                SyncBoardGamePacket::encode,
                SyncBoardGamePacket::decode,
                SyncBoardGamePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                BoardGameMovePacket.class,
                BoardGameMovePacket::encode,
                BoardGameMovePacket::decode,
                BoardGameMovePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                BoardGameActionPacket.class,
                BoardGameActionPacket::encode,
                BoardGameActionPacket::decode,
                BoardGameActionPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                SetMaidTaskPacket.class,
                SetMaidTaskPacket::encode,
                SetMaidTaskPacket::decode,
                SetMaidTaskPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                OpenRemoteMaidInventoryPacket.class,
                OpenRemoteMaidInventoryPacket::encode,
                OpenRemoteMaidInventoryPacket::decode,
                OpenRemoteMaidInventoryPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                SyncMasterStatusPacket.class,
                SyncMasterStatusPacket::encode,
                SyncMasterStatusPacket::decode,
                SyncMasterStatusPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                SyncRitualReflectionPacket.class,
                SyncRitualReflectionPacket::encode,
                SyncRitualReflectionPacket::decode,
                SyncRitualReflectionPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                SyncMaidSpellStatePacket.class,
                SyncMaidSpellStatePacket::encode,
                SyncMaidSpellStatePacket::decode,
                SyncMaidSpellStatePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                SendMaidEmojiPacket.class,
                SendMaidEmojiPacket::encode,
                SendMaidEmojiPacket::decode,
                SendMaidEmojiPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                SyncMaidEmojiPacket.class,
                SyncMaidEmojiPacket::encode,
                SyncMaidEmojiPacket::decode,
                SyncMaidEmojiPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                RequestOpenDiaryPacket.class,
                RequestOpenDiaryPacket::encode,
                RequestOpenDiaryPacket::decode,
                RequestOpenDiaryPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                OpenMaidDiaryPacket.class,
                OpenMaidDiaryPacket::encode,
                OpenMaidDiaryPacket::decode,
                OpenMaidDiaryPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                DiaryActionPacket.class,
                DiaryActionPacket::encode,
                DiaryActionPacket::decode,
                DiaryActionPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                UpdateMaidVoicePacket.class,
                UpdateMaidVoicePacket::encode,
                UpdateMaidVoicePacket::decode,
                UpdateMaidVoicePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                SyncMaidVoiceBubblePacket.class,
                SyncMaidVoiceBubblePacket::encode,
                SyncMaidVoiceBubblePacket::decode,
                SyncMaidVoiceBubblePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                SyncMaidTtsAudioPacket.class,
                SyncMaidTtsAudioPacket::encode,
                SyncMaidTtsAudioPacket::decode,
                SyncMaidTtsAudioPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                RequestOpenWishPacket.class,
                RequestOpenWishPacket::encode,
                RequestOpenWishPacket::decode,
                RequestOpenWishPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                OpenWishScreenPacket.class,
                OpenWishScreenPacket::encode,
                OpenWishScreenPacket::decode,
                OpenWishScreenPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                WishActionPacket.class,
                WishActionPacket::encode,
                WishActionPacket::decode,
                WishActionPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );

        CHANNEL.registerMessage(
                nextPacketId++,
                UpdateMaidFriendlyFirePacket.class,
                UpdateMaidFriendlyFirePacket::encode,
                UpdateMaidFriendlyFirePacket::decode,
                UpdateMaidFriendlyFirePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }

    public static void sendToPlayer(ServerPlayer player, Object packet) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    public static void sendToAllPlayers(Object packet) {
        CHANNEL.send(PacketDistributor.ALL.noArg(), packet);
    }

    public static void sendToPlayersTrackingEntityAndSelf(ServerPlayer player, Object packet) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), packet);
    }
}
