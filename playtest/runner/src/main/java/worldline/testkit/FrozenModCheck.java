package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import worldline.testkit.FrozenCaseCheck.Result;
import worldline.testkit.FrozenCaseCheck.Status;
import worldline.testmodel.ScenarioHexDigest;
import worldline.testmodel.TraceDiffReport;

/**
 * Runs the script of a frozen case on the official server with mods installed, and compares it with the same
 * loader and no mod, so each difference comes from a mod. The loader alone must repeat its own frozen hash when
 * it has one for the case. The server is started by the driver Pack Doctor uses.
 */
final class FrozenModCheck {
    static final List<String> DOMAINS = List.of("server-simulation", "lighting");
    private static final String DRIVER = "loaders/packdoctor/PackOfficialTrial.java";
    private static final String CLASSES = ".worldline/gate/classes";

    private final Path root;
    private final InstalledMods mods;
    private final ScenarioRunnerOptions options;
    private final Path pin;

    FrozenModCheck(ScenarioRunnerOptions options) throws IOException {
        this.options = options;
        this.root = options.repositoryRoot();
        this.mods = options.mods();
        this.pin = mods.pin(root);
    }

    Result run(FrozenCase item, FrozenCasePlan plan, Path runDir) throws Exception {
        Map<String, String> environment = new java.util.HashMap<String, String>(System.getenv());
        boolean pinned = !mods.needsLaterJava() && GameJava.selectFor(root, pin, environment);
        driver(); // compiled before two servers use it
        String expected, actual;
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try { // the two servers do not depend on each other
            Future<String> alone = pool.submit(() -> loaderAlone(item, plan, runDir, environment, pinned));
            actual = trace(plan.file(), mods.files(), runDir.resolve("mods-1"), environment);
            expected = alone.get();
        } catch (ExecutionException failure) {
            throw failure.getCause() instanceof Exception cause ? cause : failure;
        } finally {
            pool.close(); // waits for the loader's server, which has its own time limit
        }
        TraceDiffReport diff = DomainTraceDiff.compare(plan.input().domain(), mods.loader() + ":" + item.key(),
                expected, "with the mods", actual);
        if (diff.matched()) {
            return new Result(item, Status.SAME, "the mods change nothing here", diff, actual);
        }
        String detail = "first difference at " + diff.firstUnit() + ", " + diff.firstField() + ": without the mods "
                + diff.expectedValue() + ", with them " + diff.actualValue();
        if (!actual.equals(trace(plan.file(), mods.files(), runDir.resolve("mods-2"), environment))) {
            detail += "; a second run with the mods gave another trace, so the mods are not repeatable here";
        }
        return new Result(item, Status.DIFFERENT, detail, diff, actual);
    }

    private String loaderAlone(FrozenCase item, FrozenCasePlan plan, Path runDir, Map<String, String> environment,
            boolean pinned) throws Exception {
        String frozen = pinned ? frozen(item) : null;
        Path kept = root.resolve(".worldline/playtest-vanilla/" + (frozen != null ? frozen : ScenarioHexDigest.sha256(
                Files.readString(pin) + plan.input().content() + environment.get("WORLDLINE_TWIN_JAVA"))) + ".gz");
        String trace = FrozenTraceStore.read(kept);
        if (trace != null && (frozen == null || frozen.equals(ScenarioHexDigest.sha256(trace)))) {
            return trace;
        }
        trace = trace(plan.file(), List.of(), runDir.resolve("loader"), environment);
        String sha = ScenarioHexDigest.sha256(trace);
        if (frozen != null && !frozen.equals(sha)) {
            throw new IllegalStateException(mods.loader() + " with no mod gave sha256 " + sha
                    + ", the frozen one is " + frozen);
        }
        FrozenTraceStore.write(kept, trace);
        return trace;
    }

    /** The hash of the case on the loader with no mod, or null when the loader's evidence does not list it. */
    private String frozen(FrozenCase item) throws IOException {
        for (String line : Files.readAllLines(pin.resolveSibling("traces.sha256"), StandardCharsets.UTF_8)) {
            if (item.domain().equals("server-simulation") && line.startsWith(item.name() + " ")) {
                return line.substring(item.name().length() + 1).trim();
            }
        }
        return null;
    }

    private String trace(Path script, List<Path> archives, Path logs, Map<String, String> environment)
            throws Exception {
        Path home = Files.createDirectories(root.resolve("local/pack-doctor"));
        Path directory = Files.createTempDirectory(home.toRealPath(), "playtest-");
        try {
            ModTrialFiles.write(root, pin, mods, directory, archives);
            Path trace = directory.resolve("result.trace");
            int exit = execute(List.of("java", "-Xmx1g", "-cp", driver() + java.io.File.pathSeparator
                    + root.resolve(CLASSES), "PackOfficialTrial", mods.loader(), script.toString(),
                    directory.toString(), trace.toString()), directory.resolve("driver.log"), environment,
                    Map.of("WORLDLINE_LOCKSTEP_EVIDENCE_ROOT", directory.resolve("variants").toString()));
            Path game = directory.resolve("result.trace.log");
            Files.createDirectories(logs);
            for (Path log : List.of(directory.resolve("driver.log"), game)) {
                if (Files.isRegularFile(log)) {
                    Files.copy(log, logs.resolve(log.getFileName()));
                }
            }
            if (exit != 0) {
                Path log = Files.isRegularFile(game) && Files.size(game) > 0 ? game : directory.resolve("driver.log");
                throw new IllegalStateException("the server " + (archives.isEmpty() ? "without" : "with")
                        + " the mods did not finish:\n" + cause(log));
            }
            return Files.readString(trace, StandardCharsets.UTF_8);
        } finally {
            DomainScenarioRunner.cleanDirectory(directory);
        }
    }

    /** The end of a log without the notes of the harness, from its first error when it has one. */
    private static String cause(Path log) throws IOException {
        List<String> lines = Files.readAllLines(log, StandardCharsets.UTF_8).stream()
                .filter(line -> !line.startsWith("LOCKSTEP_AGENT_LISTED")).toList();
        int first = 0;
        while (first < lines.size() && !lines.get(first).matches(".*(Exception|Error|REFUSED)\\b.*")) {
            first++;
        }
        List<String> shown = first == lines.size() ? lines.subList(Math.max(0, first - 12), first)
                : lines.stream().skip(first).filter(line -> !line.startsWith("\tat ")).limit(8).toList();
        return String.join("\n", shown);
    }

    /** The compiled driver, once for each version of its source and of the harness. */
    private Path driver() throws Exception {
        Path classes = root.resolve(CLASSES), source = root.resolve(DRIVER);
        if (!Files.isDirectory(classes)) {
            throw new IllegalStateException("run `java gate/Gate.java` once: it compiles the server harness");
        }
        String key = ScenarioHexDigest.sha256(Files.readString(source) + Files.getLastModifiedTime(classes));
        Path out = root.resolve(".worldline/playtest-driver/" + key.substring(0, 16));
        if (!Files.isRegularFile(out.resolve("PackOfficialTrial.class"))) {
            Files.createDirectories(out);
            Path log = out.resolve("javac.log");
            if (execute(List.of("javac", "-J-Xmx1g", "-cp", classes.toString(), "-d", out.toString(),
                    source.toString()), log, System.getenv(), Map.of()) != 0) {
                throw new IllegalStateException("the server driver does not compile; run `java gate/Gate.java`:\n"
                        + ExternalCandidateExecutor.tail(Files.readString(log)));
            }
        }
        return out;
    }

    private int execute(List<String> command, Path log, Map<String, String> environment, Map<String, String> more)
            throws Exception {
        List<String> line = new ArrayList<String>(command);
        line.set(0, Path.of(System.getProperty("java.home"), "bin", command.get(0)).toString());
        ProcessBuilder builder = new ProcessBuilder(line).directory(root.toFile()).redirectErrorStream(true)
                .redirectOutput(log.toFile());
        builder.environment().putAll(environment);
        builder.environment().putAll(more);
        builder.environment().keySet().removeAll(List.of("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY"));
        Process process = builder.start();
        process.getOutputStream().close();
        if (!process.waitFor(options.timeoutSeconds(), TimeUnit.SECONDS)) {
            ExternalCandidateExecutor.destroyTree(process);
            throw new IllegalStateException("the server timed out after " + options.timeoutSeconds() + "s");
        }
        return process.exitValue();
    }
}
