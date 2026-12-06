package worldline.testkit;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import worldline.testmodel.CompiledScenario;
import worldline.testmodel.EvidenceScenario;
import worldline.testmodel.TraceDiffReport;

/** Executes first-party mod probe scenarios using {@code loaders/probes/} and verifies determinism. */
final class ProbeScenarioExecutor {
    private ProbeScenarioExecutor() {
    }

    static String runOfficial(EvidenceScenario scenario, CompiledScenario compiled, Path runDir,
            ScenarioRunnerOptions options) throws Exception {
        Path root = options.repositoryRoot();
        String loader = compiled.metadata("loader", "modloadermp");
        String side = compiled.metadata("side", "server");
        int runs = Integer.parseInt(compiled.metadata("runs", "2"));
        String verifyOut = exec(root, List.of(javaBin(), "-Xmx1g",
                root.resolve("loaders/probes/VerifyArtifacts.java").toString()),
                runDir.resolve("verify-artifacts.log"), options.timeoutSeconds());
        if (!verifyOut.contains("VERIFY_ARTIFACTS=PASS")) {
            throw new IllegalStateException("probe artifact verification failed:\n" + verifyOut);
        }
        Path probesDir = runDir.resolve("probes");
        Files.createDirectories(probesDir);
        String buildOut;
        if ("modloadermp".equals(loader)) {
            buildOut = exec(root, List.of(javaBin(), "-Xmx1g",
                    root.resolve("loaders/probes/modloader/BuildModLoaderProbe.java").toString(),
                    "--side", side, "--out", probesDir.toString(), "--verify-reproducible"),
                    runDir.resolve("build-probe.log"), options.timeoutSeconds());
        } else {
            buildOut = exec(root, List.of(javaBin(), "-Xmx1g",
                    root.resolve("loaders/probes/stationapi/BuildStationApiProbe.java").toString(),
                    "--out", probesDir.toString(), "--verify-reproducible"),
                    runDir.resolve("build-probe.log"), options.timeoutSeconds());
        }
        List<String> traces = new ArrayList<String>(runs);
        for (int run = 1; run <= runs; run++) {
            String smokeOut = runSmoke(root, loader, side, probesDir,
                    runDir.resolve("probe-run-" + run + ".log"), options.timeoutSeconds());
            String trace = normalizeTrace(scenario, loader, side, buildOut, smokeOut);
            traces.add(trace);
        }
        for (int index = 1; index < traces.size(); index++) {
            TraceDiffReport diff = DomainTraceDiff.compare(scenario.domain(),
                    "probe-run-1", traces.get(0), "probe-run-" + (index + 1), traces.get(index));
            if (!diff.matched()) {
                throw new IllegalStateException("probe mod runs diverged:\n" + diff.render());
            }
        }
        return traces.get(0);
    }

    private static String runSmoke(Path root, String loader, String side, Path probesDir,
            Path logFile, int timeoutSeconds) throws Exception {
        if ("modloadermp".equals(loader)) {
            return exec(root, List.of(javaBin(), "-Xmx1g",
                    root.resolve("loaders/probes/modloader/SmokeModLoaderProbe.java").toString(),
                    "--side", side, "--probes-dir", probesDir.toString()),
                    logFile, timeoutSeconds);
        }
        return exec(root, List.of(javaBin(), "-Xmx1g",
                root.resolve("loaders/probes/stationapi/SmokeStationApiProbe.java").toString()),
                logFile, timeoutSeconds);
    }

    static String normalizeTrace(EvidenceScenario scenario, String loader, String side,
            String buildOutput, String smokeOutput) {
        List<String> lines = new ArrayList<String>();
        lines.add("probe-trace 1");
        lines.add("game " + scenario.gameVersion());
        lines.add("variant " + scenario.variant().id());
        lines.add("domain " + scenario.domain().id());
        lines.add("loader " + loader);
        lines.add("side " + side);
        lines.add("artifact.verify PASS");
        for (String line : buildOutput.replace("\r\n", "\n").split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("REPRODUCIBLE_OK ")) {
                String sha = extractField(trimmed, "sha256=");
                String bytes = extractField(trimmed, "bytes=");
                String[] parts = trimmed.split("\\s+");
                String target = parts.length > 1 ? parts[1] : side;
                lines.add("probe.build." + target + " bytes=" + bytes + " sha256=" + sha);
            }
        }
        for (String line : smokeOutput.replace("\r\n", "\n").split("\n")) {
            String trimmed = stripTimestampPrefix(line.trim());
            if (trimmed.contains("WORLDLINE_MODLOADER_PROBE_REGISTERED ")) {
                int at = trimmed.indexOf("WORLDLINE_MODLOADER_PROBE_REGISTERED ");
                lines.add("registered " + trimmed.substring(
                        at + "WORLDLINE_MODLOADER_PROBE_REGISTERED ".length()).trim());
            } else if (trimmed.contains("WORLDLINE_STATIONAPI_PROBE_REGISTERED ")) {
                int at = trimmed.indexOf("WORLDLINE_STATIONAPI_PROBE_REGISTERED ");
                lines.add("registered " + trimmed.substring(
                        at + "WORLDLINE_STATIONAPI_PROBE_REGISTERED ".length()).trim());
            } else if (trimmed.contains("Mod Loaded: mod_WorldlineProbe")) {
                int at = trimmed.indexOf("Mod Loaded:");
                lines.add("mod.loaded " + trimmed.substring(at + "Mod Loaded:".length()).trim());
            } else if (trimmed.startsWith("CLIENT_CHECK ")) {
                lines.add("client.check " + trimmed.substring("CLIENT_CHECK ".length()).trim());
            } else if (trimmed.contains("WORLDLINE_MODLOADER_PROBE_PACKET_RX ")) {
                int at = trimmed.indexOf("WORLDLINE_MODLOADER_PROBE_PACKET_RX ");
                lines.add("packet.rx " + trimmed.substring(
                        at + "WORLDLINE_MODLOADER_PROBE_PACKET_RX ".length()).trim());
            } else if (trimmed.contains("Done (")) {
                lines.add("world.ready true");
            } else if ("SMOKE_MODLOADER_SERVER=PASS".equals(trimmed)
                    || "SMOKE_MODLOADER_CLIENT=PASS".equals(trimmed)
                    || "SMOKE_STATIONAPI_SERVER=PASS".equals(trimmed)) {
                lines.add("smoke.result " + trimmed);
            }
        }
        lines.add("end " + (lines.size() + 1));
        return String.join("\n", lines) + "\n";
    }

    private static String extractField(String line, String prefix) {
        int at = line.indexOf(prefix);
        if (at < 0) {
            return "-";
        }
        int end = line.indexOf(' ', at + prefix.length());
        return end < 0 ? line.substring(at + prefix.length())
                : line.substring(at + prefix.length(), end);
    }

    private static String stripTimestampPrefix(String line) {
        int idx = line.indexOf("[INFO] ");
        return idx >= 0 ? line.substring(idx + 7).trim() : line;
    }

    private static String exec(Path root, List<String> command, Path logFile, int timeoutSeconds)
            throws Exception {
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
        Process process = builder.start();
        process.getOutputStream().close();
        if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            ExternalCandidateExecutor.destroyTree(process);
            throw new IllegalStateException("probe command timed out: " + command);
        }
        String output = Files.readString(logFile, StandardCharsets.UTF_8);
        if (process.exitValue() != 0) {
            throw new IllegalStateException("probe command failed (exit " + process.exitValue()
                    + "):\n" + ExternalCandidateExecutor.tail(output));
        }
        return output;
    }

    private static String javaBin() {
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }
}
