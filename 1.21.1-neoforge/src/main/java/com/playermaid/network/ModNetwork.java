package com.playermaid.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetwork {

    private ModNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");

        registrar.playToClient(
                SyncMaidRelationPayload.TYPE,
                SyncMaidRelationPayload.STREAM_CODEC,
                SyncMaidRelationPayload::handleClient
        );

        registrar.playToClient(
                OpenContractRequestPayload.TYPE,
                OpenContractRequestPayload.STREAM_CODEC,
                OpenContractRequestPayload::handleClient
        );

        registrar.playToServer(
                ContractResponsePayload.TYPE,
                ContractResponsePayload.STREAM_CODEC,
                ContractResponsePayload::handleServer
        );

        registrar.playToClient(
                OpenMaidRosterPayload.TYPE,
                OpenMaidRosterPayload.STREAM_CODEC,
                OpenMaidRosterPayload::handleClient
        );

        registrar.playToServer(
                UpdateMaidRangePayload.TYPE,
                UpdateMaidRangePayload.STREAM_CODEC,
                UpdateMaidRangePayload::handleServer
        );

        registrar.playToServer(
                SwitchMaidTabPayload.TYPE,
                SwitchMaidTabPayload.STREAM_CODEC,
                SwitchMaidTabPayload::handleServer
        );

        registrar.playToServer(
                OpenSelfBaublePayload.TYPE,
                OpenSelfBaublePayload.STREAM_CODEC,
                OpenSelfBaublePayload::handleServer
        );

        registrar.playToServer(
                MasterReleaseMaidPayload.TYPE,
                MasterReleaseMaidPayload.STREAM_CODEC,
                MasterReleaseMaidPayload::handleServer
        );

        registrar.playToClient(
                OpenBoardGameInvitePayload.TYPE,
                OpenBoardGameInvitePayload.STREAM_CODEC,
                OpenBoardGameInvitePayload::handleClient
        );

        registrar.playToServer(
                BoardGameInviteResponsePayload.TYPE,
                BoardGameInviteResponsePayload.STREAM_CODEC,
                BoardGameInviteResponsePayload::handleServer
        );

        registrar.playToClient(
                SyncBoardGamePayload.TYPE,
                SyncBoardGamePayload.STREAM_CODEC,
                SyncBoardGamePayload::handleClient
        );

        registrar.playToServer(
                BoardGameMovePayload.TYPE,
                BoardGameMovePayload.STREAM_CODEC,
                BoardGameMovePayload::handleServer
        );

        registrar.playToServer(
                BoardGameActionPayload.TYPE,
                BoardGameActionPayload.STREAM_CODEC,
                BoardGameActionPayload::handleServer
        );

        registrar.playToServer(
                SetMaidTaskPayload.TYPE,
                SetMaidTaskPayload.STREAM_CODEC,
                SetMaidTaskPayload::handleServer
        );

        registrar.playToClient(
                SyncMaidSpellStatePayload.TYPE,
                SyncMaidSpellStatePayload.STREAM_CODEC,
                SyncMaidSpellStatePayload::handleClient
        );

        registrar.playToServer(
                OpenRemoteMaidInventoryPayload.TYPE,
                OpenRemoteMaidInventoryPayload.STREAM_CODEC,
                OpenRemoteMaidInventoryPayload::handleServer
        );

        registrar.playToClient(
                SyncMasterStatusPayload.TYPE,
                SyncMasterStatusPayload.STREAM_CODEC,
                SyncMasterStatusPayload::handleClient
        );

        registrar.playToClient(
                SyncRitualReflectionPayload.TYPE,
                SyncRitualReflectionPayload.STREAM_CODEC,
                SyncRitualReflectionPayload::handleClient
        );

        registrar.playToServer(
                SendMaidEmojiPayload.TYPE,
                SendMaidEmojiPayload.STREAM_CODEC,
                SendMaidEmojiPayload::handleServer
        );

        registrar.playToClient(
                SyncMaidEmojiPayload.TYPE,
                SyncMaidEmojiPayload.STREAM_CODEC,
                SyncMaidEmojiPayload::handleClient
        );

        registrar.playToServer(
                RequestOpenDiaryPayload.TYPE,
                RequestOpenDiaryPayload.STREAM_CODEC,
                RequestOpenDiaryPayload::handleServer
        );

        registrar.playToClient(
                OpenMaidDiaryPayload.TYPE,
                OpenMaidDiaryPayload.STREAM_CODEC,
                OpenMaidDiaryPayload::handleClient
        );

        registrar.playToServer(
                DiaryActionPayload.TYPE,
                DiaryActionPayload.STREAM_CODEC,
                DiaryActionPayload::handleServer
        );

        registrar.playToServer(
                UpdateMaidVoicePayload.TYPE,
                UpdateMaidVoicePayload.STREAM_CODEC,
                UpdateMaidVoicePayload::handleServer
        );

        registrar.playToClient(
                SyncMaidVoiceBubblePayload.TYPE,
                SyncMaidVoiceBubblePayload.STREAM_CODEC,
                SyncMaidVoiceBubblePayload::handleClient
        );

        registrar.playToClient(
                SyncMaidTtsAudioPayload.TYPE,
                SyncMaidTtsAudioPayload.STREAM_CODEC,
                SyncMaidTtsAudioPayload::handleClient
        );

        registrar.playToServer(
                RequestOpenWishPayload.TYPE,
                RequestOpenWishPayload.STREAM_CODEC,
                RequestOpenWishPayload::handleServer
        );

        registrar.playToClient(
                OpenWishScreenPayload.TYPE,
                OpenWishScreenPayload.STREAM_CODEC,
                OpenWishScreenPayload::handleClient
        );

        registrar.playToServer(
                WishActionPayload.TYPE,
                WishActionPayload.STREAM_CODEC,
                WishActionPayload::handleServer
        );

        registrar.playToServer(
                UpdateMaidFriendlyFirePayload.TYPE,
                UpdateMaidFriendlyFirePayload.STREAM_CODEC,
                UpdateMaidFriendlyFirePayload::handleServer
        );
    }
}
