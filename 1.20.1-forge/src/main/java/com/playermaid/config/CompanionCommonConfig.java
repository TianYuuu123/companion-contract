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

    private CompanionCommonConfig() {
    }

    private static final class SerializedConfig {
        boolean treatPlayerMaidAsOwnable = true;
        boolean treatSelfContractAsOwnable = true;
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
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            SerializedConfig parsed = GSON.fromJson(reader, SerializedConfig.class);
            if (parsed != null) {
                treatPlayerMaidAsOwnable = parsed.treatPlayerMaidAsOwnable;
                treatSelfContractAsOwnable = parsed.treatSelfContractAsOwnable;
            }
        } catch (IOException | JsonParseException e) {
            PlayerMaidMod.LOGGER.warn("Failed to read common config {}, falling back to defaults: {}", path, e.getMessage());
            treatPlayerMaidAsOwnable = true;
            treatSelfContractAsOwnable = true;
        }
    }

    private static void writeDefaultFile(Path path) {
        SerializedConfig defaults = new SerializedConfig();
        defaults.treatPlayerMaidAsOwnable = treatPlayerMaidAsOwnable;
        defaults.treatSelfContractAsOwnable = treatSelfContractAsOwnable;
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
}
