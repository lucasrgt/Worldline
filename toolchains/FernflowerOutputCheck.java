import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Decompiles two small fixtures with the pinned patched Fernflower JAR. The text of the first must keep its
 * floating-point order. The second is compiled again and run: a {@code finally} around a loop must run once,
 * at the end of the loop, as in the class it came from.
 */
public final class FernflowerOutputCheck {
    private static final String DESCRIPTOR = "toolchains/artifacts/fernflower.properties";
    private static final String FIXTURE = String.join("\n",
            "public class A {",
            "  static double dadd(double a, double b, double c) { return a + (b + c); }",
            "  static double dmul(double a, double b, double c) { return a * (b * c); }",
            "  static float fadd(float a, float b, float c) { return a + (b + c); }",
            "  static float fmul(float a, float b, float c) { return a * (b * c); }",
            "  static double dleft(double a, double b, double c) { return (a + b) + c; }",
            "  static int iadd(int a, int b, int c) { return a + (b + c); }",
            "  static int imul(int a, int b, int c) { return a * (b * c); }",
            "  static boolean nan(double a, double b) { return !(a <= b); }",
            "}", "");
    /** Expected decompiled statements: float/double nesting kept, int nesting and left nesting flat. */
    private static final List<String> EXPECTED = List.of(
            "return var0 + (var2 + var4);",
            "return var0 * (var2 * var4);",
            "return var0 + (var1 + var2);",
            "return var0 * (var1 * var2);",
            "return var0 + var2 + var4;",
            "return var0 + var1 + var2;",
            "return var0 * var1 * var2;",
            "return !(var0 <= var2);");

    /**
     * A loop at the very start of a {@code try}. {@code thread} leaves it by its condition or by an exception,
     * like the two network threads. {@code console} also has a {@code catch}, like the remote console of 1.2.5.
     * {@code later} has a statement before the loop, which was always right.
     */
    private static final String LOOPS = String.join("\n",
            "public class L {",
            "  static StringBuilder log = new StringBuilder(); static int turns; static boolean go;",
            "  static Object lock = new Object();",
            "  static boolean on() { return turns-- > 0; }",
            "  static void work(int fail) throws java.io.IOException {",
            "    log.append('w'); if (turns == fail) throw new java.io.IOException(); }",
            "  static void thread(int fail) {",
            "    try { while (on()) { while (turns == 9) turns = 2;",
            "        try { work(fail); } catch (java.io.IOException e) { log.append('e'); if (fail == 1) throw",
            "            new IllegalStateException(); } }",
            "    } finally { synchronized (lock) { log.append('F'); } } }",
            "  static void console(int fail) {",
            "    try { while (go) { work(fail); go = --turns > 0; }",
            "    } catch (Exception e) { log.append('x'); } finally { log.append('F'); } }",
            "  static void later(int fail) {",
            "    try { log.append('s'); while (on()) { try { work(fail); } catch (java.io.IOException e) {",
            "        log.append('e'); return; } } } finally { log.append('F'); } }",
            "  public static void main(String[] a) {",
            "    for (int fail : new int[] {-1, 1, 2, 7}) for (int n = 0; n < 5; n++) {",
            "      turns = n; try { thread(fail); } catch (IllegalStateException e) { log.append('!'); }",
            "      log.append(' '); turns = n; go = n > 0; console(fail); log.append(' '); turns = n; later(fail);",
            "      log.append(' '); }",
            "    System.out.print(log); }",
            "}", "");

    private final Path root = Paths.get("").toAbsolutePath().normalize();

    public static void main(String[] arguments) {
        if (arguments.length != 0) {
            System.err.println("usage: java toolchains/FernflowerOutputCheck.java");
            System.exit(2);
        }
        try {
            new FernflowerOutputCheck().execute();
        } catch (Exception error) {
            System.err.println("fernflower output check failed: " + error.getMessage());
            System.exit(1);
        }
    }

    private void execute() throws Exception {
        Properties config = new Properties();
        try (Reader reader = Files.newBufferedReader(root.resolve(DESCRIPTOR), StandardCharsets.UTF_8)) {
            config.load(reader);
        }
        Path jar = root.resolve(config.getProperty("local.path").trim())
                .resolve(config.getProperty("artifact.path").trim()).normalize();
        require(Files.isRegularFile(jar), "patched Fernflower JAR is absent: " + jar);
        Path work = Files.createTempDirectory("fernflower-output-check");
        try {
            Path source = work.resolve("src/A.java"), classes = work.resolve("classes"), out = work.resolve("out");
            Files.createDirectories(source.getParent());
            Files.createDirectories(classes);
            Files.createDirectories(out);
            Files.writeString(source, FIXTURE, StandardCharsets.UTF_8);
            run(work, tool("javac"), "--release", "8", "-nowarn", "-d", classes.toString(), source.toString());
            run(work, tool("java"), "-Xmx256m", "-cp", jar.toString(),
                    "de.fernflower.main.decompiler.ConsoleDecompiler",
                    classes.resolve("A.class").toString(), out.toString());
            String decompiled = Files.readString(out.resolve("A.java"), StandardCharsets.UTF_8);
            for (String statement : EXPECTED) {
                require(decompiled.contains(statement), "missing `" + statement + "` in:\n" + decompiled);
            }
            loops(work, jar);
            System.out.println("Patched Fernflower output verified (" + EXPECTED.size()
                    + " statements, a finally block around a loop)");
        } finally {
            try (Stream<Path> walk = Files.walk(work)) {
                for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    /** Runs {@link #LOOPS}, then its decompiled and recompiled copy: both must print the same. */
    private static void loops(Path work, Path jar) throws IOException, InterruptedException {
        Path source = work.resolve("loops/L.java"), official = work.resolve("official");
        Path decompiled = work.resolve("decompiled"), again = work.resolve("again");
        for (Path directory : List.of(source.getParent(), official, decompiled, again))
            Files.createDirectories(directory);
        Files.writeString(source, LOOPS, StandardCharsets.UTF_8);
        run(work, tool("javac"), "--release", "8", "-nowarn", "-d", official.toString(), source.toString());
        run(work, tool("java"), "-Xmx256m", "-cp", jar.toString(),
                "de.fernflower.main.decompiler.ConsoleDecompiler",
                official.resolve("L.class").toString(), decompiled.toString());
        run(work, tool("javac"), "--release", "8", "-nowarn", "-d", again.toString(),
                decompiled.resolve("L.java").toString());
        String want = run(work, tool("java"), "-Xmx64m", "-cp", official.toString(), "L");
        String got = run(work, tool("java"), "-Xmx64m", "-cp", again.toString(), "L");
        require(want.startsWith("F F sF wF wF swF ") && want.split("F", -1).length == 61,
                "the loop fixture itself changed: " + want);
        require(got.equals(want), "a finally block around a loop runs at the wrong time:\n  class      " + want
                + "\n  decompiled " + got + "\n" + Files.readString(decompiled.resolve("L.java")));
    }

    private static String run(Path directory, String... command) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).directory(directory.toFile())
                .redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(process.waitFor(120, TimeUnit.SECONDS) && process.exitValue() == 0,
                command[0] + " failed\n" + output);
        return output;
    }

    private static String tool(String name) {
        boolean win = System.getProperty("os.name", "").toLowerCase().contains("win");
        return Path.of(System.getProperty("java.home"), "bin", name + (win ? ".exe" : "")).toString();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
