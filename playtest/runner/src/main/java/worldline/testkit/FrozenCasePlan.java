package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import worldline.testapi.ScenarioCompiler;
import worldline.testapi.Scenarios;
import worldline.testmodel.CompiledScenario;
import worldline.testmodel.EvidenceDomain;
import worldline.testmodel.VariantSpec;

/**
 * How one frozen case runs: its input, its recorder, and why it cannot run alone when it cannot. A script case
 * runs the frozen script itself, so its trace has the frozen hash byte for byte.
 */
record FrozenCasePlan(CompiledScenario input, Path file, OfficialRecorder recorder, String skipped) {
    static FrozenCasePlan of(Path root, FrozenCase item, Path runDir) throws IOException {
        return switch (item.domain()) {
            case "server-simulation" -> script(root, item, EvidenceDomain.SERVER_SIMULATION, runDir);
            case "lighting" -> script(root, item, EvidenceDomain.LIGHTING, runDir);
            case "client-simulation", "client-seams" -> client(root, item, runDir);
            case "saves" -> spec(root, runDir, scenario(item, EvidenceDomain.SAVES).option("case", item.name()));
            case "rendering" -> scene(root, item, runDir);
            case "worldgen" -> terrain(root, item, runDir);
            case "wire" -> wire(root, item, runDir);
            case "realtime" -> skip("time bands need the whole run: java oracles/realtime/RealtimeOracle.java verify");
            default -> skip("no recorder runs one case of " + item.domain());
        };
    }

    private static FrozenCasePlan script(Path root, FrozenCase item, EvidenceDomain domain, Path runDir)
            throws IOException {
        Path script = beside(root, item, ".script");
        CompiledScenario input = compiled(domain, script);
        return new FrozenCasePlan(input, script, OfficialRecorder.of(root, input, script, runDir), null);
    }

    private static FrozenCasePlan client(Path root, FrozenCase item, Path runDir) throws IOException {
        String stem = stem(item);
        if (item.source().contains("/window/")) {
            return new FrozenCasePlan(null, null, new OfficialRecorder(EvidenceDomain.CLIENT_SIMULATION,
                    List.of("oracles/client-simulation/ClientLockstep.java", "window-verify:" + stem), Map.of(),
                    null), null);
        }
        FrozenCasePlan plan = script(root, item, EvidenceDomain.CLIENT_SIMULATION, runDir);
        String selector = item.domain().equals("client-seams") ? "seams:" + stem
                : item.source().contains("/connect/") ? "connect:" + stem : null;
        return selector == null ? plan : new FrozenCasePlan(plan.input, plan.file,
                OfficialRecorder.client(root, selector, stem, Map.of()), null);
    }

    private static FrozenCasePlan scene(Path root, FrozenCase item, Path runDir) throws IOException {
        if (item.name().equals("client-options")) { // a list of settings, not a scene
            return new FrozenCasePlan(null, null, new OfficialRecorder(EvidenceDomain.RENDERING,
                    List.of("oracles/rendering/RenderOracle.java", "options-verify"), Map.of(), null), null);
        }
        Path scene = root.resolve("oracles/rendering/scenes/" + item.name() + ".scene");
        CompiledScenario input = compiled(EvidenceDomain.RENDERING, scene);
        return new FrozenCasePlan(input, scene, OfficialRecorder.of(root, input, scene, runDir), null);
    }

    /** The name is SUITE.SEED-NAME.dimensionN; the seed is in the seed list of the suite. */
    private static FrozenCasePlan terrain(Path root, FrozenCase item, Path runDir) throws IOException {
        String suite = stem(item).replaceAll("-?digests$", "");
        String rest = item.name().substring(stem(item).length() + 1);
        int dot = rest.lastIndexOf(".dimension");
        String name = rest.substring(0, dot), dimension = rest.substring(dot + ".dimension".length());
        if (suite.equals("targeted")) {
            return skip("its region needs the whole run: java oracles/worldgen/TerrainOracle.java verify");
        }
        boolean start = suite.equals("real-start");
        if (start) {
            name = name.replaceFirst("^(nether-)?real-start-", "");
        }
        Path seeds = root.resolve(item.source()).resolveSibling(suite.isEmpty() ? "seeds.txt" : suite + "-seeds.txt");
        for (String line : Files.readAllLines(seeds, StandardCharsets.UTF_8)) {
            String[] part = line.trim().split("\\s+");
            if (part.length == 2 && part[0].equals(name)) {
                return spec(root, runDir, scenario(item, EvidenceDomain.WORLDGEN).option("seed", part[1])
                        .option("mode", start ? "real-start" : "origin-halo").option("dimension", dimension));
            }
        }
        throw new IllegalStateException("no seed named " + name + " in " + seeds);
    }

    private static FrozenCasePlan wire(Path root, FrozenCase item, Path runDir) throws IOException {
        String kind = stem(item);
        if (kind.equals("replay-world-state")) {
            return skip("a replay needs its own run: java oracles/wire/WireOracle.java replay-verify");
        }
        String folder = Path.of(item.source()).getParent().getFileName().toString();
        CompiledScenario input = ScenarioCompiler.compile(scenario(item, EvidenceDomain.PROTOCOL).build());
        return new FrozenCasePlan(input, null, OfficialRecorder.wire(runDir, folder.equals("wire") ? "" : folder,
                kind.equals("session") ? "session.trace" : kind + ".txt"), null);
    }

    private static FrozenCasePlan spec(Path root, Path runDir, Scenarios.Builder scenario) {
        CompiledScenario input = ScenarioCompiler.compile(scenario.build());
        return new FrozenCasePlan(input, null, OfficialRecorder.of(root, input, null, runDir), null);
    }

    private static FrozenCasePlan skip(String reason) {
        return new FrozenCasePlan(null, null, null, reason);
    }

    private static Scenarios.Builder scenario(FrozenCase item, EvidenceDomain domain) {
        return Scenarios.scenario(item.name()).domain(domain);
    }

    private static CompiledScenario compiled(EvidenceDomain domain, Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8), name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return new CompiledScenario(name.substring(0, dot), domain, VariantSpec.vanilla(),
                text.substring(0, text.indexOf('\n')).trim(), name.substring(dot + 1), text, Map.of());
    }

    private static Path beside(Path root, FrozenCase item, String suffix) {
        return root.resolve(item.source()).resolveSibling(stem(item) + suffix);
    }

    static String stem(FrozenCase item) {
        return Path.of(item.source()).getFileName().toString().replaceFirst("\\.[a-z0-9]+$", "");
    }
}
