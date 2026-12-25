package worldline.cli;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.lazuria.playtest.MatchResult;
import org.lazuria.playtest.Matcher;
import org.lazuria.playtest.PlaytestExtension;
import org.lazuria.playtest.Registry;

/** The command line finds the extensions of a project and those of a JAR on --classpath. */
public final class ExtensionLoaderTest {
    static int registered;

    private ExtensionLoaderTest() {}

    public static void main(String[] arguments) throws Exception {
        Path source = Files.createTempDirectory("worldline-extension-source-");
        Files.writeString(source.resolve("Even.java"), "import org.lazuria.playtest.*;\n"
                + "public final class Even implements PlaytestExtension {\n"
                + "  @Matcher public static MatchResult isEven(Integer value) {\n"
                + "    return value % 2 == 0 ? MatchResult.pass() : MatchResult.fail(value + \" is odd\");\n  }\n}\n");
        Files.writeString(source.resolve("EvenSpec.java"), "import org.lazuria.playtest.*;\n"
                + "public final class EvenSpec extends PlaytestSpec {\n  @Override protected void define() {\n"
                + "    Playtest.test(\"four\", () -> Expect.expect(4).to(Even::isEven));\n"
                + "    Playtest.test(\"five\", () -> Expect.expect(5).to(Even::isEven));\n  }\n}\n");
        Path jar = Files.createTempFile("worldline-extension-", ".jar");
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            output.putNextEntry(new JarEntry("META-INF/services/" + PlaytestExtension.class.getName()));
            output.write((Packaged.class.getName() + "\n").getBytes(StandardCharsets.US_ASCII));
            output.closeEntry();
        }
        String told = run(source, "--classpath=" + jar, 1);
        require(registered == 1 && told.contains("5 is odd") && told.contains("1 failed | 1 passed"), told);
        Files.writeString(source.resolve("Even.java"), Files.readString(source.resolve("Even.java"))
                .replace("public static MatchResult", "static MatchResult"));
        told = run(source, "--no-unicode", 101);
        require(told.contains("Even.isEven: a @Matcher must be public static and return MatchResult"), told);
        System.out.println("ExtensionLoaderTest passed");
    }

    public static final class Packaged implements PlaytestExtension {
        @Override public void register(Registry registry) { registered++; }
        @Matcher public static MatchResult any(Object value) { return MatchResult.pass(); }
    }

    private static String run(Path source, String option, int status) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PrintStream print = new PrintStream(output, true, "UTF-8");
        int code = SpecRun.run(new String[] {"test", "run", source.toString(), option, "--no-runtime",
                "--artifacts=" + Files.createTempDirectory("worldline-extension-artifacts-")}, print, print);
        String told = output.toString("UTF-8");
        require(code == status, "exit " + code + ": " + told);
        return told;
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
