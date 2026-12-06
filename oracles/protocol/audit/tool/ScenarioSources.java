import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

/** Loads the protocol suite table and resolves every scenario's source files and property bounds. */
final class ScenarioSources {
    record SuiteEntry(String id, String runner, Properties props, List<Path> smokeSources,
                      List<Path> delegatedSources) { }

    private final Path root;
    private final Map<String, Path> sharedClasses = new HashMap<>();

    ScenarioSources(Path root) throws IOException {
        this.root = root;
        indexJava(root.resolve("games/b1.7.3/adapters/server/src"));
        indexJava(root.resolve("playtest/api/src/main/java"));
        indexJava(root.resolve("playtest/runner/src/main/java"));
        indexJava(root.resolve("playtest/await/src/main/java"));
        indexJava(root.resolve("oracles/protocol/runners"));
    }

    List<SuiteEntry> loadSuite() throws IOException {
        Path suiteFile = root.resolve("evidence/b1.7.3/vanilla/protocol/suite.tsv");
        List<SuiteEntry> entries = new ArrayList<>();
        for (String line : Files.readAllLines(suiteFile, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#") || line.startsWith("smoke\t")) continue;
            String[] cols = line.split("\t");
            String id = cols[0].trim();
            String runner = cols[1].trim();
            Path smokeDir = root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(id);
            Properties props = loadProperties(smokeDir.resolve("smoke.properties"));
            List<Path> own = new ArrayList<>();
            collectJava(root.resolve("oracles/protocol/scenarios").resolve(id).resolve("src"), own);
            Collections.sort(own);
            List<Path> delegated = resolveDelegated(runner, props, own);
            entries.add(new SuiteEntry(id, runner, props, own, delegated));
        }
        return entries;
    }

    private List<Path> resolveDelegated(String runner, Properties props, List<Path> own) throws IOException {
        Set<Path> refs = new LinkedHashSet<>();
        if (own.isEmpty()) {
            Path runnerFile = root.resolve("oracles/protocol/runners").resolve(runner + ".java");
            if (Files.isRegularFile(runnerFile)) refs.add(runnerFile);
        }
        String nested = props.getProperty("cycle.nested.sources", "");
        for (String token : nested.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                Path path = root.resolve(trimmed);
                if (Files.isRegularFile(path)) refs.add(path);
            }
        }
        StringBuilder combined = new StringBuilder();
        for (Path file : own) combined.append(Files.readString(file, StandardCharsets.UTF_8)).append('\n');
        String text = combined.toString();
        for (Map.Entry<String, Path> entry : sharedClasses.entrySet()) {
            String name = entry.getKey();
            if (!isSharedWaitClass(name)) continue;
            if (text.contains(name)) refs.add(entry.getValue());
        }
        if (text.contains("B173MushroomRandomTickScenarioFactory")
                || text.contains("B173ServerMushroomRandomTickTestRuntimeProvider")) {
            addIfPresent(refs, "BlockRandomTickSpreadFixture");
            addIfPresent(refs, "B173MushroomRandomTickScenarioFactory");
            addIfPresent(refs, "B173MushroomRandomTickArena");
        }
        if (text.contains("B173ServerLifecycleTestRuntimeProvider")) addIfPresent(refs, "BlockLifecycleFixture");
        if (text.contains("B173ServerFluidDynamicsTestRuntimeProvider")) addIfPresent(refs, "FluidDynamicsFixture");
        if (text.contains("B173SignSubsystemScenario")) addIfPresent(refs, "B173SignSubsystemScenario");
        return new ArrayList<>(refs);
    }

    private void addIfPresent(Set<Path> refs, String simpleName) {
        Path path = sharedClasses.get(simpleName);
        if (path != null) refs.add(path);
    }

    private static boolean isSharedWaitClass(String name) {
        return name.equals("B173HostileAccess") || name.equals("B173WolfAccess")
                || name.equals("B173SlimeTouchAccess") || name.equals("B173SpiderLeapAccess")
                || name.equals("B173CreeperFuseAccess") || name.equals("B173PigmanAngerAccess")
                || name.equals("B173GhastFireballHit") || name.equals("B173GhastFireballPunch")
                || name.equals("B173BowMobHit") || name.equals("B173MeleePursuit")
                || name.equals("B173DifficultyDamage") || name.equals("B173UndeadSunBurn")
                || name.equals("B173PigBehavior") || name.equals("B173ShearsAccess")
                || name.equals("B173RainAccess") || name.equals("B173BedAccess")
                || name.equals("B173Fall") || name.equals("B173VoidDeath")
                || name.equals("B173BoatCurrent") || name.equals("B173MinecartBooster")
                || name.equals("B173FurnaceInterrupt") || name.equals("B173AdmissionServer")
                || name.equals("B173SignSubsystemScenario") || name.equals("B173CakeServingScenario")
                || name.equals("NaturalSlimeSpawnFixture") || name.equals("BlockRandomTickSpreadFixture")
                || name.equals("BlockStabilityFixture") || name.equals("BlockSupportLossFixture")
                || name.equals("FluidDynamicsFixture") || name.equals("BlockLifecycleFixture");
    }

    private void indexJava(Path dir) throws IOException {
        List<Path> files = new ArrayList<>();
        collectJava(dir, files);
        for (Path file : files) {
            if (file.toString().contains("/test/") || file.toString().contains("/testkitTest/")) continue;
            String name = file.getFileName().toString();
            sharedClasses.putIfAbsent(name.substring(0, name.length() - 5), file);
        }
    }

    static void collectJava(Path dir, List<Path> out) throws IOException {
        if (!Files.isDirectory(dir)) return;
        List<Path> children;
        try (Stream<Path> listing = Files.list(dir)) { children = listing.toList(); }
        for (Path child : children) {
            if (Files.isDirectory(child)) collectJava(child, out);
            else if (child.toString().endsWith(".java")) out.add(child);
        }
    }

    private static Properties loadProperties(Path path) throws IOException {
        Properties props = new Properties();
        if (!Files.isRegularFile(path)) return props;
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            int eq = trimmed.indexOf('=');
            if (eq > 0) props.setProperty(trimmed.substring(0, eq).trim(), trimmed.substring(eq + 1).trim());
        }
        return props;
    }

    /** Resolves numeric property bindings (e.g. window.ticks * growth.windows) for a scenario. */
    static Map<String, Long> numericProps(Properties props) {
        Map<String, Long> map = new HashMap<>();
        for (String key : props.stringPropertyNames()) {
            String val = props.getProperty(key, "").trim();
            if (val.matches("\\d+")) {
                long n = Long.parseLong(val);
                map.put(key, n);
                int dot = key.lastIndexOf('.');
                if (dot > 0) map.putIfAbsent(key.substring(dot + 1), n);
            }
        }
        Long w = map.get("window.ticks");
        if (w != null) map.put("window", w);
        for (String key : List.of("growth.windows", "melt.windows", "decay.windows", "spread.windows",
                "die.windows", "age.windows", "dry.windows", "halt.windows", "distance.windows")) {
            if (map.containsKey(key)) map.put("windows", map.get(key));
        }
        mapAlias(map, "fade.ticks", "fade");
        mapAlias(map, "flow.ticks", "flowTicks");
        mapAlias(map, "flow.settle.ticks", "flowTicks");
        mapAlias(map, "fixture.ticks", "fixtureTicks");
        mapAlias(map, "fixture.settle.ticks", "fixtureTicks");
        mapAlias(map, "signal.settle.ticks", "signalTicks");
        mapAlias(map, "reaction.ticks", "reactionTicks");
        mapAlias(map, "growth.ticks", "growthTicks");
        mapAlias(map, "fuse.ticks", "fuseTicks");
        mapAlias(map, "travel.ticks", "travelTicks");
        mapAlias(map, "cooldown.ticks", "cooldownTicks");
        mapAlias(map, "unload.settle.ticks", "settleTicks");
        mapAlias(map, "rain.ticks", "rainTicks");
        return map;
    }

    private static void mapAlias(Map<String, Long> map, String from, String to) {
        if (map.containsKey(from)) map.put(to, map.get(from));
    }
}
