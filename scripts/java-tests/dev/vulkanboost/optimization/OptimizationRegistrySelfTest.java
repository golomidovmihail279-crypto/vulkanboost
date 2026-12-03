package dev.vulkanboost.optimization;

/** Dependency-free tests for registry gating and adapter failure behavior. */
public final class OptimizationRegistrySelfTest {
    private static int checks;

    private static final class FakeAdapter implements OptimizationAdapter {
        boolean installed = true;
        boolean supported = true;
        boolean enabled;
        boolean failProbe;
        boolean failRead;

        @Override public String id() { return "test-mod"; }
        @Override public boolean isInstalled() {
            if (failProbe) throw new LinkageError("missing upstream class");
            return installed;
        }
        @Override public boolean isSupported() {
            if (failProbe) throw new IllegalStateException("missing upstream API");
            return supported;
        }
        @Override public boolean isEnabled() {
            if (failRead) throw new IllegalStateException("upstream API changed");
            return enabled;
        }
        @Override public void setEnabled(boolean value) {
            if (failRead) throw new LinkageError("upstream setter disappeared");
            enabled = value;
        }
    }

    private OptimizationRegistrySelfTest() {
    }

    public static void main(String[] args) throws Exception {
        installedAndSupportedAdapterCanToggle();
        absentOrUnsupportedAdapterIsReadOnly();
        brokenOptionalApiFailsClosed();
        unadaptedBundledModRemainsReadOnly();
        realAdaptersFailClosedWhenUpstreamClassesAreMissing();
        System.out.println("OptimizationRegistry: " + checks + " checks passed.");
    }

    private static void installedAndSupportedAdapterCanToggle() throws Exception {
        FakeAdapter adapter = new FakeAdapter();
        OptimizationRegistry.Entry entry = entry(adapter);
        check(entry.isInstalled(), "installed adapter is detected");
        check(entry.canToggle(), "supported adapter can toggle");
        check(!entry.isEnabled(), "initial disabled state is read");
        entry.setEnabled(true);
        check(entry.isEnabled(), "enabled state is applied");
        entry.setEnabled(false);
        check(!entry.isEnabled(), "disabled state is applied");
    }

    private static void absentOrUnsupportedAdapterIsReadOnly() {
        FakeAdapter absent = new FakeAdapter();
        absent.installed = false;
        OptimizationRegistry.Entry absentEntry = entry(absent);
        check(!absentEntry.isInstalled(), "absent mod is detected");
        check(!absentEntry.canToggle(), "absent mod cannot toggle");
        check(!absentEntry.isEnabled(), "absent mod reports disabled");

        FakeAdapter unsupported = new FakeAdapter();
        unsupported.supported = false;
        check(!entry(unsupported).canToggle(), "unsupported API cannot toggle");
    }

    private static void brokenOptionalApiFailsClosed() throws ReflectiveOperationException {
        FakeAdapter brokenProbe = new FakeAdapter();
        brokenProbe.failProbe = true;
        OptimizationRegistry.Entry probeEntry = entry(brokenProbe);
        check(!probeEntry.isInstalled(), "linkage failure during probe is contained");
        check(!probeEntry.canToggle(), "broken API cannot toggle");

        FakeAdapter brokenRead = new FakeAdapter();
        brokenRead.failRead = true;
        OptimizationRegistry.Entry readEntry = entry(brokenRead);
        check(!readEntry.isEnabled(), "runtime API failure reports disabled");
        try {
            readEntry.setEnabled(true);
            throw new AssertionError("broken setter should fail");
        } catch (IllegalStateException expected) {
            check(true, "broken setter is converted to a safe error");
        }
    }

    private static void unadaptedBundledModRemainsReadOnly() throws ReflectiveOperationException {
        var loader = net.fabricmc.loader.api.FabricLoader.getInstance();
        loader.setModLoaded("test-read-only", true);
        OptimizationRegistry.Entry entry = new OptimizationRegistry.Entry(
                "test-read-only", "title", "description", "read_only", null
        );
        check(entry.isInstalled(), "unadapted component presence is detected");
        check(!entry.canToggle(), "unadapted component remains read-only");
        check(!entry.isEnabled(), "unadapted component is never reported as controllable");
        try {
            entry.setEnabled(true);
            throw new AssertionError("unadapted component should not toggle");
        } catch (IllegalStateException expected) {
            check(true, "unadapted component toggle is rejected");
        }
    }

    private static void realAdaptersFailClosedWhenUpstreamClassesAreMissing() {
        var loader = net.fabricmc.loader.api.FabricLoader.getInstance();

        loader.setModLoaded("dynamic_fps", false);
        DynamicFpsAdapter dynamicFps = new DynamicFpsAdapter();
        check(!dynamicFps.isInstalled(), "Dynamic FPS absence is detected");
        check(!dynamicFps.isSupported(), "Dynamic FPS absent API is unsupported");

        loader.setModLoaded("dynamic_fps", true);
        check(dynamicFps.isInstalled(), "Dynamic FPS presence is detected");
        check(!dynamicFps.isSupported(), "missing Dynamic FPS API class fails closed");
        check(!new OptimizationRegistry.Entry("dynamic_fps", "title", "description", "status", dynamicFps)
                .canToggle(), "Dynamic FPS cannot toggle without its expected API");

        loader.setModLoaded("cullleaves", true);
        CullLeavesAdapter cullLeaves = new CullLeavesAdapter();
        check(cullLeaves.isInstalled(), "Cull Leaves presence is detected");
        check(!cullLeaves.isSupported(), "missing Cull Leaves API class fails closed");
        check(!new OptimizationRegistry.Entry("cullleaves", "title", "description", "status", cullLeaves)
                .canToggle(), "Cull Leaves cannot toggle without its expected API");
    }

    private static OptimizationRegistry.Entry entry(OptimizationAdapter adapter) {
        return new OptimizationRegistry.Entry("test-mod", "title", "description", "status", adapter);
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
        checks++;
    }
}
