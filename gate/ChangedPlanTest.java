import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Proves {@code Gate.java --changed [BASE] --plan} prints the oracle plan without running games or the gate. */
public final class ChangedPlanTest {
    private static final Path ROOT = Path.of("").toAbsolutePath().normalize();

    private ChangedPlanTest() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();

        Result plan = run(List.of(java, "-Xmx512m", "gate/Gate.java", "--changed", "HEAD", "--plan"));
        require(plan.exit == 0, "expected --changed HEAD --plan to exit 0:\n" + plan.output);
        String headerPattern = "changed oracles: \\d+ changed files since HEAD; "
                + "\\d+ of \\d+ targets selected, mode=fast";
        require(Pattern.compile(headerPattern).matcher(plan.output).find(),
                "unexpected plan header:\n" + plan.output);
        require(!plan.output.contains("Worldline repository verification"),
                "--plan must not run the full static gate:\n" + plan.output);
        require(!plan.output.contains("canary"),
                "--plan must not start the verify-fast canary:\n" + plan.output);

        Result bogus = run(List.of(java, "-Xmx512m", "gate/Gate.java", "--changed", "HEAD", "--plan", "--extra"));
        require(bogus.exit != 0, "expected extra --changed flag to fail closed");

        ChangedOracles oracles = new ChangedOracles(ROOT);
        List<ChangedOracles.Target> targets = oracles.targets();
        Map<ChangedOracles.Target, String> selected = oracles.select(targets,
                List.of("oracles/worldgen/TerrainOracle.java", "docs/reference/ci.md"));
        require(selected.keySet().stream().map(ChangedOracles.Target::id).toList()
                .equals(List.of("vanilla/worldgen", "1.2.5/vanilla/worldgen")),
                "unexpected selected targets: " + selected);
        System.out.println("  changed plan self-test: passed");
    }

    private static Result run(List<String> command) throws Exception {
        Process process = new ProcessBuilder(command).directory(ROOT.toFile()).redirectErrorStream(true).start();
        process.getOutputStream().close();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(process.waitFor(120, TimeUnit.SECONDS), "timed out: " + command);
        return new Result(process.exitValue(), output);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private record Result(int exit, String output) { }
}
