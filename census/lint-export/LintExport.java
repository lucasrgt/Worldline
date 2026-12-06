import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * Launcher compiling and executing {@code census/lint-export/tool/*.java} against
 * {@code oracles/harness/HexDigest.java} without leaving build artifacts in the workspace.
 */
public final class LintExport {
    private LintExport() { }

    public static void main(String[] args) throws Exception {
        Path root = Path.of("").toAbsolutePath().normalize();
        Path classesDir = Files.createTempDirectory("worldline-lint-export-");
        try {
            compile(root, classesDir);
            invoke(root, classesDir, args);
        } finally {
            deleteTree(classesDir);
        }
    }

    private static void compile(Path root, Path classesDir) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("JDK compiler unavailable");
        }
        List<Path> sources = new ArrayList<>();
        sources.add(root.resolve("oracles/harness/HexDigest.java"));
        Path toolDir = root.resolve("census/lint-export/tool");
        try (var stream = Files.list(toolDir)) {
            stream.filter(p -> p.toString().endsWith(".java"))
                    .sorted()
                    .forEach(sources::add);
        }
        try (StandardJavaFileManager fm = compiler.getStandardFileManager(null, null, null)) {
            var units = fm.getJavaFileObjectsFromPaths(sources);
            List<String> opts = List.of("-d", classesDir.toString());
            boolean ok = compiler.getTask(null, fm, null, opts, null, units).call();
            if (!ok) {
                throw new IllegalStateException("Failed to compile census/lint-export/tool");
            }
        }
    }

    private static void invoke(Path root, Path classesDir, String[] args) throws Exception {
        URL[] urls = new URL[] { classesDir.toUri().toURL() };
        try (URLClassLoader loader = new URLClassLoader(urls, LintExport.class.getClassLoader())) {
            Class<?> mainClass = loader.loadClass("LintExportMain");
            Method runMethod = mainClass.getMethod("run", Path.class, String[].class);
            try {
                runMethod.invoke(null, root, args);
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof Exception cause) {
                    throw cause;
                }
                throw e;
            }
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        List<Path> entries = new ArrayList<>();
        collectPostOrder(dir, entries);
        for (Path entry : entries) {
            Files.deleteIfExists(entry);
        }
    }

    private static void collectPostOrder(Path path, List<Path> out) throws IOException {
        if (Files.isDirectory(path)) {
            List<Path> children = new ArrayList<>();
            try (var stream = Files.list(path)) {
                stream.sorted(Comparator.reverseOrder()).forEach(children::add);
            }
            for (Path child : children) {
                collectPostOrder(child, out);
            }
        }
        out.add(path);
    }
}
