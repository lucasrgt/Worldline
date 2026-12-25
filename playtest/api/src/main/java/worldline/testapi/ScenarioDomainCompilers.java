package worldline.testapi;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import worldline.testmodel.CompiledScenario;
import worldline.testmodel.EvidenceScenario;
import worldline.testmodel.ScenarioAction;

/** Domain compilers for rendering, worldgen, saves, protocol, and mod probes. */
final class ScenarioDomainCompilers {
    /** The cases of evidence/b1.7.3/vanilla/saves/index.txt, in its order. */
    static final Set<String> SAVES_CASES = new LinkedHashSet<String>(Arrays.asList(
            "fresh-world", "fresh-world-stop", "scripted-world", "scripted-world-stop",
            "roundtrip-reload", "roundtrip-reload-stop", "autosave-unload-reload",
            "level-dat-old-missing", "level-dat-old-corrupt", "corrupt-region-recovery",
            "chunk-unload-save-reload", "nether-regions", "nether-regions-reload",
            "multi-player-sessions", "session-lock-contention", "alpha-to-mcregion-convert",
            "maps-worldsaveddata", "maps-worldsaveddata-reload", "tile-entities-edge-values",
            "tile-entities-edge-reload", "level-dat-atomic-swap", "region-edge-limits",
            "region-cache-eviction", "all-entities-roundtrip", "all-entities-reload",
            "nbt-edge-and-guards", "maps-bounds-and-sync", "night-fight-at-4096"));
    private static final Set<String> RENDER_DIRECTIVES = new HashSet<String>(Arrays.asList(
            "armor", "hotbar", "inv", "chest-item", "furnace-item", "craft-item",
            "furnace-state", "fill", "block", "sign", "spawner", "mob", "drop",
            "minecart", "boat", "arrow", "painting"));
    private static final Set<String> PROBE_LOADERS = new HashSet<String>(Arrays.asList(
            "modloadermp", "stationapi"));
    private static final Set<String> PROBE_MODS = new HashSet<String>(Arrays.asList(
            "worldline-probe", "worldline"));

    private ScenarioDomainCompilers() {
    }

    static CompiledScenario compileRendering(EvidenceScenario scenario) {
        String sceneName = scenario.option("scene", scenario.name());
        String world = scenario.option("world", "overworld");
        long seed = ScenarioCompiler.parseLong(scenario.option("seed", "17320110707"), "seed");
        int preload = ScenarioCompiler.parseNonNegativeInt(
                scenario.option("preload", "6"), "preload");
        String camera = scenario.option("camera", "0.5 ~2.0 0.5 0.0 0.0");
        String graphics = scenario.option("graphics", "fancy");
        if (!"fancy".equals(graphics) && !"fast".equals(graphics)) {
            throw new IllegalArgumentException("graphics must be fancy or fast: " + graphics);
        }
        StringBuilder out = new StringBuilder();
        out.append("render-scene 1\n");
        out.append("name ").append(sceneName).append('\n');
        out.append("world ").append(world).append('\n');
        out.append("seed ").append(seed).append('\n');
        out.append("preload ").append(preload).append('\n');
        out.append("camera ").append(camera).append('\n');
        out.append("graphics ").append(graphics).append('\n');
        out.append("render-distance ").append(scenario.option("render-distance", "1"))
                .append('\n');
        out.append("gui-scale ").append(scenario.option("gui-scale", "2")).append('\n');
        out.append("time ").append(scenario.option("time", "1500")).append('\n');
        out.append("weather ").append(scenario.option("weather", "clear")).append('\n');
        out.append("partial-ticks ").append(scenario.option("partial-ticks", "0.0"))
                .append('\n');
        out.append("ticks ").append(scenario.option("ticks", "20")).append('\n');
        out.append("screen ").append(scenario.option("screen", "none")).append('\n');
        appendOptional(out, scenario, "hide-gui");
        appendOptional(out, scenario, "health");
        appendOptional(out, scenario, "air");
        appendOptional(out, scenario, "held");
        for (ScenarioAction step : scenario.steps()) {
            if (step.isTicked() || !RENDER_DIRECTIVES.contains(step.op())) {
                throw new IllegalArgumentException(
                        "invalid rendering step: " + step.formatLine());
            }
            out.append(step.op());
            for (String arg : step.args()) {
                out.append(' ').append(arg);
            }
            out.append('\n');
        }
        Map<String, String> meta = new LinkedHashMap<String, String>();
        meta.put("scene", sceneName);
        meta.put("seed", Long.toString(seed));
        return new CompiledScenario(scenario.name(), scenario.domain(), scenario.variant(),
                "render-scene 1", "scene", out.toString(), meta);
    }

    static CompiledScenario compileWorldgen(EvidenceScenario scenario) {
        String mode = scenario.option("mode", "origin-halo");
        if (!"origin-halo".equals(mode) && !"real-start".equals(mode)) {
            throw new IllegalArgumentException(
                    "worldgen mode must be origin-halo or real-start: " + mode);
        }
        long seed = ScenarioCompiler.parseLong(scenario.option("seed", "17320110707"), "seed");
        int dimension = Integer.parseInt(scenario.option("dimension", "0").trim());
        if (dimension != 0 && dimension != -1) {
            throw new IllegalArgumentException("worldgen dimension must be 0 or -1: " + dimension);
        }
        StringBuilder out = new StringBuilder();
        out.append("worldgen-spec 1\n");
        out.append("name ").append(scenario.name()).append('\n');
        out.append("mode ").append(mode).append('\n');
        out.append("seed ").append(seed).append('\n');
        out.append("dimension ").append(dimension).append('\n');
        for (ScenarioAction step : scenario.steps()) {
            if (step.isTicked()) {
                throw new IllegalArgumentException(
                        "worldgen does not accept ticked steps: " + step.formatLine());
            }
            out.append(step.op());
            for (String arg : step.args()) {
                out.append(' ').append(arg);
            }
            out.append('\n');
        }
        Map<String, String> meta = new LinkedHashMap<String, String>();
        meta.put("mode", mode);
        meta.put("seed", Long.toString(seed));
        meta.put("dimension", Integer.toString(dimension));
        meta.put("oracle.command", "real-start".equals(mode)
                ? "real-start " + seed : "run " + seed + " " + dimension);
        return new CompiledScenario(scenario.name(), scenario.domain(), scenario.variant(),
                "worldgen-spec 1", "worldgen", out.toString(), meta);
    }

    static CompiledScenario compileSaves(EvidenceScenario scenario) {
        String caseName = scenario.option("case", "fresh-world");
        if (!SAVES_CASES.contains(caseName)) {
            throw new IllegalArgumentException("unsupported saves case: " + caseName);
        }
        StringBuilder out = new StringBuilder();
        out.append("saves-spec 1\n");
        out.append("name ").append(scenario.name()).append('\n');
        out.append("case ").append(caseName).append('\n');
        for (ScenarioAction step : scenario.steps()) {
            if (step.isTicked()) {
                throw new IllegalArgumentException(
                        "saves spec does not accept ticked steps: " + step.formatLine());
            }
            out.append(step.op());
            for (String arg : step.args()) {
                out.append(' ').append(arg);
            }
            out.append('\n');
        }
        Map<String, String> meta = new LinkedHashMap<String, String>();
        meta.put("case", caseName);
        return new CompiledScenario(scenario.name(), scenario.domain(), scenario.variant(),
                "saves-spec 1", "saves", out.toString(), meta);
    }

    static CompiledScenario compileProtocol(EvidenceScenario scenario) {
        String mode = scenario.option("mode", "record");
        if (!"record".equals(mode) && !"verify".equals(mode)) {
            throw new IllegalArgumentException("protocol mode must be record or verify: " + mode);
        }
        StringBuilder out = new StringBuilder();
        out.append("protocol-spec 1\n");
        out.append("name ").append(scenario.name()).append('\n');
        out.append("mode ").append(mode).append('\n');
        for (ScenarioAction step : scenario.steps()) {
            out.append(step.formatLine()).append('\n');
        }
        Map<String, String> meta = new LinkedHashMap<String, String>();
        meta.put("mode", mode);
        return new CompiledScenario(scenario.name(), scenario.domain(), scenario.variant(),
                "protocol-spec 1", "protocol", out.toString(), meta);
    }

    static CompiledScenario compileProbe(EvidenceScenario scenario) {
        String loader = scenario.variant().loader();
        if (!PROBE_LOADERS.contains(loader)) {
            throw new IllegalArgumentException("unsupported probe loader: " + loader);
        }
        List<String> mods = scenario.variant().mods();
        for (String mod : mods) {
            if (!PROBE_MODS.contains(mod)) {
                throw new IllegalArgumentException(
                        "only first-party probe mods are supported in probe-spec 1: " + mod);
            }
        }
        String side = scenario.option("side", "server");
        if (!"server".equals(side) && !"client".equals(side) && !"all".equals(side)) {
            throw new IllegalArgumentException("probe side must be server, client, or all: " + side);
        }
        int runs = ScenarioCompiler.parsePositiveInt(scenario.option("runs", "2"), "runs");
        if (runs > 4) {
            throw new IllegalArgumentException("probe runs must be 1..4: " + runs);
        }
        StringBuilder out = new StringBuilder();
        out.append("probe-spec 1\n");
        out.append("name ").append(scenario.name()).append('\n');
        out.append("game ").append(scenario.gameVersion()).append('\n');
        out.append("variant ").append(scenario.variant().id()).append('\n');
        out.append("domain ").append(scenario.domain().id()).append('\n');
        out.append("loader ").append(loader).append('\n');
        out.append("side ").append(side).append('\n');
        out.append("runs ").append(runs).append('\n');
        for (ScenarioAction step : scenario.steps()) {
            out.append(step.formatLine()).append('\n');
        }
        Map<String, String> meta = new LinkedHashMap<String, String>();
        meta.put("loader", loader);
        meta.put("side", side);
        meta.put("runs", Integer.toString(runs));
        return new CompiledScenario(scenario.name(), scenario.domain(), scenario.variant(),
                "probe-spec 1", "probe", out.toString(), meta);
    }

    private static void appendOptional(StringBuilder out, EvidenceScenario scenario, String key) {
        String value = scenario.option(key);
        if (value != null) {
            out.append(key).append(' ').append(value).append('\n');
        }
    }
}
