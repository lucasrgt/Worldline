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

/** Decompiles a small fixture with the pinned patched Fernflower JAR and checks the FP-safe output. */
public final class FernflowerOutputCheck {
    private static final String DESCRIPTOR = "artifacts/toolchains/fernflower.properties";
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

    private final Path root = Paths.get("").toAbsolutePath().normalize();

    public static void main(String[] arguments) {
        if (arguments.length != 0) {
            System.err.println("usage: java tools/toolchains/FernflowerOutputCheck.java");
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
            System.out.println("Patched Fernflower output verified (" + EXPECTED.size() + " statements)");
        } finally {
            try (Stream<Path> walk = Files.walk(work)) {
                for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private static void run(Path directory, String... command) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).directory(directory.toFile())
                .redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(process.waitFor(120, TimeUnit.SECONDS) && process.exitValue() == 0,
                command[0] + " failed\n" + output);
    }

    private static String tool(String name) {
        boolean win = System.getProperty("os.name", "").toLowerCase().contains("win");
        return Path.of(System.getProperty("java.home"), "bin", name + (win ? ".exe" : "")).toString();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
