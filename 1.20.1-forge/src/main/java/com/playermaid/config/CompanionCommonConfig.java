package com.playermaid.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.playermaid.PlayerMaidMod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Common JSON configuration controlling cross-mod summon/ownable identity behavior
 * for contracted player maids and Water Mirror self-contracted players.
 */
public final class CompanionCommonConfig {

    private static final String FILE_NAME = "companion_contract-common.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static volatile boolean loaded = false;
    private static volatile boolean treatPlayerMaidAsOwnable = true;
    private static volatile boolean treatSelfContractAsOwnable = true;
    private static volatile boolean keepFavorabilityOnRelease = true;
    private static volatile boolean diaryDefaultUseAi = false;
    private static volatile String diaryAiSiteId = "";
    private static volatile String diaryAiModel = "";
    private static volatile String diaryAiStylePrompt = "";
    private static volatile String voiceTtsSiteId = "";
    private static volatile String voiceTtsModel = "";
    private static volatile boolean wishExpireFavorabilityPenalty = true;
    private static volatile int wishExpireMinutes = 180;

    private CompanionCommonConfig() {
    }

    private static final class SerializedConfig {
        boolean treatPlayerMaidAsOwnable = true;
        boolean treatSelfContractAsOwnable = true;
        boolean keepFavorabilityOnRelease = true;
        boolean diaryDefaultUseAi = false;
        String diaryAiSiteId = "";
        String diaryAiModel = "";
        String diaryAiStylePrompt = "";
        String voiceTtsSiteId = "";
        String voiceTtsModel = "";
        Boolean wishExpireFavorabilityPenalty = true;
        Integer wishExpireMinutes = 180;
    }

    private static Path getConfigPath() {
        return FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
    }

    public static synchronized void loadIfNeeded() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path path = getConfigPath();
        if (!Files.exists(path)) {
            writeDefaultFile(path);
            return;
        }
        boolean needsRewrite = false;
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            SerializedConfig parsed = GSON.fromJson(reader, SerializedConfig.class);
            if (parsed != null) {
                treatPlayerMaidAsOwnable = parsed.treatPlayerMaidAsOwnable;
                treatSelfContractAsOwnable = parsed.treatSelfContractAsOwnable;
                keepFavorabilityOnRelease = parsed.keepFavorabilityOnRelease;
                diaryDefaultUseAi = parsed.diaryDefaultUseAi;
                diaryAiSiteId = parsed.diaryAiSiteId == null ? "" : parsed.diaryAiSiteId.trim();
                diaryAiModel = parsed.diaryAiModel == null ? "" : parsed.diaryAiModel.trim();
                diaryAiStylePrompt = parsed.diaryAiStylePrompt == null ? "" : parsed.diaryAiStylePrompt.trim();
                voiceTtsSiteId = parsed.voiceTtsSiteId == null ? "" : parsed.voiceTtsSiteId.trim();
                voiceTtsModel = parsed.voiceTtsModel == null ? "" : parsed.voiceTtsModel.trim();
                if (parsed.wishExpireFavorabilityPenalty == null) {
                    wishExpireFavorabilityPenalty = true;
                    needsRewrite = true;
                } else {
                    wishExpireFavorabilityPenalty = parsed.wishExpireFavorabilityPenalty;
                }
                if (parsed.wishExpireMinutes == null) {
                    wishExpireMinutes = 180;
                    needsRewrite = true;
                } else {
                    int clamped = Math.max(1, Math.min(1440, parsed.wishExpireMinutes));
                    if (clamped != parsed.wishExpireMinutes) {
                        needsRewrite = true;
                    }
                    wishExpireMinutes = clamped;
                }
            } else {
                needsRewrite = true;
            }
        } catch (IOException | JsonParseException e) {
            PlayerMaidMod.LOGGER.warn("Failed to read common config {}, falling back to defaults: {}", path, e.getMessage());
            treatPlayerMaidAsOwnable = true;
            treatSelfContractAsOwnable = true;
            keepFavorabilityOnRelease = true;
            diaryDefaultUseAi = false;
            diaryAiSiteId = "";
            diaryAiModel = "";
            diaryAiStylePrompt = "";
            voiceTtsSiteId = "";
            voiceTtsModel = "";
            wishExpireFavorabilityPenalty = true;
            wishExpireMinutes = 180;
        }
        if (needsRewrite) {
            writeDefaultFile(path);
        }
    }

    private static void writeDefaultFile(Path path) {
        SerializedConfig defaults = new SerializedConfig();
        defaults.treatPlayerMaidAsOwnable = treatPlayerMaidAsOwnable;
        defaults.treatSelfContractAsOwnable = treatSelfContractAsOwnable;
        defaults.keepFavorabilityOnRelease = keepFavorabilityOnRelease;
        defaults.diaryDefaultUseAi = diaryDefaultUseAi;
        defaults.diaryAiSiteId = diaryAiSiteId;
        defaults.diaryAiModel = diaryAiModel;
        defaults.diaryAiStylePrompt = diaryAiStylePrompt;
        defaults.voiceTtsSiteId = voiceTtsSiteId;
        defaults.voiceTtsModel = voiceTtsModel;
        defaults.wishExpireFavorabilityPenalty = wishExpireFavorabilityPenalty;
        defaults.wishExpireMinutes = wishExpireMinutes;
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                GSON.toJson(defaults, writer);
            }
        } catch (IOException e) {
            PlayerMaidMod.LOGGER.warn("Failed to write default common config {}: {}", path, e.getMessage());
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

    public static String getVoiceTtsSiteId() {
        loadIfNeeded();
        return voiceTtsSiteId;
    }

    public static String getVoiceTtsModel() {
        loadIfNeeded();
        return voiceTtsModel;
    }

    public static boolean isWishExpireFavorabilityPenalty() {
        loadIfNeeded();
        return wishExpireFavorabilityPenalty;
    }

    public static int getWishExpireMinutes() {
        loadIfNeeded();
        return wishExpireMinutes;
    }

    public static long getWishExpireTicks() {
        loadIfNeeded();
        return (long) wishExpireMinutes * 1200L;
    }
}
