package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import worldline.testmodel.CompiledScenario;
import worldline.testmodel.EvidenceScenario;

/** Runs an external candidate command headlessly with compiled scenario input and trace capture. */
final class ExternalCandidateExecutor {
    private ExternalCandidateExecutor() {
    }

    static String run(EvidenceScenario scenario, CompiledScenario compiled, Path compiledFile,
            Path scenarioFile, Path workDir, ScenarioRunnerOptions options) throws Exception {
        Path outputTrace = workDir.resolve("candidate.trace");
        Files.deleteIfExists(outputTrace);
        List<String> expanded = expandCommand(options.externalCommand(), scenario, compiledFile,
                outputTrace, scenarioFile, workDir, options.repositoryRoot());
        ProcessBuilder builder = new ProcessBuilder(expanded)
                .directory(options.repositoryRoot().toFile())
                .redirectErrorStream(false);
        Map<String, String> env = builder.environment();
        env.remove("DISPLAY");
        env.remove("WAYLAND_DISPLAY");
        env.remove("XAUTHORITY");
        env.put("WORLDLINE_SCENARIO_NAME", scenario.name());
        env.put("WORLDLINE_SCENARIO_DOMAIN", scenario.domain().id());
        env.put("WORLDLINE_SCENARIO_VARIANT", scenario.variant().id());
        env.put("WORLDLINE_SCENARIO_FORMAT", compiled.targetFormat());
        env.put("WORLDLINE_SCENARIO_INPUT", compiledFile.toAbsolutePath().toString());
        env.put("WORLDLINE_SCENARIO_OUTPUT", outputTrace.toAbsolutePath().toString());
        env.put("WORLDLINE_SCENARIO_WORKDIR", workDir.toAbsolutePath().toString());
        if (scenarioFile != null) {
            env.put("WORLDLINE_SCENARIO_FILE", scenarioFile.toAbsolutePath().toString());
        }
        Path stdoutFile = workDir.resolve("candidate.stdout");
        Path stderrFile = workDir.resolve("candidate.stderr");
        builder.redirectOutput(stdoutFile.toFile());
        builder.redirectError(stderrFile.toFile());
        Process process = builder.start();
        process.getOutputStream().close();
        boolean finished = process.waitFor(options.timeoutSeconds(), TimeUnit.SECONDS);
        if (!finished) {
            destroyTree(process);
            throw new IllegalStateException("external candidate timed out after "
                    + options.timeoutSeconds() + "s");
        }
        if (process.exitValue() != 0) {
            String err = Files.isRegularFile(stderrFile)
                    ? Files.readString(stderrFile, StandardCharsets.UTF_8) : "";
            String out = Files.isRegularFile(stdoutFile)
                    ? Files.readString(stdoutFile, StandardCharsets.UTF_8) : "";
            throw new IllegalStateException("external candidate exited " + process.exitValue()
                    + (err.isBlank() ? (out.isBlank() ? "" : "\n" + tail(out)) : "\n" + tail(err)));
        }
        if (Files.isRegularFile(outputTrace)) {
            return Files.readString(outputTrace, StandardCharsets.UTF_8);
        }
        if (Files.isRegularFile(stdoutFile)) {
            String out = Files.readString(stdoutFile, StandardCharsets.UTF_8);
            if (!out.isEmpty()) {
                return out;
            }
        }
        throw new IllegalStateException("external candidate produced no trace at " + outputTrace
                + " or stdout");
    }

    static List<String> expandCommand(List<String> template, EvidenceScenario scenario,
            Path compiledFile, Path outputTrace, Path scenarioFile, Path workDir, Path root) {
        List<String> command = new ArrayList<String>(template.size());
        String scenarioPath = scenarioFile == null ? "" : scenarioFile.toAbsolutePath().toString();
        for (String token : template) {
            String replaced = token
                    .replace("{input}", compiledFile.toAbsolutePath().toString())
                    .replace("{output}", outputTrace.toAbsolutePath().toString())
                    .replace("{scenario}", scenarioPath)
                    .replace("{domain}", scenario.domain().id())
                    .replace("{variant}", scenario.variant().id())
                    .replace("{workdir}", workDir.toAbsolutePath().toString())
                    .replace("{workDir}", workDir.toAbsolutePath().toString());
            command.add(replaced);
        }
        if (!command.isEmpty()) {
            Path first = root.resolve(command.get(0));
            if (Files.isRegularFile(first)) {
                command.set(0, first.toAbsolutePath().normalize().toString());
            }
        }
        return command;
    }

    static void destroyTree(Process process) {
        process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
                .forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }

    static String tail(String text) throws IOException {
        if (text == null || text.length() <= 1600) {
            return text == null ? "" : text;
        }
        return text.substring(text.length() - 1600);
    }
}
