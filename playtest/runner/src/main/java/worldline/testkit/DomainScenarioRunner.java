package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import worldline.testapi.ScenarioCompiler;
import worldline.testapi.ScenarioFormat;
import worldline.testmodel.CompiledScenario;
import worldline.testmodel.EvidenceDomain;
import worldline.testmodel.EvidenceScenario;
import worldline.testmodel.ScenarioHexDigest;
import worldline.testmodel.ScenarioRunReport;
import worldline.testmodel.TraceDiffReport;

/** Executes TestKit 2.0 scenarios via official domain twins and optional external candidates. */
public final class DomainScenarioRunner {
    public ScenarioRunReport run(Path scenarioFile, ScenarioRunnerOptions options) throws Exception {
        if (scenarioFile == null) {
            throw new NullPointerException("scenarioFile");
        }
        ScenarioRunnerOptions effective = options == null ? new ScenarioRunnerOptions() : options;
        effective.scenarioFile(scenarioFile);
        return run(ScenarioFormat.read(scenarioFile), effective);
    }

    public ScenarioRunReport run(EvidenceScenario scenario, ScenarioRunnerOptions options)
            throws Exception {
        if (scenario == null) {
            throw new NullPointerException("scenario");
        }
        ScenarioRunnerOptions effective = options == null ? new ScenarioRunnerOptions() : options;
        long started = System.nanoTime();
        CompiledScenario compiled = ScenarioCompiler.compile(scenario);
        Path runDir = effective.workDirectory().resolve(scenario.name());
        cleanDirectory(runDir);
        Files.createDirectories(runDir);
        Path compiledFile = runDir.resolve(scenario.name() + "." + compiled.fileExtension());
        Files.writeString(compiledFile, compiled.content(), StandardCharsets.UTF_8);

        try {
            String baselineTrace;
            String baselineLabel;
            if (effective.baselineTrace() != null) {
                baselineTrace = Files.readString(effective.baselineTrace(), StandardCharsets.UTF_8);
                baselineLabel = "baseline:" + effective.baselineTrace().getFileName();
            } else {
                baselineTrace = executeOfficial(scenario, compiled, compiledFile, runDir, effective);
                baselineLabel = scenario.variant().isVanilla() ? "official-twins" : "official-probe";
            }
            String baselineSha = ScenarioHexDigest.sha256(baselineTrace);
            if (!effective.hasExternalCandidate()) {
                TraceDiffReport match = TraceDiffReport.match(
                        scenario.domain(), baselineLabel, baselineLabel);
                List<String> failures = ObservationEvaluator.evaluate(
                        scenario.observations(), baselineTrace, baselineSha, true);
                boolean passed = failures.isEmpty();
                long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
                return new ScenarioRunReport(scenario, compiled, "twins", passed, baselineSha,
                        baselineSha, baselineTrace, match, failures,
                        baselineLabel + " agreed", elapsed);
            }
            String actualTrace = ExternalCandidateExecutor.run(scenario, compiled, compiledFile,
                    effective.scenarioFile(), runDir, effective);
            String actualSha = ScenarioHexDigest.sha256(actualTrace);
            TraceDiffReport diff = DomainTraceDiff.compare(
                    scenario.domain(), baselineLabel, baselineTrace, "external-candidate",
                    actualTrace);
            List<String> failures = ObservationEvaluator.evaluate(
                    scenario.observations(), actualTrace, actualSha, diff.matched());
            boolean passed = diff.matched() && failures.isEmpty();
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            return new ScenarioRunReport(scenario, compiled, "external", passed, baselineSha,
                    actualSha, actualTrace, diff, failures,
                    diff.matched() ? "external candidate matched " + baselineLabel
                            : "external candidate diverged from " + baselineLabel,
                    elapsed);
        } finally {
            if (!effective.keepScratch()) {
                cleanDirectory(runDir);
            }
        }
    }

    private String executeOfficial(EvidenceScenario scenario, CompiledScenario compiled,
            Path compiledFile, Path runDir, ScenarioRunnerOptions options) throws Exception {
        if (!scenario.variant().isVanilla()) {
            return ProbeScenarioExecutor.runOfficial(scenario, compiled, runDir, options);
        }
        Path root = options.repositoryRoot();
        EvidenceDomain domain = scenario.domain();
        if (domain == EvidenceDomain.SERVER_SIMULATION || domain == EvidenceDomain.LIGHTING) {
            Map<String, String> env = new LinkedHashMap<String, String>();
            env.put("WORLDLINE_LOCKSTEP_SCRIPT", compiledFile.toAbsolutePath().toString());
            env.put("WORLDLINE_LOCKSTEP_PROCESSES", "2");
            execRecorder(root, List.of(javaBin(), "-Xmx1g",
                    root.resolve("gate/Gate.java").toString(),
                    "--server-lockstep", "run"), env, runDir.resolve("recorder.log"),
                    options.timeoutSeconds());
            return readProduced(root.resolve(".worldline/lockstep/" + scenario.name() + ".trace"));
        }
        if (domain == EvidenceDomain.CLIENT_SIMULATION) {
            Map<String, String> env = new LinkedHashMap<String, String>();
            env.put("CLIENTSTEP_SCRIPT", compiledFile.toAbsolutePath().toString());
            execRecorder(root, List.of(javaBin(), "-Xmx1g",
                    root.resolve("oracles/client-simulation/ClientLockstep.java").toString(),
                    "run"), env, runDir.resolve("recorder.log"), options.timeoutSeconds());
            return readProduced(root.resolve(".worldline/clientstep/" + scenario.name() + ".trace"));
        }
        if (domain == EvidenceDomain.WORLDGEN) {
            String mode = compiled.metadata("mode", "origin-halo");
            String seed = compiled.metadata("seed", "17320110707");
            String dim = compiled.metadata("dimension", "0");
            List<String> cmd = new ArrayList<String>(List.of(javaBin(), "-Xmx1g",
                    root.resolve("oracles/worldgen/TerrainOracle.java").toString()));
            if ("real-start".equals(mode)) {
                cmd.add("real-start");
                cmd.add(seed);
            } else {
                cmd.add("run");
                cmd.add(seed);
                cmd.add(dim);
            }
            execRecorder(root, cmd, new LinkedHashMap<String, String>(),
                    runDir.resolve("recorder.log"), options.timeoutSeconds());
            Path trace = "real-start".equals(mode)
                    ? root.resolve(".worldline/terrain/" + ("-1".equals(dim)
                            ? "nether-real-start-adhoc-" + seed + "-dim-1.trace"
                            : "real-start-adhoc-" + seed + "-dim0.trace"))
                    : root.resolve(".worldline/terrain/adhoc-" + seed + "-dim" + dim + ".trace");
            return readProduced(trace);
        }
        if (domain == EvidenceDomain.SAVES) {
            String caseName = compiled.metadata("case", "fresh-world");
            execRecorder(root, List.of(javaBin(), "-Xmx1g",
                    root.resolve("oracles/saves/SavesOracle.java").toString(), caseName),
                    new LinkedHashMap<String, String>(), runDir.resolve("recorder.log"),
                    options.timeoutSeconds());
            return readProduced(root.resolve(".worldline/saves/" + caseName + ".digest"));
        }
        if (domain == EvidenceDomain.RENDERING) {
            String scene = compiled.metadata("scene", scenario.name());
            execRecorder(root, List.of(javaBin(), "-Xmx1g",
                    root.resolve("oracles/rendering/RenderOracle.java").toString(),
                    "verify", scene), new LinkedHashMap<String, String>(),
                    runDir.resolve("recorder.log"), options.timeoutSeconds());
            return readProduced(root.resolve(".worldline/render/runs/official-1/"
                    + scene + ".evidence"));
        }
        Path wireOut = runDir.resolve("wire");
        execRecorder(root, List.of(javaBin(), "-Xmx1g",
                root.resolve("oracles/wire/WireOracle.java").toString(),
                "record", "--out", wireOut.toString()),
                new LinkedHashMap<String, String>(), runDir.resolve("recorder.log"),
                options.timeoutSeconds());
        return readProduced(wireOut.resolve("session.trace"));
    }

    private static void execRecorder(Path root, List<String> command, Map<String, String> extraEnv,
            Path logFile, int timeoutSeconds) throws Exception {
        Files.createDirectories(logFile.getParent());
        ProcessBuilder builder = new ProcessBuilder(command)
                .directory(root.toFile())
                .redirectErrorStream(true)
                .redirectOutput(logFile.toFile());
        Map<String, String> env = builder.environment();
        env.remove("DISPLAY");
        env.remove("WAYLAND_DISPLAY");
        env.remove("XAUTHORITY");
        env.put("GRADLE_OPTS", "-Xmx1g");
        env.putAll(extraEnv);
        Process process = builder.start();
        process.getOutputStream().close();
        if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            ExternalCandidateExecutor.destroyTree(process);
            throw new IllegalStateException("domain recorder timed out after "
                    + timeoutSeconds + "s");
        }
        if (process.exitValue() != 0) {
            String out = Files.readString(logFile, StandardCharsets.UTF_8);
            throw new IllegalStateException("domain recorder failed (exit " + process.exitValue()
                    + "):\n" + ExternalCandidateExecutor.tail(out));
        }
    }

    private static String readProduced(Path trace) throws IOException {
        if (!Files.isRegularFile(trace)) {
            throw new IllegalStateException("expected recorder trace not found: " + trace);
        }
        return Files.readString(trace, StandardCharsets.UTF_8);
    }

    private static void cleanDirectory(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static String javaBin() {
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }
}
