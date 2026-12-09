package com.playermaid.client.hud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.playermaid.PlayerMaidMod;
import net.minecraft.util.Mth;
import net.neoforged.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Client-side persistent configuration for the Player Maid status HUD
 * (visibility toggle, 3-tier scale preset, and normalized custom anchor position).
 */
public final class PlayerMaidHudConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String CONFIG_FILE_NAME = "companion_contract-hud.json";

    public enum ScalePreset {
        LARGE(1.0F, "gui.companion_contract.hud.scale.large"),
        MEDIUM(0.85F, "gui.companion_contract.hud.scale.medium"),
        SMALL(0.70F, "gui.companion_contract.hud.scale.small");

        private final float scale;
        private final String translationKey;

        ScalePreset(float scale, String translationKey) {
            this.scale = scale;
            this.translationKey = translationKey;
        }

        public float scale() {
            return this.scale;
        }

        public String getTranslationKey() {
            return this.translationKey;
        }

        public ScalePreset next() {
            return switch (this) {
                case LARGE -> MEDIUM;
                case MEDIUM -> SMALL;
                case SMALL -> LARGE;
            };
        }

        public static ScalePreset byName(@Nullable String name) {
            if (name != null) {
                for (ScalePreset preset : values()) {
                    if (preset.name().equalsIgnoreCase(name.trim())) {
                        return preset;
                    }
                }
            }
            return LARGE;
        }
    }

    private static final class ConfigData {
        boolean enabled = true;
        String scalePreset = ScalePreset.LARGE.name();
        boolean customPosition = false;
        double anchorXRatio = 0.5D;
        double anchorYRatio = 0.75D;
    }

    private static volatile boolean loaded = false;
    private static boolean enabled = true;
    private static ScalePreset scalePreset = ScalePreset.LARGE;
    private static boolean customPosition = false;
    private static double anchorXRatio = 0.5D;
    private static double anchorYRatio = 0.75D;

    private PlayerMaidHudConfig() {
    }

    private static Path getConfigPath() {
        return FMLPaths.CONFIGDIR.get().resolve(CONFIG_FILE_NAME);
    }

    public static synchronized void loadIfNeeded() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            Path path = getConfigPath();
            if (!Files.exists(path)) {
                return;
            }
            String json = Files.readString(path, StandardCharsets.UTF_8);
            ConfigData data = GSON.fromJson(json, ConfigData.class);
            if (data != null) {
                enabled = data.enabled;
                scalePreset = ScalePreset.byName(data.scalePreset);
                customPosition = data.customPosition;
                anchorXRatio = sanitizeRatio(data.anchorXRatio, 0.5D);
                anchorYRatio = sanitizeRatio(data.anchorYRatio, 0.75D);
            }
        } catch (Exception e) {
            PlayerMaidMod.LOGGER.warn("Failed to load {}, falling back to defaults: {}", CONFIG_FILE_NAME, e.getMessage());
            resetToDefaultsInMemory();
        }
    }

    public static synchronized void save() {
        loaded = true;
        try {
            Path path = getConfigPath();
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            ConfigData data = new ConfigData();
            data.enabled = enabled;
            data.scalePreset = scalePreset.name();
            data.customPosition = customPosition;
            data.anchorXRatio = anchorXRatio;
            data.anchorYRatio = anchorYRatio;
            Files.writeString(path, GSON.toJson(data), StandardCharsets.UTF_8);
        } catch (Exception e) {
            PlayerMaidMod.LOGGER.warn("Failed to save {}: {}", CONFIG_FILE_NAME, e.getMessage());
        }
    }

    private static void resetToDefaultsInMemory() {
        enabled = true;
        scalePreset = ScalePreset.LARGE;
        customPosition = false;
        anchorXRatio = 0.5D;
        anchorYRatio = 0.75D;
    }

    private static double sanitizeRatio(double value, double fallback) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return fallback;
        }
        return Mth.clamp(value, 0.0D, 1.0D);
    }

    public static boolean isEnabled() {
        loadIfNeeded();
        return enabled;
    }

    public static synchronized void setEnabled(boolean value) {
        loadIfNeeded();
        enabled = value;
        save();
    }

    public static ScalePreset getScalePreset() {
        loadIfNeeded();
        return scalePreset;
    }

    public static float getScaleFactor() {
        loadIfNeeded();
        return scalePreset.scale();
    }

    public static synchronized void setScalePreset(@Nullable ScalePreset preset) {
        loadIfNeeded();
        scalePreset = preset != null ? preset : ScalePreset.LARGE;
        save();
    }

    public static synchronized ScalePreset cycleScalePreset() {
        loadIfNeeded();
        scalePreset = scalePreset.next();
        save();
        return scalePreset;
    }

    public static boolean isCustomPosition() {
        loadIfNeeded();
        return customPosition;
    }

    public static double getAnchorXRatio() {
        loadIfNeeded();
        return anchorXRatio;
    }

    public static double getAnchorYRatio() {
        loadIfNeeded();
        return anchorYRatio;
    }

    public static synchronized void setCustomPosition(double xRatio, double yRatio) {
        loadIfNeeded();
        customPosition = true;
        anchorXRatio = sanitizeRatio(xRatio, 0.5D);
        anchorYRatio = sanitizeRatio(yRatio, 0.75D);
        save();
    }

    public static synchronized void resetPosition() {
        loadIfNeeded();
        customPosition = false;
        anchorXRatio = 0.5D;
        anchorYRatio = 0.75D;
        save();
    }
}
