import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Where host-side sources live since the restructure. The harness (the former tools/harness) is
 * the gate, the oracles, the census tools, the 1.2.5 boot checks and the StationAPI headless
 * client; smoke runners and trace replay inside oracles/ keep their own budgets.
 */
final class HarnessLayout {
    /** Folders whose top-level sources compile into the gate class path (see gate/Gate.java). */
    static final List<String> GATE_SOURCES = List.of("gate", "gate/pins", "gate/crosscheck",
            "gate/docvalues", "oracles/harness", "oracles/server-simulation", "oracles/protocol",
            "census/subsystems", "census/unreachable");
    /** The former flat tools/harness root: gate sources that name each other by class name. */
    static final List<String> TOP_LEVEL = List.of("gate", "oracles/harness", "oracles/server-simulation",
            "oracles/protocol");
    /** Harness trees. */
    static final List<String> HARNESS = List.of("gate/", "oracles/", "census/", "games/1.2.5/adapters/boot/",
            "loaders/stationapi/headless/");
    /** Trees inside HARNESS that are not harness sources. */
    static final List<String> NOT_HARNESS = List.of("oracles/protocol/runners/", "oracles/protocol/scenarios/",
            "oracles/harness/replay/");
    /** Smoke runners (the former tools/smoke). */
    static final String RUNNERS = "oracles/protocol/runners";
    /** Smoke scenario sources, one folder per smoke; the recorded data stays under evidence/. */
    static final String SCENARIOS = "oracles/protocol/scenarios";
    /** Every host tool tree (the former tools/): harness, runners, replay, loader tools, toolchains. */
    static final List<String> TOOLS = List.of("gate/", "oracles/", "census/", "games/1.2.5/adapters/boot/",
            "loaders/stationapi/headless/", "loaders/tools/", "loaders/packdoctor/", "toolchains/",
            "contracts/tools/");
    /** Game drivers. */
    static final List<String> ADAPTERS = List.of("games/b1.7.3/adapters/client", "games/b1.7.3/adapters/server",
            "loaders/modloader-forge/adapter", "loaders/stationapi/adapter");
    /** Modules whose platform/ folder differs from the module name. */
    static final Map<String, String> PLATFORM = Map.of("api", "engine-api");
    /** Modules that live outside platform/, by module name. */
    static final Map<String, String> PLAYTEST = Map.of("testapi", "playtest/api", "testmodel", "playtest/model",
            "testkit", "playtest/runner", "smoketest", "playtest/await");

    private HarnessLayout() { }

    /** True for a repository path inside the harness. */
    static boolean harness(String relative) {
        return HARNESS.stream().anyMatch(relative::startsWith)
                && NOT_HARNESS.stream().noneMatch(relative::startsWith);
    }

    /** True for a repository path inside a host tool tree. */
    static boolean tool(String relative) {
        return TOOLS.stream().anyMatch(relative::startsWith);
    }

    /** True for a source compiled into the gate class path. */
    static boolean gateSource(String relative) {
        int slash = relative.lastIndexOf('/');
        return relative.endsWith(".java") && slash > 0 && GATE_SOURCES.contains(relative.substring(0, slash));
    }

    /** True for a source in the former flat tools/harness root (see TOP_LEVEL). */
    static boolean topLevel(String relative) {
        int slash = relative.lastIndexOf('/');
        return relative.endsWith(".java") && slash > 0 && TOP_LEVEL.contains(relative.substring(0, slash));
    }

    /** A module's folder: platform/NAME (or its PLATFORM folder), its playtest folder, or modules/NAME. */
    static Path module(Path root, String name) {
        Path platform = root.resolve("platform").resolve(PLATFORM.getOrDefault(name, name));
        if (Files.isDirectory(platform)) return platform;
        String playtest = PLAYTEST.get(name);
        if (playtest != null && Files.isDirectory(root.resolve(playtest))) return root.resolve(playtest);
        return root.resolve("modules").resolve(name);
    }
}
