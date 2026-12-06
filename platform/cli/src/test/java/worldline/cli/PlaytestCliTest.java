package worldline.cli;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** CLI integration tests for {@code worldline testkit validate|compile|diff|run}. */
public final class TestKit2CliTest {
    private TestKit2CliTest() {
    }

    public static void main(String[] arguments) throws Exception {
        Path temp = Files.createTempDirectory("worldline-testkit2-cli-");
        try {
            Path scenario = temp.resolve("sample.wlscenario");
            Files.writeString(scenario, "worldline-scenario 2\n"
                    + "name cli-clock\n"
                    + "game b1.7.3\n"
                    + "variant vanilla\n"
                    + "domain server-simulation\n"
                    + "seed 17320110707\n"
                    + "ticks 20\n"
                    + "preload 16\n"
                    + "mobs 0\n"
                    + "anchor 0.5 64 0.5\n"
                    + "digest-every 10\n"
                    + "@ 1 set 0 100 0 1 0\n"
                    + "observe twins-match\n"
                    + "observe min-ticks 2\n", StandardCharsets.UTF_8);

            RunResult help = invoke("testkit", "--help");
            require(help.status == 0 && help.out.contains("worldline testkit run"), "help");

            RunResult validate = invoke("testkit", "validate", scenario.toString());
            require(validate.status == 0
                    && validate.out.contains("WORLDLINE_TESTKIT_VALIDATE=PASS")
                    && validate.out.contains("compiled.format=lockstep-script 1"),
                    "validate: " + validate.out + validate.err);

            Path compiled = temp.resolve("compiled.script");
            RunResult compile = invoke("testkit", "compile", scenario.toString(),
                    "--out=" + compiled);
            require(compile.status == 0
                    && compile.out.contains("WORLDLINE_TESTKIT_COMPILE=PASS")
                    && Files.readString(compiled, StandardCharsets.UTF_8)
                            .startsWith("lockstep-script 1\n"), "compile");

            Path left = temp.resolve("left.trace");
            Path right = temp.resolve("right.trace");
            String traceA = "lockstep-trace 1\nt 1 time=1 rng=aa\nb 0 100 0 1 0\n"
                    + "t 2 time=2 rng=bb\nb 0 101 0 76 5\nend 6\n";
            String traceB = traceA.replace("b 0 101 0 76 5", "b 0 101 0 75 5");
            Files.writeString(left, traceA, StandardCharsets.UTF_8);
            Files.writeString(right, traceB, StandardCharsets.UTF_8);

            RunResult same = invoke("testkit", "diff", "server-simulation",
                    left.toString(), left.toString());
            require(same.status == 0 && same.out.contains("WORLDLINE_TESTKIT_DIFF=MATCH"),
                    "diff match");

            RunResult diff = invoke("testkit", "diff", "server-simulation",
                    left.toString(), right.toString());
            require(diff.status == 3 && diff.out.contains("WORLDLINE_TESTKIT_DIFF=DIVERGED")
                    && diff.out.contains("first.unit=tick 2")
                    && diff.out.contains("first.field=block(0,101,0)"),
                    "diff diverged: " + diff.out);

            Path cand = temp.resolve("Cand.java");
            Files.writeString(cand, "import java.nio.file.Files;\n"
                    + "import java.nio.file.Path;\n"
                    + "public final class Cand {\n"
                    + "  public static void main(String[] a) throws Exception {\n"
                    + "    Files.copy(Path.of(a[0]), Path.of(a[1]));\n"
                    + "  }\n"
                    + "}\n", StandardCharsets.UTF_8);
            String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            String matchCmd = javaBin + " -Xmx256m " + cand + " " + left + " {output}";
            RunResult runOk = invoke("testkit", "run", scenario.toString(),
                    "--work=" + temp.resolve("work-ok"),
                    "--baseline=" + left,
                    "--candidate=" + matchCmd);
            require(runOk.status == 0 && runOk.out.contains("WORLDLINE_TESTKIT_RUN=PASS"),
                    "run match: " + runOk.out + runOk.err);

            Path diffOut = temp.resolve("diff.txt");
            String badCmd = javaBin + " -Xmx256m " + cand + " " + right + " {output}";
            RunResult runBad = invoke("testkit", "run", scenario.toString(),
                    "--work=" + temp.resolve("work-bad"),
                    "--baseline=" + left,
                    "--candidate=" + badCmd,
                    "--diff-out=" + diffOut);
            require(runBad.status == 3 && runBad.out.contains("WORLDLINE_TESTKIT_RUN=FAIL")
                    && runBad.out.contains("first.unit=tick 2")
                    && Files.readString(diffOut, StandardCharsets.UTF_8)
                            .contains("first.field=block(0,101,0)"),
                    "run diverge: " + runBad.out + runBad.err);
        } finally {
            try (var walk = Files.walk(temp)) {
                for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(p);
                }
            }
        }
        System.out.println("TestKit2CliTest passed");
    }

    private static RunResult invoke(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int status = WorldlineCli.run(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        return new RunResult(status, out.toString(StandardCharsets.UTF_8),
                err.toString(StandardCharsets.UTF_8));
    }

    private record RunResult(int status, String out, String err) {
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
