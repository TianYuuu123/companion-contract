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
        boolean keepFavorabilityOnRelease = true;
        boolean diaryDefaultUseAi = false;
        String diaryAiSiteId = "";
        String diaryAiModel = "";
        String diaryAiStylePrompt = "";
    }

    private static volatile boolean loaded = false;
    private static volatile boolean treatPlayerMaidAsOwnable = true;
    private static volatile boolean treatSelfContractAsOwnable = true;
    private static volatile boolean keepFavorabilityOnRelease = true;
    private static volatile boolean diaryDefaultUseAi = false;
    private static volatile String diaryAiSiteId = "";
    private static volatile String diaryAiModel = "";
    private static volatile String diaryAiStylePrompt = "";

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
                    keepFavorabilityOnRelease = data.keepFavorabilityOnRelease;
                    diaryDefaultUseAi = data.diaryDefaultUseAi;
                    diaryAiSiteId = data.diaryAiSiteId == null ? "" : data.diaryAiSiteId.trim();
                    diaryAiModel = data.diaryAiModel == null ? "" : data.diaryAiModel.trim();
                    diaryAiStylePrompt = data.diaryAiStylePrompt == null ? "" : data.diaryAiStylePrompt.trim();
                }
            } catch (Exception e) {
                PlayerMaidMod.LOGGER.warn("Failed to load {}, falling back to defaults: {}", CONFIG_FILE_NAME, e.getMessage());
                treatPlayerMaidAsOwnable = true;
                treatSelfContractAsOwnable = true;
                keepFavorabilityOnRelease = true;
                diaryDefaultUseAi = false;
                diaryAiSiteId = "";
                diaryAiModel = "";
                diaryAiStylePrompt = "";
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
            data.keepFavorabilityOnRelease = keepFavorabilityOnRelease;
            data.diaryDefaultUseAi = diaryDefaultUseAi;
            data.diaryAiSiteId = diaryAiSiteId;
            data.diaryAiModel = diaryAiModel;
            data.diaryAiStylePrompt = diaryAiStylePrompt;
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

    public static boolean isKeepFavorabilityOnRelease() {
        loadIfNeeded();
        return keepFavorabilityOnRelease;
    }

    public static boolean isDiaryDefaultUseAi() {
        loadIfNeeded();
        return diaryDefaultUseAi;
    }

    public static String getDiaryAiSiteId() {
        loadIfNeeded();
        return diaryAiSiteId;
    }

    public static String getDiaryAiModel() {
        loadIfNeeded();
        return diaryAiModel;
    }

    public static String getDiaryAiStylePrompt() {
        loadIfNeeded();
        return diaryAiStylePrompt;
    }
}
