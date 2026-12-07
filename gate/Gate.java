import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Cross-platform, cross-worktree entry point for every repository gate. */
public final class Gate {
    private static final String INTERNAL = "WORLDLINE_GATE_INTERNAL";
    private final Path root = Path.of("").toAbsolutePath().normalize();
    private final Path control = controlDirectory();
    private final long waitMillis = waitMillis();

    private Gate() {}

    public static void main(String[] arguments) {
        try {
            if (Arrays.equals(arguments, new String[] {"--self-test"})) { selfTest(); return; }
            if (arguments.length > 0 && "--internal".equals(arguments[0])) {
                if (!"true".equals(System.getenv(INTERNAL)))
                    throw new IllegalStateException("internal Gate phase is not authorized");
                new Gate().executeInside(Arrays.copyOfRange(arguments, 1, arguments.length)); return;
            }
            if (arguments.length == 3 && "--hold".equals(arguments[0])) {
                hold(Path.of(arguments[1]), Long.parseLong(arguments[2])); return;
            }
            new Gate().execute(arguments);
        } catch (Exception error) {
            System.err.println("gate failed: " + error.getMessage()); System.exit(1);
        }
    }

    private void execute(String[] given) throws Exception {
        if (hook(given)) return;
        List<String> list = new ArrayList<>(Arrays.asList(given));
        boolean flag = list.remove("--fast");
        boolean fast = flag || "fast".equals(System.getenv("WORLDLINE_VERIFY"));
        String[] arguments = list.toArray(String[]::new);
        if (arguments.length > 0 && "--changed".equals(arguments[0]) && !flag) { changed(arguments); return; }
        validate(arguments);
        boolean verifies = arguments.length > 1 && "--server-lockstep".equals(arguments[0])
                && arguments[1].startsWith("verify");
        if (fast && (flag || arguments.length > 0) && !verifies)
            throw new IllegalArgumentException(String.join(" ", given) + " refuses WORLDLINE_VERIFY=fast:"
                    + " fast mode only confirms frozen evidence and never writes it; run it in full mode");
        boolean external = arguments.length == 2 && "--external-conformance".equals(arguments[0]);
        if (System.getenv("WORLDLINE_EXTERNAL_SERVER") != null && !external)
            throw new IllegalStateException("WORLDLINE_EXTERNAL_SERVER is only allowed for --external-conformance");
        DirectTool tool = directTool(arguments);
        if (tool != null) { Path classes = compileHarness(); List<String> command = new ArrayList<>(List.of(
                javaTool("java"), "-cp", classes.toString(), tool.main()));
            command.addAll(tool.args());
            Path runnerLog = root.resolve(".worldline/class-logs/" + tool.main() + "-runner.log");
            boolean record = "record".equals(System.getenv("WORLDLINE_CASE_DEPENDENCIES")); // CaseDependencies
            if (record) { Files.createDirectories(runnerLog.getParent()); Files.deleteIfExists(runnerLog);
                command.add(1, "-Xlog:class+load=info:file=" + runnerLog); }
            ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
            if (record) builder.environment().put("WORLDLINE_RUNNER_CLASS_LOG", runnerLog.toString());
            builder.environment().put("WORLDLINE_GATE_CONTROL", control.toString());
            if (fast) builder.environment().put("WORLDLINE_VERIFY", "fast");
            Process process = builder.start();
            process.getOutputStream().close(); int exit = waitFor(process, tool.timeout());
            if (exit != 0) System.exit(exit); return; }
        Files.createDirectories(control);
        executePhase(arguments, Arrays.equals(arguments, new String[] {"--runtime"}), true, false);
    }

    /** {@code --changed [BASE] [--plan]}: the default gate, then verify-fast of changed oracles. */
    private void changed(String[] arguments) throws Exception {
        List<String> args = new ArrayList<>(Arrays.asList(arguments).subList(1, arguments.length));
        boolean plan = args.remove("--plan");
        if (args.size() > 1 || args.size() == 1 && !args.get(0).matches("[A-Za-z0-9._/~^@-]+"))
            throw new IllegalArgumentException("usage: java gate/Gate.java --changed [BASE-REF] [--plan]");
        if (!plan) {
            Files.createDirectories(control);
            executePhase(new String[0], false, true, false);
        }
        List<String> command = new ArrayList<>(List.of(javaTool("java"), "-Xmx1g", "-cp",
                compileHarness().toString(), "ChangedOracles", plan ? "plan" : "run"));
        command.addAll(args);
        int exit = waitFor(new ProcessBuilder(command).directory(root.toFile()).inheritIO().start(), 0);
        if (exit != 0) System.exit(exit);
    }

    private void executePhase(String[] arguments, boolean runtime, boolean useSlot, boolean runtimeLease)
            throws Exception {
        int slots = useSlot ? verifySlots() : 0;
        List<String> command = new ArrayList<>(List.of(javaTool("java"),
                root.resolve("gate/FairLeaseCommand.java").toString(), root.toString(),
                control.toString(), Long.toString(waitMillis), Integer.toString(slots),
                Boolean.toString(runtime), Boolean.toString(runtimeLease)));
        command.addAll(Arrays.asList(arguments));
        int exit = waitFor(new ProcessBuilder(command).directory(root.toFile()).inheritIO().start(), 0);
        if (exit != 0) System.exit(exit);
    }

    private void executeInside(String[] arguments) throws Exception {
        Path classes = compileHarness(); int exit = launchVerify(classes, arguments, false);
        if (exit != 0) System.exit(exit);
    }

    /** {@code install-hooks}, and the {@code --commit-msg FILE} and {@code --pre-commit} hook entries. */
    private boolean hook(String[] arguments) throws Exception {
        if (Arrays.equals(arguments, new String[] {"install-hooks"})) {
            run(List.of("git", "config", "core.hooksPath", ".githooks"), root, 30);
            System.out.println("git hooks installed from .githooks/"); return true;
        }
        List<String> command;
        if (arguments.length == 2 && "--commit-msg".equals(arguments[0]))
            command = List.of("message", Path.of(arguments[1]).toAbsolutePath().toString());
        else if (Arrays.equals(arguments, new String[] {"--pre-commit"})) command = List.of("staged");
        else return false;
        List<String> process = new ArrayList<>(List.of(javaTool("java"), "-cp", compileHarness().toString(),
                "CommitPolicy"));
        process.addAll(command);
        int exit = waitFor(new ProcessBuilder(process).directory(root.toFile()).inheritIO().start(), 120);
        if (exit != 0) System.exit(exit);
        return true;
    }

    private static void validate(String[] arguments) {
        boolean valid = arguments.length == 0 || Arrays.equals(arguments, new String[] {"--runtime"})
                || directTool(arguments) != null;
        if (!valid) throw new IllegalArgumentException("usage: java gate/Gate.java [--runtime"
                + " | --qualify DOMAIN [--variant ID] | --qualify protocol --preflight | --qualify-changed"
                + " | --qualify-import REPORT COMMIT GAME-JDK"
                + " | --server-lockstep NAME [--game ID] [--fast] | --changed [BASE-REF] [--plan]"
                + " | --external-conformance SELECTOR | --reseal-jdk [--plan|--local|--seal|STEP...]"
                + " | --fleet COMMAND RUN ...]");
        for (int index = 1; index < arguments.length && !"--reseal-jdk".equals(arguments[0])
                && !"--fleet".equals(arguments[0])
                && !"--qualify-import".equals(arguments[0]) && !"--package-engine".equals(arguments[0])
                && !"package-engine".equals(arguments[0]); index += 2)
            if (!arguments[index].matches("[a-z0-9.]+(?:[-+][a-z0-9.]+)*"))
                throw new IllegalArgumentException("invalid selector: " + arguments[index]);
    }

    private static DirectTool directTool(String[] arguments) {
        if (arguments.length >= 1 && ("--package-engine".equals(arguments[0])
                || "package-engine".equals(arguments[0]))) {
            List<String> args = new ArrayList<>();
            args.add("--compile");
            for (int i = 1; i < arguments.length; i++) args.add(arguments[i]);
            return new DirectTool("EnginePackage", args, 600);
        }
        boolean variant = arguments.length == 4 && "--qualify".equals(arguments[0])
                && "--variant".equals(arguments[2]);
        if (Arrays.equals(arguments, new String[] {"--qualify-changed"}))
            return new DirectTool("ChangedDomains", List.of("run"), 86400);
        if (arguments.length == 4 && "--qualify-import".equals(arguments[0])) // ProtocolQualify checks them
            return new DirectTool("ProtocolQualify", List.of("--import", arguments[1], arguments[2], arguments[3]),
                    3600);
        if (Arrays.equals(arguments, new String[] {"--qualify", "protocol", "--preflight"}))
            return new DirectTool("ProtocolPreflight", List.of(), 600);
        if (arguments.length > 1 && "--fleet".equals(arguments[0])) // CaseFleetCommand checks its arguments
            return new DirectTool("CaseFleetCommand", List.of(arguments).subList(1, arguments.length), 172800);
        if (arguments.length > 0 && "--reseal-jdk".equals(arguments[0])) // GameJdkReseal checks its arguments
            return new DirectTool("GameJdkReseal", List.of(arguments).subList(1, arguments.length), 259200);
        boolean game = arguments.length == 4 && "--server-lockstep".equals(arguments[0])
                && "--game".equals(arguments[2]);
        if (arguments.length != 2 && !variant && !game) return null;
        return switch (arguments[0]) {
            case "--external-conformance" ->
                new DirectTool("ExternalConformance", List.of(arguments[1]), 14400);
            case "--qualify" -> new DirectTool("ExternalConformance",
                    List.of("--qualify=" + (variant ? arguments[3] : "vanilla") + "/" + arguments[1]), 14400);
            case "--server-lockstep" -> new DirectTool("ServerLockstep",
                    game ? List.of(arguments[1], "--game", arguments[3]) : List.of(arguments[1]), 14400);
            default -> null; };
    }

    private int verifySlots() {
        int configured = integerEnvironment("WORLDLINE_VERIFY_SLOTS",
                Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)));
        if (configured < 1 || configured > 32) throw new IllegalArgumentException(
                "WORLDLINE_VERIFY_SLOTS must be between 1 and 32");
        return configured;
    }

    private Path compileHarness() throws Exception {
        List<Path> sources = new ArrayList<>();
        // The gate class path; keep it equal to HarnessLayout.GATE_SOURCES.
        for (String folder : List.of("gate", "gate/pins", "gate/crosscheck", "gate/docvalues", "oracles/harness",
                "oracles/server-simulation", "oracles/protocol", "census/subsystems"))
            try (Stream<Path> stream = Files.list(root.resolve(folder))) {
                stream.filter(path -> path.toString().endsWith(".java")).forEach(sources::add); }
        sources.sort(null);
        Path output = root.resolve(".worldline/gate/classes");
        Path marker = output.getParent().resolve("sources.sha256");
        String digest = digest(sources);
        Files.createDirectories(output.getParent());
        // Gates started together in one worktree compile one at a time; the later ones reuse the result.
        try (FileChannel channel = FileChannel.open(output.getParent().resolve("compile.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            FileLock lock = channel.lock();
            try { return compileHarness(sources, output, marker, digest); } finally { lock.release(); }
        }
    }

    private Path compileHarness(List<Path> sources, Path output, Path marker, String digest) throws Exception {
        if (Files.isRegularFile(output.resolve("RepositoryVerify.class")) && Files.isRegularFile(marker)
                && Files.readString(marker, StandardCharsets.UTF_8).trim().equals(digest)) return output;
        recreate(output);
        List<String> arguments = new ArrayList<>(List.of("-encoding", "UTF-8", "--release", "21",
                "-Xlint:all,-options", "-Werror", "-d", quote(output.toString())));
        sources.forEach(path -> arguments.add(quote(path.toString())));
        Path args = output.getParent().resolve("javac.args"); Files.write(args, arguments, StandardCharsets.UTF_8);
        run(List.of(javaTool("javac"), "@" + args), root, 180); Files.delete(args);
        Files.writeString(marker, digest + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        return output;
    }

    private int launchVerify(Path classes, String[] arguments, boolean runtime) throws Exception {
        List<String> command = new ArrayList<>(List.of(
                javaTool("java"), "-cp", classes.toString(), "RepositoryVerify"));
        command.addAll(Arrays.asList(arguments));
        ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
        builder.environment().put("WORLDLINE_GATE_ACTIVE", "true");
        builder.environment().put("WORLDLINE_HARNESS_CP", classes.toString());
        builder.environment().put("WORLDLINE_GATE_CONTROL", control.toString());
        if (runtime) builder.environment().put("WORLDLINE_RUNTIME_LEASE",
                Long.toString(ProcessHandle.current().pid()));
        return waitFor(builder.start(), 0);
    }

    private static void selfTest() throws Exception {
        Path directory = Files.createTempDirectory("worldline-gate-");
        Path lock = directory.resolve("exclusive.lock");
        Path source = Path.of("gate/Gate.java").toAbsolutePath().normalize();
        String java = javaTool("java");
        String classpath = System.getenv("WORLDLINE_HARNESS_CP");
        List<String> command = classpath == null || classpath.isBlank()
                ? List.of(java, source.toString(), "--hold", lock.toString(), "450")
                : List.of(java, "-cp", classpath, "Gate", "--hold", lock.toString(), "450");
        long started = System.nanoTime();
        Process first = new ProcessBuilder(command).start();
        Process second = new ProcessBuilder(command).start();
        int one = waitFor(first, 15), two = waitFor(second, 15);
        long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        if (one != 0 || two != 0 || elapsed < 800L)
            throw new IllegalStateException("exclusive lock self-test failed; elapsed=" + elapsed);
        Files.deleteIfExists(lock); Files.deleteIfExists(directory);
        System.out.println("Gate self-test passed; serialized elapsed=" + elapsed + "ms");
    }

    private static void hold(Path path, long millis) throws Exception {
        Files.createDirectories(path.toAbsolutePath().normalize().getParent());
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.CREATE,
                StandardOpenOption.WRITE); FileLock lock = channel.lock()) {
            if (!lock.isValid()) throw new IllegalStateException("self-test lock is invalid");
            Thread.sleep(millis);
        }
    }

    private static int waitFor(Process process, int timeoutSeconds) throws Exception {
        try {
            if (timeoutSeconds == 0) return process.waitFor();
            if (process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) return process.exitValue();
            destroyTree(process); throw new IllegalStateException("process timed out after " + timeoutSeconds + "s");
        } catch (InterruptedException error) {
            destroyTree(process); Thread.currentThread().interrupt(); throw error;
        }
    }

    private static void run(List<String> command, Path directory, int timeout) throws Exception {
        Process process = new ProcessBuilder(command).directory(directory.toFile()).inheritIO().start();
        int exit = waitFor(process, timeout);
        if (exit != 0) throw new IllegalStateException(command.get(0) + " exited " + exit);
    }

    private static String quote(String value) { return "\"" + value.replace("\\", "/") + "\""; }

    private static void destroyTree(Process process) {
        process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
                .forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }

    private String digest(List<Path> sources) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(System.getProperty("java.version").getBytes(StandardCharsets.UTF_8));
        for (Path source : sources) {
            digest.update(root.relativize(source).toString().replace('\\', '/')
                    .getBytes(StandardCharsets.UTF_8));
            digest.update(Files.readAllBytes(source)); }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static Path controlDirectory() {
        String override = System.getenv("WORLDLINE_CONTROL_DIR");
        if (override != null && !override.isBlank()) return Path.of(override).toAbsolutePath().normalize();
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String base = os.contains("win") ? System.getenv("LOCALAPPDATA") : System.getenv("XDG_RUNTIME_DIR");
        if (base == null || base.isBlank()) base = System.getProperty("java.io.tmpdir");
        return Path.of(base).toAbsolutePath().normalize().resolve("worldline/locks");
    }

    private static long waitMillis() {
        return TimeUnit.SECONDS.toMillis(integerEnvironment("WORLDLINE_GATE_WAIT_SECONDS", 7200));
    }

    private static int integerEnvironment(String name, int fallback) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) return fallback;
        try { return Integer.parseInt(value); }
        catch (NumberFormatException error) { throw new IllegalArgumentException(name + " must be an integer"); }
    }

    private static String javaTool(String name) {
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        return Path.of(System.getProperty("java.home"), "bin", name + (windows ? ".exe" : "")).toString();
    }

    private static void recreate(Path target) throws Exception {
        if (Files.exists(target, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            Process process = new ProcessBuilder(javaTool("java"), Path.of(
                    "oracles/harness/SafeTreeDelete.java").toAbsolutePath().toString(), target.toString(),
                    target.getParent().getParent().toString()).inheritIO().start();
            if (waitFor(process, 60) != 0) throw new java.io.IOException("safe Gate class cleanup failed");
        }
        Files.createDirectories(target);
    }

    private record DirectTool(String main, List<String> args, int timeout) { }
}
