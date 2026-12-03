package dev.vulkanboost.config;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Dependency-free regression tests for config persistence and safe file preservation. */
public final class ConfigPersistenceSelfTest {
    private static int checks;

    private ConfigPersistenceSelfTest() {
    }

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("vulkanboost-config-test");
        try {
            missingFileUsesDefaultsAndCanBeCreated(directory.resolve("new/config.properties"));
            settingsRoundTrip(directory.resolve("roundtrip.properties"));
            newerSchemaIsPreserved(directory.resolve("newer.properties"));
            malformedValuesArePreserved(directory.resolve("malformed.properties"));
            resetDefaultsArePersisted(directory.resolve("reset.properties"));
        } finally {
            try (var files = Files.walk(directory)) {
                files.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                    try { Files.deleteIfExists(path); } catch (Exception ignored) { }
                });
            }
        }
        System.out.println("ConfigPersistence: " + checks + " checks passed.");
    }

    private static void missingFileUsesDefaultsAndCanBeCreated(Path file) throws Exception {
        var result = ConfigPersistence.load(file);
        check(result.status() == ConfigPersistence.Status.MISSING, "missing file is detected");
        check(result.writable(), "missing file is writable");
        check(result.settings().equals(ConfigPersistence.Settings.defaults()), "defaults are selected");
        ConfigPersistence.save(file, result.settings());
        check(Files.isRegularFile(file), "missing file can be created");
        check(ConfigPersistence.load(file).status() == ConfigPersistence.Status.LOADED, "created file loads");
    }

    private static void settingsRoundTrip(Path file) throws Exception {
        var settings = new ConfigPersistence.Settings(false, true, 92);
        ConfigPersistence.save(file, settings);
        var result = ConfigPersistence.load(file);
        check(result.status() == ConfigPersistence.Status.LOADED, "saved settings load");
        check(result.writable(), "valid file remains writable");
        check(result.settings().equals(settings), "all settings survive round trip");
    }

    private static void newerSchemaIsPreserved(Path file) throws Exception {
        String original = "schemaVersion=99\npanel.showHints=false\n";
        Files.writeString(file, original, StandardCharsets.UTF_8);
        var result = ConfigPersistence.load(file);
        check(result.status() == ConfigPersistence.Status.INVALID, "newer schema is rejected");
        check(!result.writable(), "newer schema becomes read-only");
        check(result.settings().equals(ConfigPersistence.Settings.defaults()), "newer schema falls back to defaults");
        check(Files.readString(file).equals(original), "newer schema file is not overwritten");
    }

    private static void malformedValuesArePreserved(Path file) throws Exception {
        String original = "schemaVersion=1\npanel.showHints=perhaps\nmemory.autoReduceDistances=false\nmemory.pressureThresholdPercent=85\n";
        Files.writeString(file, original, StandardCharsets.UTF_8);
        var result = ConfigPersistence.load(file);
        check(result.status() == ConfigPersistence.Status.INVALID, "malformed value is rejected");
        check(!result.writable(), "malformed file becomes read-only");
        check(Files.readString(file).equals(original), "malformed file is not overwritten");

        Path outOfRange = file.resolveSibling("out-of-range.properties");
        String invalidThreshold = "schemaVersion=1\npanel.showHints=true\nmemory.autoReduceDistances=false\nmemory.pressureThresholdPercent=99\n";
        Files.writeString(outOfRange, invalidThreshold, StandardCharsets.UTF_8);
        check(ConfigPersistence.load(outOfRange).status() == ConfigPersistence.Status.INVALID,
                "out-of-range threshold is rejected");
        check(Files.readString(outOfRange).equals(invalidThreshold), "out-of-range file is preserved");
    }

    private static void resetDefaultsArePersisted(Path file) throws Exception {
        ConfigPersistence.save(file, new ConfigPersistence.Settings(false, true, 90));
        ConfigPersistence.save(file, ConfigPersistence.Settings.defaults());
        check(ConfigPersistence.load(file).settings().equals(ConfigPersistence.Settings.defaults()),
                "reset defaults are persisted");
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
        checks++;
    }
}
