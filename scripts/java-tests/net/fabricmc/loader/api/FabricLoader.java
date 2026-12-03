package net.fabricmc.loader.api;

import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Minimal test double; this class is compiled only in the isolated registry test harness. */
public final class FabricLoader {
    private static final FabricLoader INSTANCE = new FabricLoader();
    private final Set<String> loadedMods = ConcurrentHashMap.newKeySet();

    private FabricLoader() {
    }

    public static FabricLoader getInstance() {
        return INSTANCE;
    }

    public boolean isModLoaded(String modId) {
        return loadedMods.contains(modId);
    }

    public Path getConfigDir() {
        return Path.of("build", "test-config");
    }

    public void setModLoaded(String modId, boolean loaded) {
        if (loaded) loadedMods.add(modId);
        else loadedMods.remove(modId);
    }
}
