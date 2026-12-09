package com.playermaid.client.hud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.playermaid.PlayerMaidMod;
import net.minecraft.util.Mth;
import net.minecraftforge.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Client-side JSON configuration for the player maid status HUD
 * (enable/disable toggle, 3-step scale presets, and optional custom screen position).
 */
public final class PlayerMaidHudConfig {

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
            ScalePreset[] values = values();
            return values[(this.ordinal() + 1) % values.length];
        }

        public static ScalePreset byName(@Nullable String name) {
            if (name == null || name.isBlank()) {
                return LARGE;
            }
            try {
                return ScalePreset.valueOf(name.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return LARGE;
            }
        }
    }

    private static final String FILE_NAME = "companion_contract-hud.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final double DEFAULT_ANCHOR_X = 0.5D;
    private static final double DEFAULT_ANCHOR_Y = 0.75D;

    private static boolean loaded = false;
    private static boolean enabled = true;
    private static ScalePreset scalePreset = ScalePreset.LARGE;
    private static boolean customPosition = false;
    private static double anchorXRatio = DEFAULT_ANCHOR_X;
    private static double anchorYRatio = DEFAULT_ANCHOR_Y;

    private PlayerMaidHudConfig() {
    }

    private static final class SerializedConfig {
        boolean enabled = true;
        String scalePreset = ScalePreset.LARGE.name();
        boolean customPosition = false;
        double anchorXRatio = DEFAULT_ANCHOR_X;
        double anchorYRatio = DEFAULT_ANCHOR_Y;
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
            return;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            SerializedConfig parsed = GSON.fromJson(reader, SerializedConfig.class);
            if (parsed != null) {
                enabled = parsed.enabled;
                scalePreset = ScalePreset.byName(parsed.scalePreset);
                customPosition = parsed.customPosition;
                anchorXRatio = sanitizeRatio(parsed.anchorXRatio, DEFAULT_ANCHOR_X);
                anchorYRatio = sanitizeRatio(parsed.anchorYRatio, DEFAULT_ANCHOR_Y);
            }
        } catch (IOException | JsonParseException e) {
            PlayerMaidMod.LOGGER.warn("Failed to read HUD config {}, falling back to defaults: {}", path, e.getMessage());
            resetToDefaultsInMemory();
        }
    }

    public static synchronized void save() {
        loadIfNeeded();
        SerializedConfig out = new SerializedConfig();
        out.enabled = enabled;
        out.scalePreset = scalePreset.name();
        out.customPosition = customPosition;
        out.anchorXRatio = anchorXRatio;
        out.anchorYRatio = anchorYRatio;

        Path path = getConfigPath();
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                GSON.toJson(out, writer);
            }
        } catch (IOException e) {
            PlayerMaidMod.LOGGER.warn("Failed to write HUD config {}: {}", path, e.getMessage());
        }
    }

    private static void resetToDefaultsInMemory() {
        enabled = true;
        scalePreset = ScalePreset.LARGE;
        customPosition = false;
        anchorXRatio = DEFAULT_ANCHOR_X;
        anchorYRatio = DEFAULT_ANCHOR_Y;
    }

    private static double sanitizeRatio(double value, double fallback) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Mth.clamp(value, 0.0D, 1.0D);
    }

    public static boolean isEnabled() {
        loadIfNeeded();
        return enabled;
    }

    public static void setEnabled(boolean value) {
        loadIfNeeded();
        enabled = value;
        save();
    }

    public static ScalePreset getScalePreset() {
        loadIfNeeded();
        return scalePreset;
    }

    public static float getScaleFactor() {
        return getScalePreset().scale();
    }

    public static void setScalePreset(@Nullable ScalePreset preset) {
        loadIfNeeded();
        scalePreset = preset == null ? ScalePreset.LARGE : preset;
        save();
    }

    public static ScalePreset cycleScalePreset() {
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

    public static void setCustomPosition(double xRatio, double yRatio) {
        loadIfNeeded();
        customPosition = true;
        anchorXRatio = sanitizeRatio(xRatio, DEFAULT_ANCHOR_X);
        anchorYRatio = sanitizeRatio(yRatio, DEFAULT_ANCHOR_Y);
        save();
    }

    public static void resetPosition() {
        loadIfNeeded();
        customPosition = false;
        anchorXRatio = DEFAULT_ANCHOR_X;
        anchorYRatio = DEFAULT_ANCHOR_Y;
        save();
    }
}
