package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import worldline.testkit.FrozenCaseCheck.Result;
import worldline.testkit.FrozenCaseCheck.Status;
import worldline.testmodel.EvidenceDomain;

/**
 * The cases of the protocol suite: a client joins a server, acts, and the signature of what it saw is frozen.
 * The candidate is a server program instead of a command that writes a trace.
 */
public final class FrozenServerCheck {
    static final String DOMAIN = "protocol";
    private static final String SUITE = "evidence/b1.7.3/vanilla/protocol/suite.tsv";
    private static final String JAR = "local/artifacts/minecraft-b1.7.3-server.jar";
    private static final String REPORT = "WORLDLINE_EXTERNAL_CONFORMANCE=";

    private FrozenServerCheck() {
    }

    /** Every row of the frozen suite, in its order. */
    public static List<FrozenCase> cases(Path root) throws IOException {
        List<FrozenCase> cases = new ArrayList<FrozenCase>();
        for (String line : Files.readAllLines(root.resolve(SUITE), StandardCharsets.UTF_8)) {
            String[] cell = line.split("\t", 4);
            if (!line.startsWith("#") && !cell[0].equals("smoke")) {
                cases.add(new FrozenCase(DOMAIN, cell[0], cell[2], SUITE, cell[3]));
            }
        }
        return cases;
    }

    /** Why no server can be put in this case, or null when one can. */
    static String skipped(Path root, FrozenCase item) throws IOException {
        Path smoke = root.resolve("evidence/b1.7.3/vanilla/protocol/smokes/" + item.name() + "/smoke.properties");
        boolean declared = Files.readString(smoke, StandardCharsets.UTF_8)
                .contains("runner.source=oracles/protocol/runners/DataDrivenCycle.java");
        return declared || Files.isRegularFile(root.resolve("oracles/protocol/adapters/" + item.name()
                + ".properties")) ? null : "its own runner starts the server: java gate/Gate.java --qualify protocol";
    }

    static Result run(FrozenCase item, ScenarioRunnerOptions options, Path runDir) throws Exception {
        Path root = options.repositoryRoot(), log = runDir.resolve("recorder.log");
        boolean candidate = options.server() != null;
        Map<String, String> environment = new LinkedHashMap<String, String>();
        GameJava.select(root, EvidenceDomain.PROTOCOL, environment);
        Path server = candidate ? options.server() : launcher(root, runDir, environment);
        try {
            new OfficialRecorder(EvidenceDomain.PROTOCOL,
                    List.of("gate/Gate.java", "--external-conformance", item.name()),
                    Map.of("WORLDLINE_EXTERNAL_SERVER", server.toString()), null)
                    .record(root, log, options.timeoutSeconds());
        } catch (IllegalStateException failure) {
            String detail = reported(log, item.name());
            return new Result(item, candidate && detail != null ? Status.DIFFERENT : Status.FAILED,
                    detail != null ? detail : failure.getMessage(), null, null);
        }
        return new Result(item, Status.SAME, (candidate ? "the server matches" : "the official game repeats")
                + " signature " + item.sha256(), null, null);
    }

    /** What the report of the run says about a case that did not pass, or null when it has no line for it. */
    private static String reported(Path log, String name) throws IOException {
        for (String line : Files.readAllLines(log, StandardCharsets.UTF_8)) {
            if (line.startsWith(REPORT + name + "\tFAIL\t")) {
                return line.substring((REPORT + name + "\tFAIL\t").length());
            }
        }
        return null;
    }

    private static Path launcher(Path root, Path runDir, Map<String, String> environment) throws IOException {
        String home = environment.getOrDefault("WORLDLINE_TWIN_JAVA", System.getProperty("java.home"));
        Path script = runDir.resolve("official-server.sh"), jar = root.resolve(JAR);
        if (!Files.isRegularFile(jar)) {
            throw new IllegalStateException("missing the official server " + jar);
        }
        Files.writeString(script, "#!/bin/sh\nexec '" + Path.of(home, "bin/java")
                + "' -Djava.awt.headless=true -Xms64m -Xmx1g -jar '" + jar + "' nogui\n", StandardCharsets.UTF_8);
        if (!script.toFile().setExecutable(true)) {
            throw new IllegalStateException("could not mark executable: " + script);
        }
        return script;
    }
}
