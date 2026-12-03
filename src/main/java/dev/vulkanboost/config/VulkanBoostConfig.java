package dev.vulkanboost.config;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Stores the first-party VulkanBoost settings.
 * Unsupported or malformed files are preserved rather than silently overwritten.
 */
public final class VulkanBoostConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("VulkanBoost");
    private static final Path CONFIG_FILE = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("vulkanboost.properties");

    private static boolean showHints = true;
    private static boolean memoryAssistEnabled;
    private static int memoryThresholdPercent = 85;
    private static boolean readOnly;

    private VulkanBoostConfig() {
    }

    public static void load() {
        ConfigPersistence.LoadResult result = ConfigPersistence.load(CONFIG_FILE);
        ConfigPersistence.Settings settings = result.settings();
        showHints = settings.showHints();
        memoryAssistEnabled = settings.memoryAssistEnabled();
        memoryThresholdPercent = settings.memoryThresholdPercent();
        readOnly = !result.writable();

        if (result.status() == ConfigPersistence.Status.MISSING) {
            save();
        } else if (result.status() == ConfigPersistence.Status.INVALID) {
            LOGGER.warn("VulkanBoost configuration is read-only. Defaults will be used; file preserved. {}",
                    result.detail());
        }
    }

    public static boolean showHints() {
        return showHints;
    }

    public static void setShowHints(boolean enabled) {
        showHints = enabled;
        save();
    }

    public static boolean memoryAssistEnabled() {
        return memoryAssistEnabled;
    }

    public static void setMemoryAssistEnabled(boolean enabled) {
        memoryAssistEnabled = enabled;
        save();
    }

    public static int memoryThresholdPercent() {
        return memoryThresholdPercent;
    }

    public static void setMemoryThresholdPercent(int threshold) {
        if (threshold < 70 || threshold > 95) {
            throw new IllegalArgumentException("Memory pressure threshold must be between 70 and 95.");
        }
        memoryThresholdPercent = threshold;
        save();
    }

    public static void resetToDefaults() {
        ConfigPersistence.Settings defaults = ConfigPersistence.Settings.defaults();
        showHints = defaults.showHints();
        memoryAssistEnabled = defaults.memoryAssistEnabled();
        memoryThresholdPercent = defaults.memoryThresholdPercent();
        save();
    }

    private static void save() {
        if (readOnly) {
            LOGGER.warn("VulkanBoost settings changed for this session, but the existing config is read-only.");
            return;
        }

        try {
            ConfigPersistence.save(CONFIG_FILE, new ConfigPersistence.Settings(
                    showHints, memoryAssistEnabled, memoryThresholdPercent
            ));
        } catch (IOException exception) {
            LOGGER.error("Could not save VulkanBoost settings to {}.", CONFIG_FILE, exception);
        }
    }
}
