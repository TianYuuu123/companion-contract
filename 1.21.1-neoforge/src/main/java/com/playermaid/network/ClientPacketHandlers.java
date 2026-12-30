package com.playermaid.network;

import com.playermaid.attachment.MaidRelationData;
import com.playermaid.attachment.ModAttachments;
import com.playermaid.client.MaidSpellClientCache;
import com.playermaid.client.render.PlayerMaidEmojiRenderer;
import com.playermaid.client.render.WaterMirrorRenderer;
import com.playermaid.client.sound.PlayerMaidVoiceClient;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.client.gui.AbstractBoardGameScreen;
import com.playermaid.client.gui.BoardGameInviteScreen;
import com.playermaid.client.gui.CChessGameScreen;
import com.playermaid.client.gui.ContractRequestScreen;
import com.playermaid.client.gui.GomokuGameScreen;
import com.playermaid.client.gui.MaidDiaryScreen;
import com.playermaid.client.gui.MaidRosterScreen;
import com.playermaid.client.gui.StarWishScreen;
import com.playermaid.client.gui.WChessGameScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Isolated client-only handlers to prevent loading client classes on dedicated servers.
 */
public final class ClientPacketHandlers {

    public record MasterStatusSnapshot(
            boolean online,
            boolean sameDimension,
            double masterX,
            double masterY,
            double masterZ,
            ResourceLocation masterDimension,
            int recentDeathCount,
            boolean hasDreamCatCrystal,
            int reviveChancePercent,
            int reviveInvulnSeconds,
            int reviveRecoverSeconds,
            boolean muted
    ) {
    }

    @Nullable
    private static volatile MasterStatusSnapshot latestMasterStatus;

    private static final Map<UUID, MaidRelationData> CLIENT_RELATION_CACHE = new ConcurrentHashMap<>();

    private ClientPacketHandlers() {
    }

    @Nullable
    public static MasterStatusSnapshot getMasterStatus() {
        return latestMasterStatus;
    }

    public static boolean isLocalPlayerMuted() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !MaidRelationManager.getRelation(mc.player).hasMaster()) {
            return false;
        }
        MasterStatusSnapshot status = latestMasterStatus;
        return status != null && status.muted();
    }

    public static void clearMasterStatus() {
        latestMasterStatus = null;
    }

    @Nullable
    public static MaidRelationData getCachedRelation(UUID playerUuid) {
        return playerUuid != null ? CLIENT_RELATION_CACHE.get(playerUuid) : null;
    }

    public static void clearRelationCache() {
        CLIENT_RELATION_CACHE.clear();
    }

    public static boolean hasCachedPlayerMaidForMaster(UUID masterUuid) {
        if (masterUuid == null) {
            return false;
        }
        for (Map.Entry<UUID, MaidRelationData> entry : CLIENT_RELATION_CACHE.entrySet()) {
            UUID maidUuid = entry.getKey();
            MaidRelationData rel = entry.getValue();
            if (maidUuid != null && !maidUuid.equals(masterUuid) && rel != null
                    && rel.masterUuid().map(masterUuid::equals).orElse(false)) {
                return true;
            }
        }
        return false;
    }

    public static void handleSyncMaidRelation(SyncMaidRelationPayload payload) {
        if (payload.playerUuid() != null) {
            if (payload.relation().hasMaster()) {
                CLIENT_RELATION_CACHE.put(payload.playerUuid(), payload.relation());
            } else {
                CLIENT_RELATION_CACHE.remove(payload.playerUuid());
            }
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        Entity entity = payload.entityId() >= 0 ? level.getEntity(payload.entityId()) : null;
        if (entity == null && payload.playerUuid() != null) {
            entity = level.getPlayerByUUID(payload.playerUuid());
        }
        if (entity instanceof Player player) {
            player.setData(ModAttachments.MAID_RELATION, payload.relation());
        }
    }

    public static void handleOpenContractRequest(OpenContractRequestPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new ContractRequestScreen(
                payload.masterUuid(),
                payload.masterName(),
                payload.timeoutSeconds()
        ));
    }

    public static void handleOpenMaidRoster(OpenMaidRosterPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MaidRosterScreen rosterScreen) {
            rosterScreen.refreshData(payload);
        } else {
            mc.setScreen(new MaidRosterScreen(payload));
        }
    }

    public static void handleOpenBoardGameInvite(OpenBoardGameInvitePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new BoardGameInviteScreen(payload));
    }

    public static void handleSyncBoardGame(SyncBoardGamePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AbstractBoardGameScreen boardScreen && boardScreen.matchesBoard(payload)) {
            boardScreen.updateState(payload);
            return;
        }
        if (payload.openScreen()) {
            AbstractBoardGameScreen screen = switch (payload.gameType()) {
                case GOMOKU -> new GomokuGameScreen(payload);
                case CCHESS -> new CChessGameScreen(payload);
                case WCHESS -> new WChessGameScreen(payload);
            };
            mc.setScreen(screen);
        }
    }

    public static void handleSyncMaidSpellState(SyncMaidSpellStatePayload payload) {
        MaidSpellClientCache.update(
                payload.entityId(),
                payload.haloStyle(),
                payload.waterWalk(),
                payload.lavaWalk()
        );
    }

    public static void handleSyncMasterStatus(SyncMasterStatusPayload payload) {
        latestMasterStatus = new MasterStatusSnapshot(
                payload.online(),
                payload.sameDimension(),
                payload.masterX(),
                payload.masterY(),
                payload.masterZ(),
                payload.masterDimension(),
                payload.recentDeathCount(),
                payload.hasDreamCatCrystal(),
                payload.reviveChancePercent(),
                payload.reviveInvulnSeconds(),
                payload.reviveRecoverSeconds(),
                payload.muted()
        );
    }

    public static void handleSyncRitualReflection(SyncRitualReflectionPayload payload) {
        WaterMirrorRenderer.updateRitualState(payload);
    }

    public static void handleSyncMaidEmoji(SyncMaidEmojiPayload payload) {
        PlayerMaidEmojiRenderer.showEmoji(payload);
    }

    public static void handleSyncMaidVoiceBubble(SyncMaidVoiceBubblePayload payload) {
        PlayerMaidVoiceClient.handleVoiceBubble(payload);
    }

    public static void handleSyncMaidTtsAudio(SyncMaidTtsAudioPayload payload) {
        PlayerMaidVoiceClient.handleTtsAudio(payload);
    }

    public static void handleOpenMaidDiary(OpenMaidDiaryPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MaidDiaryScreen diaryScreen && diaryScreen.isForMaid(payload.maidUuid())) {
            diaryScreen.refreshData(payload);
        } else {
            net.minecraft.client.gui.screens.Screen parent = mc.screen instanceof MaidRosterScreen ? mc.screen : null;
            mc.setScreen(new MaidDiaryScreen(payload, parent));
        }
    }

    public static void handleOpenWishScreen(OpenWishScreenPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof StarWishScreen wishScreen) {
            wishScreen.refreshData(payload);
        } else {
            net.minecraft.client.gui.screens.Screen parent = mc.screen instanceof MaidRosterScreen ? mc.screen : null;
            mc.setScreen(new StarWishScreen(payload, parent));
        }
    }
}
