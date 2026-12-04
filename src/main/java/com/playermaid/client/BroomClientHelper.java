package com.playermaid.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Isolated client-only helper for EntityBroomMixin to avoid loading Minecraft classes on dedicated servers.
 */
public final class BroomClientHelper {

    private BroomClientHelper() {
    }

    public static boolean isLocalPlayerNotRiding(Entity vehicle) {
        Player localPlayer = Minecraft.getInstance().player;
        return localPlayer != null && !vehicle.hasPassenger(localPlayer);
    }
}
