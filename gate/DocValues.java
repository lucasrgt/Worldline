import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/** Standalone CLI for regenerating (--write) or verifying (--check) repository doc values. */
public final class DocValues {
    private DocValues() { }

    public static void main(String[] arguments) throws Exception {
        String mode = "--check";
        Path root = Path.of("").toAbsolutePath().normalize();
        for (int i = 0; i < arguments.length; i++) {
            switch (arguments[i]) {
                case "--check", "--write", "--list" -> mode = arguments[i];
                case "--root" -> {
                    if (i + 1 >= arguments.length) {
                        throw new IllegalArgumentException("--root requires a directory");
                    }
                    root = Path.of(arguments[++i]).toAbsolutePath().normalize();
                }
                default -> throw new IllegalArgumentException(
                        "usage: java tools/harness/DocValues.java [--check|--write|--list] [--root DIR]");
            }
        }
        runWithCompiledClasses(root, mode);
    }

    private static void runWithCompiledClasses(Path root, String mode) throws Exception {
        try {
            invoke(Class.forName("DocValueSync"), root, mode);
            return;
        } catch (ClassNotFoundException ignored) {
            // Compile docvalues helpers when invoked directly via single-file source execution.
        }
        Path tempDir = Files.createTempDirectory("worldline-docvalues-");
        try {
            compile(root, tempDir);
            try (URLClassLoader loader = new URLClassLoader(
                    new URL[] {tempDir.toUri().toURL()}, DocValues.class.getClassLoader())) {
                invoke(Class.forName("DocValueSync", true, loader), root, mode);
            }
        } finally {
            deleteTree(tempDir);
        }
    }

    private static void invoke(Class<?> syncCls, Path root, String mode) throws Exception {
        String method = switch (mode) {
            case "--write" -> "write";
            case "--list" -> "print";
            default -> "execute";
        };
        Method m = syncCls.getDeclaredMethod(method, Path.class);
        m.setAccessible(true);
        try {
            m.invoke(null, root);
        } catch (java.lang.reflect.InvocationTargetException error) {
            Throwable cause = error.getCause();
            if (cause instanceof Exception ex) {
                throw ex;
            }
            throw error;
        }
    }

    private static void compile(Path root, Path out) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("No system Java compiler available");
        }
        List<String> args = new ArrayList<>(List.of(
                "-encoding", "UTF-8", "--release", "21", "-Xlint:all,-options", "-Werror",
                "-d", out.toString(),
                root.resolve("oracles/harness/StrictProperties.java").toString(),
                root.resolve("oracles/harness/SafeTreeDelete.java").toString(),
                root.resolve("oracles/server-simulation/ServerLockstepSubsystems.java").toString()));
        try (Stream<Path> stream = Files.list(root.resolve("tools/harness/docvalues"))) {
            stream.filter(p -> p.toString().endsWith(".java"))
                    .sorted()
                    .map(Path::toString)
                    .forEach(args::add);
        }
        int rc = compiler.run(null, null, null, args.toArray(String[]::new));
        if (rc != 0) {
            throw new IllegalStateException("Failed to compile docvalues (exit " + rc + ")");
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        List<Path> children;
        try (Stream<Path> stream = Files.list(dir)) {
            children = stream.toList();
        }
        for (Path child : children) {
            if (Files.isDirectory(child)) {
                deleteTree(child);
            } else {
                Files.deleteIfExists(child);
            }
        }
        Files.deleteIfExists(dir);
    }
}
