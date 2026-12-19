package com.example.fixmod;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class FixModConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("fixmod.json");
    private static FixModConfig instance;

    public boolean aimbotEnabled = true;
    public boolean autoHitEnabled = true;
    public double reach = 3.5;
    public double searchRadius = 24.0;

    private FixModConfig() {}

    public static synchronized FixModConfig get() {
        if (instance == null) load();
        return instance;
    }

    public static synchronized void load() {
        try {
            if (Files.isRegularFile(PATH)) {
                FixModConfig loaded = GSON.fromJson(Files.readString(PATH), FixModConfig.class);
                if (loaded != null) instance = loaded;
            }
        } catch (Exception exception) {
            System.err.println("[FixMod] Could not read config: " + exception.getMessage());
        }
        if (instance == null) instance = new FixModConfig();
        save();
    }

    public static synchronized void save() {
        try {
            Files.createDirectories(PATH.getParent());
            Path temp = PATH.resolveSibling(PATH.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(instance));
            Files.move(temp, PATH, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException exception) {
            System.err.println("[FixMod] Could not save config: " + exception.getMessage());
        }
    }

    public static String role() {
        return System.getProperty("fixmod.role", "FIX").trim().toUpperCase(java.util.Locale.ROOT);
    }

    public static boolean isFix() { return "FIX".equals(role()); }
    public static boolean isClean() { return "CLEAN".equals(role()); }
}
