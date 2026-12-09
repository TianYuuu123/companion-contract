package com.playermaid.compat.maidspell;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;

import java.util.UUID;

/**
 * Strictly isolated soft-dependency facade for [Touhou Little Maid: Spell] ({@code touhou_little_maid_spell}).
 * <p>
 * Must NEVER import or reference {@code com.github.yimeng261.maidspell.*} in imports, fields,
 * or method signatures so that the mod runs cleanly when MaidSpell is not installed.
 */
public final class MaidSpellCompat {

    public static final String MOD_ID = "touhou_little_maid_spell";

    public record DreamCatHudStatus(
            boolean equipped,
            int chancePercent,
            int invulnSeconds,
            int recoverSeconds
    ) {
        public static final DreamCatHudStatus UNEQUIPPED = new DreamCatHudStatus(false, -1, 0, 0);
    }

    private MaidSpellCompat() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded(MOD_ID);
    }

    public static void registerEvents() {
        if (isLoaded()) {
            MaidSpellBaubleCompat.registerEvents();
        }
    }

    public static void registerClientEvents(IEventBus modEventBus) {
        if (isLoaded()) {
            MaidSpellClientCompat.registerClientEvents(modEventBus);
        }
    }

    public static void onMaidFeedMaster(ServerPlayer maid, ServerPlayer master) {
        if (isLoaded()) {
            MaidSpellBaubleCompat.onMaidFeedMaster(maid, master);
        }
    }

    public static boolean canRemoteOpenInventory(Player viewer, Player maid) {
        return isLoaded() && MaidSpellBaubleCompat.canRemoteOpenInventory(viewer, maid);
    }

    public static boolean hasEnderPocket(Player maid) {
        return isLoaded() && MaidSpellBaubleCompat.hasEnderPocket(maid);
    }

    public static DreamCatHudStatus getDreamCatHudStatus(ServerPlayer maid) {
        return isLoaded() ? MaidSpellBaubleCompat.getDreamCatHudStatus(maid) : DreamCatHudStatus.UNEQUIPPED;
    }

    public static void syncStateForPlayer(ServerPlayer player) {
        if (isLoaded()) {
            MaidSpellBaubleCompat.syncStateForPlayer(player, true);
        }
    }

    public static void syncStateToViewer(ServerPlayer target, ServerPlayer viewer) {
        if (isLoaded()) {
            MaidSpellBaubleCompat.syncStateToViewer(target, viewer);
        }
    }

    public static void onRelationCleared(ServerPlayer maid) {
        if (isLoaded()) {
            MaidSpellBaubleCompat.onRelationCleared(maid);
        }
    }

    public static void clearForPlayer(UUID uuid) {
        if (isLoaded()) {
            MaidSpellBaubleCompat.clearForPlayer(uuid);
        }
    }

    public static void clearAll() {
        if (isLoaded()) {
            MaidSpellBaubleCompat.clearAll();
        }
    }
}
