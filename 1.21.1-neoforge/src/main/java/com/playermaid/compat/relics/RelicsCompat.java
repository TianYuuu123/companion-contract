package com.playermaid.compat.relics;

import com.playermaid.PlayerMaidMod;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Soft-dependency safety shields for Relics (1.21.1):
 * 1. Injects "minecraft:player" into Relics' Hunting Belt revival entity blacklist via pure reflection
 *    (no compile/runtime reference to OctoLib or Relics classes) so player maids are never captured
 *    as PetBone drops on death.
 * 2. Strips the "relics:hunting_belt_bone_drop" persistent tag at HIGHEST priority in LivingDropsEvent
 *    as a secondary failsafe so Hunting Belt can never clear a player's death drops.
 */
public final class RelicsCompat {

    private static final String PLAYER_ENTITY_ID = "minecraft:player";
    private static final String BONE_DROP_TAG = "relics:hunting_belt_bone_drop";
    private static final String RELICS_CONFIGS_CLASS = "it.hurts.sskirillss.relics.init.RelicsConfigs";

    private static boolean initialized = false;

    private RelicsCompat() {
    }

    public static void init(IEventBus modEventBus) {
        if (initialized) {
            return;
        }
        initialized = true;
        modEventBus.addListener(RelicsCompat::onLoadComplete);
        NeoForge.EVENT_BUS.addListener(RelicsCompat::onServerStarting);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, RelicsCompat::onLivingDrops);
        PlayerMaidMod.LOGGER.info("Registered Relics Hunting Belt player-drop safety shields");
    }

    private static void onLoadComplete(FMLLoadCompleteEvent event) {
        event.enqueueWork(RelicsCompat::ensurePlayerInRevivalBlacklist);
    }

    private static void onServerStarting(ServerStartingEvent event) {
        ensurePlayerInRevivalBlacklist();
    }

    /**
     * Shield 2: Clears Relics' bone-drop marker on players at HIGHEST priority before Relics'
     * LivingDropsEvent handler can execute {@code event.getDrops().clear()}.
     */
    public static void onLivingDrops(LivingDropsEvent event) {
        if (event.getEntity() instanceof Player player
                && player.getPersistentData().getBoolean(BONE_DROP_TAG)) {
            player.getPersistentData().remove(BONE_DROP_TAG);
            PlayerMaidMod.LOGGER.debug("Cleared '{}' tag on player {} to protect death drops",
                    BONE_DROP_TAG, player.getGameProfile().getName());
        }
    }

    /**
     * Shield 1: Pure-reflection injection of "minecraft:player" into
     * {@code RelicsConfigs.RELICS_CONFIG.getHuntingBeltRevivalEntitiesBlacklist()}.
     */
    @SuppressWarnings("unchecked")
    private static void ensurePlayerInRevivalBlacklist() {
        try {
            Class<?> cfgHolder = Class.forName(RELICS_CONFIGS_CLASS);
            Field configField = cfgHolder.getField("RELICS_CONFIG");
            Object configObj = configField.get(null);
            if (configObj == null) {
                PlayerMaidMod.LOGGER.warn("RelicsConfigs.RELICS_CONFIG was null; skipping Hunting Belt blacklist patch");
                return;
            }

            Class<?> configClass = configObj.getClass();
            Method getter = configClass.getMethod("getHuntingBeltRevivalEntitiesBlacklist");
            Object rawList = getter.invoke(configObj);

            if (rawList instanceof List<?> existing) {
                if (existing.contains(PLAYER_ENTITY_ID)) {
                    return;
                }
                try {
                    ((List<String>) existing).add(PLAYER_ENTITY_ID);
                    PlayerMaidMod.LOGGER.info("Added '{}' to Relics Hunting Belt revival blacklist", PLAYER_ENTITY_ID);
                    return;
                } catch (UnsupportedOperationException immutableEx) {
                    List<String> mutable = new ArrayList<>();
                    for (Object elem : existing) {
                        if (elem != null) {
                            mutable.add(elem.toString());
                        }
                    }
                    mutable.add(PLAYER_ENTITY_ID);
                    Method setter = configClass.getMethod("setHuntingBeltRevivalEntitiesBlacklist", List.class);
                    setter.invoke(configObj, mutable);
                    PlayerMaidMod.LOGGER.info("Replaced immutable Relics Hunting Belt revival blacklist with '{}'", PLAYER_ENTITY_ID);
                    return;
                }
            }

            List<String> fresh = new ArrayList<>();
            fresh.add(PLAYER_ENTITY_ID);
            Method setter = configClass.getMethod("setHuntingBeltRevivalEntitiesBlacklist", List.class);
            setter.invoke(configObj, fresh);
            PlayerMaidMod.LOGGER.info("Initialized Relics Hunting Belt revival blacklist with '{}'", PLAYER_ENTITY_ID);
        } catch (Throwable t) {
            PlayerMaidMod.LOGGER.warn("Could not patch Relics Hunting Belt revival blacklist (fallback LivingDropsEvent shield remains active): {}",
                    t.toString());
        }
    }
}
