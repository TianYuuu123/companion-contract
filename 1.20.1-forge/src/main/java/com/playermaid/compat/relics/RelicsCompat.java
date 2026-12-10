package com.playermaid.compat.relics;

import net.minecraftforge.fml.ModList;

/**
 * Strictly isolated soft-dependency facade for [Relics] ({@code relics}).
 * <p>
 * Must NEVER import or reference {@code it.hurts.*} in imports, fields, or method signatures
 * so that the mod boots cleanly when Relics is not installed.
 */
public final class RelicsCompat {

    public static final String MOD_ID = "relics";

    private RelicsCompat() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded(MOD_ID);
    }

    public static void registerEvents() {
        if (isLoaded()) {
            RelicsCompatInner.registerEvents();
        }
    }
}
