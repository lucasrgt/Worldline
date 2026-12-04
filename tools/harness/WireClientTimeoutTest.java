import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/** Self-test for {@link WireClientTimeout} resolution, precedence, bounds, and process reaping. */
public final class WireClientTimeoutTest {
    private static final Path ROOT = Path.of("").toAbsolutePath().normalize();

    private WireClientTimeoutTest() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        Path classes = ROOT.resolve(".worldline/wire-client-timeout-test");
        if (Files.exists(classes)) SafeTreeDelete.delete(classes);
        Files.createDirectories(classes);
        try {
            JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
            require(compiler != null, "no system Java compiler");
            int exit = compiler.run(null, null, null, "-encoding", "UTF-8", "--release", "21",
                    "-d", classes.toString(),
                    ROOT.resolve("tools/harness/wire/proxy/WireClientTimeout.java").toString());
            require(exit == 0, "WireClientTimeout.java failed to compile");
            try (URLClassLoader loader = new URLClassLoader(new URL[] {classes.toUri().toURL()},
                    WireClientTimeoutTest.class.getClassLoader())) {
                Class<?> type = loader.loadClass("WireClientTimeout");
                Method resolve = type.getMethod("resolve", Integer.class, String.class, String.class);
                Method parse = type.getMethod("parse", String.class, String.class);
                Method awaitExit = type.getMethod("awaitClientExit", Process.class, int.class);
                require(Integer.valueOf(120).equals(resolve.invoke(null, null, null, null)),
                        "default timeout must be 120 s");
                require(Integer.valueOf(240).equals(resolve.invoke(null, null, null, " 240 ")),
                        "env override failed");
                require(Integer.valueOf(300).equals(resolve.invoke(null, null, "300", "240")),
                        "system property must override env");
                require(Integer.valueOf(45).equals(resolve.invoke(null, 45, "300", "240")),
                        "CLI flag must override system property and env");
                reject(parse, "0");
                reject(parse, "-5");
                reject(parse, "3601");
                reject(parse, "abc");
                String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
                Process fast = new ProcessBuilder(List.of(java, "-version"))
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
                require(Integer.valueOf(0).equals(awaitExit.invoke(null, fast, 30)),
                        "fast subprocess must return 0");
            }
            System.out.println("WireClientTimeoutTest: ok");
        } finally {
            SafeTreeDelete.delete(classes);
        }
    }

    private static void reject(Method parse, String value) throws Exception {
        try {
            parse.invoke(null, value, "test");
        } catch (ReflectiveOperationException expected) {
            if (expected.getCause() instanceof IllegalArgumentException) return;
            throw expected;
        }
        throw new IllegalStateException("expected failure for timeout value: " + value);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
