package com.playermaid.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.playermaid.PlayerMaidMod;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Common persistent configuration for Touhou Little Maid: Companion Contract.
 * Stored at {@code config/companion_contract-common.json}.
 */
public final class CompanionCommonConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String CONFIG_FILE_NAME = "companion_contract-common.json";

    private static final class ConfigData {
        boolean treatPlayerMaidAsOwnable = true;
        boolean treatSelfContractAsOwnable = true;
    }

    private static volatile boolean loaded = false;
    private static volatile boolean treatPlayerMaidAsOwnable = true;
    private static volatile boolean treatSelfContractAsOwnable = true;

    private CompanionCommonConfig() {
    }

    private static Path getConfigPath() {
        return FMLPaths.CONFIGDIR.get().resolve(CONFIG_FILE_NAME);
    }

    public static void loadIfNeeded() {
        if (loaded) {
            return;
        }
        synchronized (CompanionCommonConfig.class) {
            if (loaded) {
                return;
            }
            loaded = true;
            try {
                Path path = getConfigPath();
                if (!Files.exists(path)) {
                    save();
                    return;
                }
                String json = Files.readString(path, StandardCharsets.UTF_8);
                ConfigData data = GSON.fromJson(json, ConfigData.class);
                if (data != null) {
                    treatPlayerMaidAsOwnable = data.treatPlayerMaidAsOwnable;
                    treatSelfContractAsOwnable = data.treatSelfContractAsOwnable;
                }
            } catch (Exception e) {
                PlayerMaidMod.LOGGER.warn("Failed to load {}, falling back to defaults: {}", CONFIG_FILE_NAME, e.getMessage());
                treatPlayerMaidAsOwnable = true;
                treatSelfContractAsOwnable = true;
            }
        }
    }

    public static synchronized void save() {
        try {
            Path path = getConfigPath();
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            ConfigData data = new ConfigData();
            data.treatPlayerMaidAsOwnable = treatPlayerMaidAsOwnable;
            data.treatSelfContractAsOwnable = treatSelfContractAsOwnable;
            Files.writeString(path, GSON.toJson(data), StandardCharsets.UTF_8);
        } catch (Exception e) {
            PlayerMaidMod.LOGGER.warn("Failed to save {}: {}", CONFIG_FILE_NAME, e.getMessage());
        }
    }

    public static boolean isTreatPlayerMaidAsOwnable() {
        loadIfNeeded();
        return treatPlayerMaidAsOwnable;
    }

    public static boolean isTreatSelfContractAsOwnable() {
        loadIfNeeded();
        return treatSelfContractAsOwnable;
    }
}
