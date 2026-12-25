package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import worldline.testmodel.EvidenceDomain;
import worldline.testmodel.ScenarioHexDigest;

/** Runs a script on the official game with one loader and some mods, each time in a folder of its own. */
record ModTrial(Path root, ModTrialSide side, Path pin, InstalledMods mods, int timeoutSeconds) {
    /** The environment that selects the Java of the game; {@code pinned} when it is that of the evidence. */
    record Java(Map<String, String> environment, boolean pinned) {
    }

    static ModTrial of(ScenarioRunnerOptions options, EvidenceDomain domain) throws IOException {
        Path root = options.repositoryRoot();
        ModTrialSide side = ModTrialSide.of(domain);
        return new ModTrial(root, side, options.mods().pin(root, side), options.mods(), options.timeoutSeconds());
    }

    Java java() throws IOException {
        Map<String, String> environment = new HashMap<String, String>(System.getenv());
        if (side == ModTrialSide.CLIENT) { // a client with a loader runs on the Java of the harness only
            environment.keySet().removeAll(GameJava.VARIABLES);
        }
        return new Java(environment, (side == ModTrialSide.CLIENT || !mods.needsLaterJava())
                && GameJava.selectFor(root, pin, environment));
    }

    /** The trace of a script with these archives; a game that does not finish is an error with its cause. */
    String trace(Path script, List<Path> archives, Path logs, Map<String, String> environment)
            throws Exception {
        Path home = Files.createDirectories(root.resolve("local/pack-doctor"));
        Path directory = Files.createTempDirectory(home.toRealPath(), "playtest-");
        try {
            ModTrialFiles.write(root, side, pin, mods, directory, archives);
            Path trace = directory.resolve("result.trace");
            int exit = execute(List.of("java", "-Xmx1g", "-cp", driver() + java.io.File.pathSeparator
                    + root.resolve(side.classes), side.driver), side.arguments(mods.loader(), script.toString(),
                    directory.toString(), trace.toString()), directory.resolve("driver.log"), environment,
                    side.environment(directory.resolve("variants").toString()));
            Path game = directory.resolve("result.trace.log");
            Files.createDirectories(logs);
            for (Path log : List.of(directory.resolve("driver.log"), game)) {
                if (Files.isRegularFile(log)) {
                    Files.copy(log, logs.resolve(log.getFileName()));
                }
            }
            if (exit != 0) {
                Path log = Files.isRegularFile(game) && Files.size(game) > 0 ? game : directory.resolve("driver.log");
                throw new IllegalStateException("the game " + (archives.isEmpty() ? "without" : "with")
                        + " the mods did not finish:\n" + GameLog.cause(log));
            }
            ModLoadProof.require(game, archives, root.resolve(side.jar()), mods.loader());
            return Files.readString(trace, StandardCharsets.UTF_8);
        } finally {
            DomainScenarioRunner.cleanDirectory(directory);
        }
    }

    /** The compiled driver, once for each version of its source and of the harness. */
    Path driver() throws Exception {
        return driver(side.driver, "loaders/packdoctor/" + side.driver + ".java");
    }

    /** The same for a driver of its own, compiled against the harness of this side. */
    Path driver(String name, String source) throws Exception {
        synchronized (ModTrial.class) { // two cases of one check can need it at once
            return compiledDriver(name, root.resolve(source));
        }
    }

    private Path compiledDriver(String name, Path source) throws Exception {
        Path classes = root.resolve(side.classes);
        if (side == ModTrialSide.CLIENT) {
            Path log = Files.createDirectories(root.resolve(".worldline/playtest-driver")).resolve("client.log");
            compile(List.of("java", "-Xmx1g", root.resolve("oracles/client-simulation/ClientLockstep.java")
                    .toString(), "--compile-only"), log);
        }
        if (!Files.isDirectory(classes)) {
            throw new IllegalStateException("run `java gate/Gate.java` once: it compiles the server harness");
        }
        String key = ScenarioHexDigest.sha256(Files.readString(source) + Files.getLastModifiedTime(classes));
        Path out = root.resolve(".worldline/playtest-driver/" + key.substring(0, 16));
        if (!Files.isRegularFile(out.resolve(name + ".class"))) {
            Files.createDirectories(out);
            compile(List.of("javac", "-J-Xmx1g", "-cp", classes.toString(), "-d", out.toString(),
                    source.toString()), out.resolve("javac.log"));
        }
        return out;
    }

    private void compile(List<String> command, Path log) throws Exception {
        if (execute(command, List.of(), log, System.getenv(), Map.of()) != 0) {
            throw new IllegalStateException("the harness does not compile; run `java gate/Gate.java`:\n"
                    + ExternalCandidateExecutor.tail(Files.readString(log)));
        }
    }

    private int execute(List<String> command, List<String> arguments, Path log, Map<String, String> environment,
            Map<String, String> more) throws Exception {
        List<String> line = new ArrayList<String>(command);
        line.addAll(arguments);
        line.set(0, Path.of(System.getProperty("java.home"), "bin", command.get(0)).toString());
        ProcessBuilder builder = new ProcessBuilder(line).directory(root.toFile()).redirectErrorStream(true)
                .redirectOutput(log.toFile());
        builder.environment().putAll(environment);
        builder.environment().putAll(more);
        builder.environment().keySet().removeAll(List.of("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY"));
        Process process = builder.start();
        process.getOutputStream().close();
        if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            ExternalCandidateExecutor.destroyTree(process);
            throw new IllegalStateException("the game timed out after " + timeoutSeconds + "s");
        }
        return process.exitValue();
    }
}
