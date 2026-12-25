package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import worldline.testmodel.CompiledScenario;
import worldline.testmodel.EvidenceDomain;

/**
 * The command that records one input on the official game, and the trace it leaves. A recorder without a trace
 * checks the frozen hash itself and says so with its exit code.
 */
record OfficialRecorder(EvidenceDomain domain, List<String> command, Map<String, String> environment, Path trace) {
    /** The recorder of a scenario file: {@code input} is the compiled script of a script domain. */
    static OfficialRecorder of(Path root, CompiledScenario compiled, Path input, Path runDir) {
        String name = compiled.scenarioName();
        EvidenceDomain domain = compiled.domain();
        if (domain == EvidenceDomain.SERVER_SIMULATION || domain == EvidenceDomain.LIGHTING) {
            return new OfficialRecorder(domain, List.of("gate/Gate.java", "--server-lockstep", "run"),
                    Map.of("WORLDLINE_LOCKSTEP_SCRIPT", input.toAbsolutePath().toString(),
                            "WORLDLINE_LOCKSTEP_PROCESSES", "2"),
                    root.resolve(".worldline/lockstep/" + name + ".trace"));
        }
        if (domain == EvidenceDomain.CLIENT_SIMULATION) {
            return client(root, "run", name, Map.of("CLIENTSTEP_SCRIPT", input.toAbsolutePath().toString()));
        }
        if (domain == EvidenceDomain.WORLDGEN) {
            return terrain(root, compiled.metadata("mode", "origin-halo"),
                    compiled.metadata("seed", "17320110707"), compiled.metadata("dimension", "0"));
        }
        if (domain == EvidenceDomain.SAVES) {
            String item = compiled.metadata("case", "fresh-world");
            return new OfficialRecorder(domain, List.of("oracles/saves/SavesOracle.java", item), Map.of(),
                    root.resolve(".worldline/saves/" + item + ".digest"));
        }
        if (domain == EvidenceDomain.RENDERING) {
            String scene = compiled.metadata("scene", name);
            return new OfficialRecorder(domain,
                    List.of("oracles/rendering/RenderOracle.java", "verify", scene), Map.of(),
                    root.resolve(".worldline/render/runs/official-1/" + scene + ".evidence"));
        }
        return wire(runDir, "", "session.trace");
    }

    /** A client lockstep selector whose trace is named after its script. */
    static OfficialRecorder client(Path root, String selector, String name, Map<String, String> environment) {
        return new OfficialRecorder(EvidenceDomain.CLIENT_SIMULATION,
                List.of("oracles/client-simulation/ClientLockstep.java", selector),
                environment, root.resolve(".worldline/clientstep/" + name + ".trace"));
    }

    private static OfficialRecorder terrain(Path root, String mode, String seed, String dimension) {
        boolean start = "real-start".equals(mode);
        String prefix = !start ? "" : "-1".equals(dimension) ? "nether-real-start-" : "real-start-";
        return new OfficialRecorder(EvidenceDomain.WORLDGEN, start
                ? List.of("oracles/worldgen/TerrainOracle.java", "real-start", seed)
                : List.of("oracles/worldgen/TerrainOracle.java", "run", seed, dimension), Map.of(),
                root.resolve(".worldline/terrain/" + prefix + "adhoc-" + seed + "-dim" + dimension + ".trace"));
    }

    /** One recorded network session; the empty name is the session of a single client. */
    static OfficialRecorder wire(Path runDir, String session, String file) {
        Path out = runDir.resolve("wire");
        List<String> command = new ArrayList<String>(List.of("oracles/wire/WireOracle.java", "record"));
        if (!session.isEmpty()) {
            command.addAll(List.of("--session", session));
        }
        command.addAll(List.of("--out", out.toString()));
        return new OfficialRecorder(EvidenceDomain.PROTOCOL, command, Map.of(), out.resolve(file));
    }

    /** Runs the command from the repository root and returns the trace, or null when there is none. */
    String record(Path root, Path log, int timeoutSeconds) throws Exception {
        Files.createDirectories(log.getParent());
        if (trace != null) {
            Files.deleteIfExists(trace); // a trace of an earlier run must not pass for this one
        }
        List<String> line = new ArrayList<String>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx1g"));
        line.add(root.resolve(command.get(0)).toString());
        line.addAll(command.subList(1, command.size()));
        ProcessBuilder builder = new ProcessBuilder(line)
                .directory(root.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile());
        Map<String, String> inherited = builder.environment();
        inherited.keySet().removeAll(List.of("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY"));
        inherited.put("GRADLE_OPTS", "-Xmx1g");
        inherited.putAll(environment);
        GameJava.select(root, domain, inherited);
        Process process = builder.start();
        process.getOutputStream().close();
        if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            ExternalCandidateExecutor.destroyTree(process);
            throw new IllegalStateException("domain recorder timed out after " + timeoutSeconds + "s");
        }
        if (process.exitValue() != 0) {
            throw new IllegalStateException("domain recorder failed (exit " + process.exitValue() + "):\n"
                    + GameLog.explain(ExternalCandidateExecutor.tail(Files.readString(log, StandardCharsets.UTF_8))));
        }
        return trace == null ? null : read(trace);
    }

    private static String read(Path trace) throws IOException {
        if (!Files.isRegularFile(trace)) {
            throw new IllegalStateException("expected recorder trace not found: " + trace);
        }
        return Files.readString(trace, StandardCharsets.UTF_8);
    }
}
