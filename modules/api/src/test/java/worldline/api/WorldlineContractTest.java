package worldline.api;

final class WorldlineContractTest {
    private WorldlineContractTest() {}

    static void run() {
        if (WorldlineContract.all().size() != 40
                || WorldlineContract.require("trace-divergence") != WorldlineContract.TRACE_DIVERGENCE
                || !WorldlineContract.MOD_LOADING.subject().contains("mod loading")
                || WorldlineContract.require("scenario-coverage") != WorldlineContract.SCENARIO_COVERAGE
                || WorldlineContract.require("runtime-census") != WorldlineContract.RUNTIME_CENSUS
                || WorldlineContract.require("ui-action-equivalence")
                        != WorldlineContract.UI_ACTION_EQUIVALENCE
                || WorldlineContract.require("logical-item-reference")
                        != WorldlineContract.LOGICAL_ITEM_REFERENCE
                || WorldlineContract.require("state-world-differential")
                        != WorldlineContract.STATE_WORLD_DIFFERENTIAL
                || WorldlineContract.require("stationapi-world-controls")
                        != WorldlineContract.STATIONAPI_WORLD_CONTROLS
                || WorldlineContract.require("stationapi-runtime-provider")
                        != WorldlineContract.STATIONAPI_RUNTIME_PROVIDER
                || WorldlineContract.require("legacy-loader-runtime-provider")
                        != WorldlineContract.LEGACY_LOADER_RUNTIME_PROVIDER
                || WorldlineContract.require("testkit-runtime") != WorldlineContract.TESTKIT_RUNTIME
                || WorldlineContract.require("testkit-external-maturity")
                        != WorldlineContract.TESTKIT_EXTERNAL_MATURITY)
            throw new AssertionError("TestKit contract catalog drifted");
        try { WorldlineContract.require("aero-frame-census");
            throw new AssertionError("removed Aero contract still resolves"); }
        catch (IllegalArgumentException expected) { }
        try { WorldlineContract.all().clear(); throw new AssertionError("mutable TestKit contract catalog"); }
        catch (UnsupportedOperationException expected) { }
        try { WorldlineContract.require("m5-reproduction-bundle");
            throw new AssertionError("progress ID accepted as TestKit contract"); }
        catch (IllegalArgumentException expected) { }
    }
}
