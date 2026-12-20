import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * What the default gate needs from this machine, checked before its first step so that everything missing
 * is listed at once: a full git history, an LF checkout, the gate's own JDK as the {@code java} on PATH,
 * {@code python3}, {@code tokei}, and on Windows a checkout path short enough for the longest tracked file.
 * Without it each one fails a later step by itself, {@code tokei} only at {@code source-policy}.
 *
 * <p>{@code java gate/Prerequisites.java [--json]} prints the report alone; this file uses the JDK only.
 * {@code WORLDLINE_PREREQUISITES=skip} turns the gate step off. A note does not fail the step.
 */
public final class Prerequisites {
    /** One prerequisite: its name, what was found, the gate step that needs it, and whether it fails. */
    record Check(String name, String state, String detail, String neededBy) {
        boolean missing() { return state.equals("MISSING"); }
    }

    private Prerequisites() { }

    public static void main(String[] arguments) throws Exception {
        boolean json = arguments.length == 1 && arguments[0].equals("--json");
        if (arguments.length > (json ? 1 : 0))
            throw new IllegalArgumentException("usage: java gate/Prerequisites.java [--json]");
        List<Check> checks = checks(Path.of("").toAbsolutePath().normalize());
        System.out.println(json ? json(checks) : String.join("\n", lines(checks)));
        if (checks.stream().anyMatch(Check::missing)) System.exit(1);
    }

    /** The gate step: prints the report and fails with every missing prerequisite. */
    static void execute(Path root) throws Exception {
        if ("skip".equals(System.getenv("WORLDLINE_PREREQUISITES"))) {
            System.out.println("  prerequisites: skipped (WORLDLINE_PREREQUISITES=skip)");
            return;
        }
        List<Check> checks = checks(root);
        List<String> missing = lines(checks.stream().filter(Check::missing).toList());
        if (!missing.isEmpty())
            throw new IllegalStateException(missing.size() + " missing:\n" + String.join("\n", missing)
                    + "\n(java gate/Prerequisites.java prints the whole report)");
        lines(checks.stream().filter(check -> check.state().equals("note")).toList()).forEach(System.out::println);
        System.out.println("  prerequisites: " + checks.size() + " checked, none missing");
    }

    static List<Check> checks(Path root) throws Exception {
        List<Check> checks = new ArrayList<>();
        String shallow = run(root, "git", "rev-parse", "--is-shallow-repository");
        checks.add(shallow == null ? missing("git history", "git did not start", "oracle-consumers")
                : shallow.strip().equals("false") ? ok("git history", "full")
                : missing("git history", "shallow clone; run git fetch --unshallow", "commit-policy"));
        boolean crlf = new String(Files.readAllBytes(root.resolve("gate/Gate.java")), StandardCharsets.UTF_8)
                .contains("\r");
        checks.add(crlf ? missing("LF checkout", "tracked files are checked out with CRLF; check the tree out"
                + " again so that .gitattributes applies", "evidence-pins") : ok("LF checkout", "LF"));
        checks.add(pathJava(root));
        String python = run(root, "python3", "--version");
        checks.add(python == null ? missing("python3", "not on PATH", "pack-doctor")
                : ok("python3", python.strip()));
        checks.add(tokei(root));
        checks.add(pathLength(root));
        if (windows()) checks.add(new Check("host", "note", "the default gate is verified on Linux; on Windows"
                + " prefer WSL2", "-"));
        return checks;
    }

    /** The gate's steps start {@code java} from PATH, so it has to be the JDK that runs the gate. */
    private static Check pathJava(Path root) throws Exception {
        String own = System.getProperty("java.runtime.version");
        if (Runtime.version().feature() < 21) return missing("java on PATH", "the gate needs JDK 21, not " + own,
                "harness-self-tests");
        String settings = run(root, "java", "-XshowSettings:properties", "-version");
        if (settings == null) return missing("java on PATH", "no java on PATH; the gate runs on " + own,
                "harness-self-tests");
        String found = settings.lines().filter(line -> line.strip().startsWith("java.runtime.version ="))
                .map(line -> line.substring(line.indexOf('=') + 1).strip()).findFirst().orElse("unknown");
        return found.equals(own) ? ok("java on PATH", own) : missing("java on PATH", "PATH has " + found
                + " but the gate runs on " + own + "; its steps start java from PATH", "harness-self-tests");
    }

    private static Check tokei(Path root) throws Exception {
        String version = run(root, "tokei", "--version");
        if (version == null) return missing("tokei", "not on PATH (cargo install tokei)", "source-policy");
        String pinned = Files.readAllLines(root.resolve("gate/quality/tokei-pins.properties")).stream()
                .filter(line -> line.startsWith("version=")).map(line -> line.substring(8).strip())
                .findFirst().orElse("");
        boolean same = pinned.isEmpty() || version.contains(pinned);
        return new Check("tokei", same ? "ok" : "note", version.strip() + (same ? "" : "; CI pins " + pinned),
                "source-policy");
    }

    /** Windows opens no path of 260 characters or more unless git and the JDK are told to. */
    private static Check pathLength(Path root) throws Exception {
        if (!windows()) return ok("path length", "not limited on this host");
        String tracked = run(root, "git", "ls-files");
        if (tracked == null) return missing("path length", "git did not start", "oracle-consumers");
        int prefix = root.toString().length() + 1;
        long over = tracked.lines().filter(file -> prefix + file.length() >= 260).count();
        int longest = tracked.lines().mapToInt(String::length).max().orElse(0);
        if (over == 0) return ok("path length", "longest tracked path is " + (prefix + longest) + " characters");
        String enabled = run(root, "git", "config", "--get", "core.longpaths");
        if (enabled != null && enabled.strip().equals("true")) return ok("path length", "core.longpaths is set");
        return missing("path length", over + " tracked files reach 260 characters under " + root
                + "; set core.longpaths or use a checkout path of at most " + (258 - longest) + " characters",
                "protocol-preflight");
    }

    private static Check ok(String name, String detail) { return new Check(name, "ok", detail, "-"); }

    private static Check missing(String name, String detail, String neededBy) {
        return new Check(name, "MISSING", detail, neededBy);
    }

    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    static List<String> lines(List<Check> checks) {
        return checks.stream().map(check -> String.format("  %-8s %s: %s%s", check.state(), check.name(),
                check.detail(), check.missing() ? " (needed by: " + check.neededBy() + ")" : "")).toList();
    }

    static String json(List<Check> checks) {
        List<String> items = new ArrayList<>();
        for (Check check : checks) items.add("{\"name\":" + quote(check.name()) + ",\"state\":"
                + quote(check.state()) + ",\"detail\":" + quote(check.detail()) + ",\"neededBy\":"
                + quote(check.neededBy()) + "}");
        return "[" + String.join(",", items) + "]";
    }

    private static String quote(String text) {
        String escaped = text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
        return "\"" + escaped + "\"";
    }

    /** The output of a command, stderr included, or null when it did not start or did not exit with 0. */
    private static String run(Path root, String... command) throws Exception {
        Process process;
        try {
            process = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true).start();
        } catch (java.io.IOException notFound) {
            return null;
        }
        process.getOutputStream().close();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!process.waitFor(60, TimeUnit.SECONDS)) process.destroyForcibly();
        return process.isAlive() || process.exitValue() != 0 ? null : output;
    }
}
