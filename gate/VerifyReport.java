import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The stage timing report of one gate run. {@code .worldline/reports/verify.json} holds the last run;
 * {@code .worldline/reports/runs.jsonl} gains one line per run, so that runs can be compared
 * ({@code java gate/RunHistory.java}). Both name the commit, the branch and whether the tree was dirty.
 */
final class VerifyReport {
    private final Path root, path, ledger;
    private final String profile, commit, branch;
    private final boolean dirty;
    private final Instant started = Instant.now();
    private final long startNanos = System.nanoTime();
    private final List<Stage> stages = java.util.Collections.synchronizedList(new ArrayList<>()); // StepPool adds

    VerifyReport(Path root, String profile) {
        this.root = root; this.path = root.resolve(".worldline/reports/verify.json"); this.profile = profile;
        this.ledger = path.resolveSibling("runs.jsonl");
        this.commit = git("rev-parse", "HEAD"); this.branch = git("rev-parse", "--abbrev-ref", "HEAD");
        this.dirty = !git("status", "--porcelain").isEmpty();
    }

    void step(String name, Checked action) throws Exception {
        value(name, () -> { action.run(); return null; });
    }

    <T> T value(String name, Value<T> action) throws Exception {
        long start = System.nanoTime();
        try {
            T result = action.run(); stages.add(new Stage(name, elapsed(start), "passed")); return result;
        } catch (Exception error) {
            stages.add(new Stage(name, elapsed(start), "failed")); throw error;
        }
    }

    void finish(String status, Throwable error) {
        try {
            long totalMillis = elapsed(startNanos);
            String latency = error == null ? "measured" : "failed";
            Files.createDirectories(path.getParent());
            GateWorkMetrics.Metrics work = GateWorkMetrics.metrics();
            StringBuilder json = new StringBuilder("{\n  \"schema\": 2,\n  \"profile\": \"")
                    .append(escape(profile)).append("\",\n  \"status\": \"").append(status)
                    .append("\",\n  \"started\": \"").append(started).append("\",\n  \"elapsed_ms\": ")
                    .append(totalMillis).append(",\n  \"latency_class\": \"").append(latency)
                    .append("\",\n  \"run\": \"").append(started.toEpochMilli()).append('-')
                    .append(ProcessHandle.current().pid()).append("\",\n  \"commit\": \"").append(escape(commit))
                    .append("\",\n  \"branch\": \"").append(escape(branch)).append("\",\n  \"dirty\": ").append(dirty)
                    .append(",\n  \"os\": \"").append(escape(System.getProperty("os.name", "")))
                    .append("\",\n  \"java\": \"").append(escape(System.getProperty("java.runtime.version", "")))
                    .append("\",\n  \"work\": {\"modules_compiled\": ").append(work.modulesCompiled())
                    .append(", \"test_modules_compiled\": ").append(work.testModulesCompiled())
                    .append(", \"test_suites_executed\": ").append(work.testSuitesExecuted())
                    .append(", \"smoke_runners_compiled\": ").append(work.smokeRunnersCompiled())
                    .append("},\n  \"stages\": [\n");
            for (int index = 0; index < stages.size(); index++) {
                Stage stage = stages.get(index);
                json.append("    {\"name\": \"").append(escape(stage.name)).append("\", \"status\": \"")
                        .append(stage.status).append("\", \"elapsed_ms\": ").append(stage.millis).append('}');
                if (index + 1 < stages.size()) json.append(','); json.append('\n');
            }
            json.append("  ],\n  \"error\": ");
            if (error == null) json.append("null");
            else json.append('"').append(escape(error.getMessage() == null
                    ? error.getClass().getName() : error.getMessage())).append('"');
            // One line per run, without the stack trace; the escaped text holds no raw line break.
            Files.writeString(ledger, json.toString().replaceAll("\\n\\s*", " ").trim() + "}\n",
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            json.append(",\n  \"stack_trace\": ").append(error == null ? "null"
                    : '"' + escape(stackTrace(error)) + '"').append("\n}\n");
            Files.writeString(path, json.toString(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            System.out.println("  slowest: " + slowest());
            System.out.println("  report: " + root.relativize(path).toString().replace('\\', '/') + ", history in "
                    + root.relativize(ledger).toString().replace('\\', '/'));
        } catch (IOException reportError) {
            if (error != null) error.addSuppressed(reportError);
            else throw new IllegalStateException("could not write verify report", reportError);
        }
    }

    /** The three longest stages of this run. */
    private String slowest() {
        return List.copyOf(stages).stream()
                .sorted(Comparator.comparingLong((Stage stage) -> stage.millis).reversed()).limit(3)
                .map(stage -> stage.name + " " + stage.millis / 100 / 10.0 + " s")
                .reduce((left, right) -> left + ", " + right).orElse("no stage ran");
    }

    /** One line of git output, or empty when git cannot answer; the report never fails the gate. */
    private String git(String... arguments) {
        try {
            List<String> command = new ArrayList<>(List.of("git"));
            command.addAll(List.of(arguments));
            Process process = new ProcessBuilder(command).directory(root.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            process.getOutputStream().close();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return process.waitFor(60, TimeUnit.SECONDS) && process.exitValue() == 0 ? output.strip() : "";
        } catch (IOException unavailable) {
            return "";
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return "";
        }
    }

    private static long elapsed(long start) { return (System.nanoTime() - start) / 1_000_000L; }
    private static String stackTrace(Throwable error) {
        StringWriter value = new StringWriter(); error.printStackTrace(new PrintWriter(value));
        return value.toString();
    }
    static String escape(String value) {
        if (value == null) return "";
        StringBuilder escaped = new StringBuilder(value.length() + 16);
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '\\' -> escaped.append("\\\\");
                case '"' -> escaped.append("\\\"");
                case '\b' -> escaped.append("\\b");
                case '\f' -> escaped.append("\\f");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (character < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) character));
                    } else {
                        escaped.append(character);
                    }
                }
            }
        }
        return escaped.toString();
    }

    interface Checked { void run() throws Exception; }
    interface Value<T> { T run() throws Exception; }
    private static final class Stage {
        final String name, status; final long millis;
        Stage(String name, long millis, String status) {
            this.name = name; this.millis = millis; this.status = status;
        }
    }
}
