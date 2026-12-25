package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import worldline.testapi.ScenarioCompiler;
import worldline.testapi.ScenarioFormat;
import worldline.testmodel.CompiledScenario;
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
        ObservationEvaluator.validate(scenario.observations());
        CompiledScenario compiled = ScenarioCompiler.compile(scenario);
        Path runDir = effective.workDirectory().resolve(scenario.name());
        cleanDirectory(runDir);
        Files.createDirectories(runDir);
        Path compiledFile = runDir.resolve(scenario.name() + "." + compiled.fileExtension());
        Files.writeString(compiledFile, compiled.content(), StandardCharsets.UTF_8);

        try {
            if (effective.mods() != null) {
                return withMods(scenario, compiled, compiledFile, runDir, effective, started);
            }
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
            String actualTrace = ExternalCandidateExecutor.run(compiled, compiledFile, runDir, effective);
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

    /** The observations are checked on the official game with the mods installed; nothing else is compared. */
    private static ScenarioRunReport withMods(EvidenceScenario scenario, CompiledScenario compiled, Path file,
            Path runDir, ScenarioRunnerOptions options, long started) throws Exception {
        ModTrial trial = ModTrial.of(options, scenario.domain());
        String label = trial.mods().loader() + " with mods";
        String trace = trial.trace(file, trial.mods().files(), runDir.resolve("mods"), trial.java().environment());
        String sha = ScenarioHexDigest.sha256(trace);
        List<String> failures = ObservationEvaluator.evaluate(scenario.observations(), trace, sha, true);
        return new ScenarioRunReport(scenario, compiled, "mods", failures.isEmpty(), sha, sha, trace,
                TraceDiffReport.match(scenario.domain(), label, label), failures, label,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
    }

    private String executeOfficial(EvidenceScenario scenario, CompiledScenario compiled,
            Path compiledFile, Path runDir, ScenarioRunnerOptions options) throws Exception {
        if (!scenario.variant().isVanilla()) {
            return ProbeScenarioExecutor.runOfficial(scenario, compiled, runDir, options);
        }
        return OfficialRecorder.of(options.repositoryRoot(), compiled, compiledFile, runDir)
                .record(options.repositoryRoot(), runDir.resolve("recorder.log"), options.timeoutSeconds());
    }

    static void cleanDirectory(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
