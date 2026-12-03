package dev.vulkanboost.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * Dependency-free, testable persistence for VulkanBoost's own settings.
 * Unsupported or malformed files are never overwritten automatically.
 */
public final class ConfigPersistence {
    private static final int CURRENT_SCHEMA_VERSION = 1;
    private static final String SHOW_HINTS_KEY = "panel.showHints";
    private static final String MEMORY_ASSIST_KEY = "memory.autoReduceDistances";
    private static final String MEMORY_THRESHOLD_KEY = "memory.pressureThresholdPercent";

    public enum Status {
        MISSING,
        LOADED,
        INVALID
    }

    public record Settings(boolean showHints, boolean memoryAssistEnabled, int memoryThresholdPercent) {
        public Settings {
            if (memoryThresholdPercent < 70 || memoryThresholdPercent > 95) {
                throw new IllegalArgumentException("Memory threshold must be between 70 and 95.");
            }
        }

        public static Settings defaults() {
            return new Settings(true, false, 85);
        }
    }

    public record LoadResult(Settings settings, boolean writable, Status status, String detail) {
    }

    private ConfigPersistence() {
    }

    public static LoadResult load(Path file) {
        if (!Files.exists(file)) {
            return new LoadResult(Settings.defaults(), true, Status.MISSING, "Configuration file does not exist.");
        }

        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException | IllegalArgumentException exception) {
            return invalid("Could not read configuration: " + exception.getMessage());
        }

        String schemaValue = properties.getProperty("schemaVersion", "1");
        final int schemaVersion;
        try {
            schemaVersion = Integer.parseInt(schemaValue);
        } catch (NumberFormatException exception) {
            return invalid("Invalid schema version: " + schemaValue);
        }

        if (schemaVersion != CURRENT_SCHEMA_VERSION) {
            return invalid("Unsupported schema version: " + schemaVersion);
        }

        String showHintsValue = properties.getProperty(SHOW_HINTS_KEY, "true");
        String memoryAssistValue = properties.getProperty(MEMORY_ASSIST_KEY, "false");
        String thresholdValue = properties.getProperty(MEMORY_THRESHOLD_KEY, "85");
        if (!isBoolean(showHintsValue) || !isBoolean(memoryAssistValue)) {
            return invalid("A boolean setting has an invalid value.");
        }

        final int threshold;
        try {
            threshold = Integer.parseInt(thresholdValue);
        } catch (NumberFormatException exception) {
            return invalid("Memory threshold is not an integer.");
        }
        if (threshold < 70 || threshold > 95) {
            return invalid("Memory threshold must be between 70 and 95.");
        }

        Settings settings = new Settings(
                Boolean.parseBoolean(showHintsValue),
                Boolean.parseBoolean(memoryAssistValue),
                threshold
        );
        return new LoadResult(settings, true, Status.LOADED, "Configuration loaded.");
    }

    public static void save(Path file, Settings settings) throws IOException {
        Properties properties = new Properties();
        properties.setProperty("schemaVersion", Integer.toString(CURRENT_SCHEMA_VERSION));
        properties.setProperty(SHOW_HINTS_KEY, Boolean.toString(settings.showHints()));
        properties.setProperty(MEMORY_ASSIST_KEY, Boolean.toString(settings.memoryAssistEnabled()));
        properties.setProperty(MEMORY_THRESHOLD_KEY, Integer.toString(settings.memoryThresholdPercent()));

        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temporaryFile = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            try (Writer writer = Files.newBufferedWriter(temporaryFile, StandardCharsets.UTF_8)) {
                properties.store(writer, "VulkanBoost configuration");
            }
            try {
                Files.move(temporaryFile, file,
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporaryFile, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            try {
                Files.deleteIfExists(temporaryFile);
            } catch (IOException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            throw exception;
        }
    }

    private static boolean isBoolean(String value) {
        return "true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value);
    }

    private static LoadResult invalid(String detail) {
        return new LoadResult(Settings.defaults(), false, Status.INVALID, detail);
    }
}
