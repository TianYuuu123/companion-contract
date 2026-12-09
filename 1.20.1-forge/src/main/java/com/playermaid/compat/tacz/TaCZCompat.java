package com.playermaid.compat.tacz;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Strictly isolated soft-dependency facade for [TaCZ] Timeless and Classics Zero (1.20.1 Forge).
 * <p>
 * Must NEVER import or reference {@code com.tacz.guns.*} directly in fields, signatures,
 * or imports so that the mod boots cleanly when TaCZ is not installed.
 */
public final class TaCZCompat {

    public static final String TACZ_MOD_ID = "tacz";

    private TaCZCompat() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded(TACZ_MOD_ID);
    }

    public static void registerEvents() {
        if (isLoaded()) {
            TaCZCompatInner.registerEvents();
        }
    }

    public static boolean isGun(ItemStack stack) {
        return isLoaded() && TaCZCompatInner.isGun(stack);
    }

    public static void tickGunTask(ServerPlayer maid, @Nullable ServerPlayer master, long gameTime) {
        if (isLoaded()) {
            TaCZCompatInner.tickGunTask(maid, master, gameTime);
        }
    }

    public static void stopAiming(ServerPlayer maid) {
        if (isLoaded()) {
            TaCZCompatInner.stopAiming(maid);
        }
    }

    public static void clearForPlayer(UUID uuid) {
        if (isLoaded()) {
            TaCZCompatInner.clearForPlayer(uuid);
        }
    }

    public static void clearAll() {
        if (isLoaded()) {
            TaCZCompatInner.clearAll();
        }
    }
}
