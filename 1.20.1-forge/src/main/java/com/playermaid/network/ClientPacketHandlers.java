package com.playermaid.network;

import com.playermaid.capability.MaidRelationData;
import com.playermaid.capability.PlayerMaidCapability;
import com.playermaid.client.MaidSpellClientCache;
import com.playermaid.client.gui.AbstractBoardGameScreen;
import com.playermaid.client.gui.BoardGameInviteScreen;
import com.playermaid.client.gui.CChessGameScreen;
import com.playermaid.client.gui.ContractRequestScreen;
import com.playermaid.client.gui.GomokuGameScreen;
import com.playermaid.client.gui.MaidDiaryScreen;
import com.playermaid.client.gui.MaidRosterScreen;
import com.playermaid.client.gui.StarWishScreen;
import com.playermaid.client.gui.WChessGameScreen;
import com.playermaid.client.render.PlayerMaidEmojiRenderer;
import com.playermaid.client.render.WaterMirrorRenderer;
import com.playermaid.client.sound.PlayerMaidVoiceClient;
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

    public static void handleSyncMaidRelation(SyncMaidRelationPacket packet) {
        if (packet.playerUuid() != null) {
            if (packet.relation().hasMaster()) {
                CLIENT_RELATION_CACHE.put(packet.playerUuid(), packet.relation());
            } else {
                CLIENT_RELATION_CACHE.remove(packet.playerUuid());
            }
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        Entity entity = packet.entityId() >= 0 ? level.getEntity(packet.entityId()) : null;
        if (entity == null && packet.playerUuid() != null) {
            entity = level.getPlayerByUUID(packet.playerUuid());
        }
        if (entity instanceof Player player) {
            PlayerMaidCapability.setRelation(player, packet.relation());
        }
    }

    public static void handleOpenContractRequest(OpenContractRequestPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new ContractRequestScreen(
                packet.masterUuid(),
                packet.masterName(),
                packet.timeoutSeconds()
        ));
    }

    public static void handleOpenMaidRoster(OpenMaidRosterPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MaidRosterScreen rosterScreen) {
            rosterScreen.refreshData(packet);
        } else {
            mc.setScreen(new MaidRosterScreen(packet));
        }
    }

    public static void handleOpenBoardGameInvite(OpenBoardGameInvitePacket packet) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new BoardGameInviteScreen(packet));
    }

    public static void handleSyncBoardGame(SyncBoardGamePacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AbstractBoardGameScreen boardScreen && boardScreen.matchesBoard(packet)) {
            boardScreen.updateState(packet);
            return;
        }
        if (packet.openScreen()) {
            AbstractBoardGameScreen screen = switch (packet.gameType()) {
                case GOMOKU -> new GomokuGameScreen(packet);
                case CCHESS -> new CChessGameScreen(packet);
                case WCHESS -> new WChessGameScreen(packet);
            };
            mc.setScreen(screen);
        }
    }

    public static void handleSyncMasterStatus(SyncMasterStatusPacket packet) {
        latestMasterStatus = new MasterStatusSnapshot(
                packet.online(),
                packet.sameDimension(),
                packet.masterX(),
                packet.masterY(),
                packet.masterZ(),
                packet.masterDimension(),
                packet.recentDeathCount(),
                packet.hasDreamCatCrystal(),
                packet.reviveChancePercent(),
                packet.reviveInvulnSeconds(),
                packet.reviveRecoverSeconds(),
                packet.muted()
        );
    }

    public static void handleSyncRitualReflection(SyncRitualReflectionPacket packet) {
        WaterMirrorRenderer.updateRitualState(packet);
    }

    public static void handleSyncMaidSpellState(SyncMaidSpellStatePacket packet) {
        MaidSpellClientCache.update(
                packet.entityId(),
                packet.haloStyle(),
                packet.waterWalk(),
                packet.lavaWalk()
        );
    }

    public static void handleSyncMaidEmoji(SyncMaidEmojiPacket packet) {
        PlayerMaidEmojiRenderer.showEmoji(
                packet.playerUuid(),
                packet.emojiTexture(),
                packet.durationTicks()
        );
    }

    public static void handleOpenMaidDiary(OpenMaidDiaryPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MaidDiaryScreen diaryScreen && diaryScreen.isForMaid(packet.maidUuid())) {
            diaryScreen.refreshData(packet);
        } else {
            net.minecraft.client.gui.screens.Screen parent = mc.screen instanceof MaidRosterScreen ? mc.screen : null;
            mc.setScreen(new MaidDiaryScreen(packet, parent));
        }
    }

    public static void handleSyncMaidVoiceBubble(SyncMaidVoiceBubblePacket packet) {
        PlayerMaidVoiceClient.handleVoiceBubble(packet);
    }

    public static void handleSyncMaidTtsAudio(SyncMaidTtsAudioPacket packet) {
        PlayerMaidVoiceClient.handleTtsAudio(packet);
    }

    public static void handleOpenWishScreen(OpenWishScreenPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof StarWishScreen wishScreen) {
            wishScreen.refreshData(packet);
        } else {
            net.minecraft.client.gui.screens.Screen parent = mc.screen instanceof MaidRosterScreen ? mc.screen : null;
            mc.setScreen(new StarWishScreen(packet, parent));
        }
    }
}
