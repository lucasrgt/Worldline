package worldline.cli;

import java.io.Closeable;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.lazuria.playtest.PlaytestExtension;
import org.lazuria.playtest.PlaytestSpec;

/** Loads specs from a compiled class directory, a spec JAR, or a Java source directory. */
final class TestSpecLoader implements Closeable {
    private static final long MAX_JAR_BYTES = 67_108_864L;
    private final URLClassLoader loader;
    private final URL source;
    private final Path sourcePath;
    private final Path tempCompiledDir;

    TestSpecLoader(Path source) throws IOException { this(source, Collections.emptyList()); }
    TestSpecLoader(Path source, List<Path> classpath) throws IOException {
        Path real = source.toRealPath();
        if (!Files.isDirectory(real)) {
            require(Files.isRegularFile(real) && real.toString().endsWith(".jar")
                    && Files.size(real) > 0 && Files.size(real) <= MAX_JAR_BYTES,
                    "spec source must be a non-empty JAR or class directory");
        }
        Path compiled = null;
        if (Files.isDirectory(real) && hasExtension(real, ".java") && !hasExtension(real, ".class")) {
            compiled = compileSources(real, classpath);
            sourcePath = compiled;
        } else {
            sourcePath = real;
        }
        tempCompiledDir = compiled;
        this.source = sourcePath.toUri().toURL();
        List<URL> urls = new ArrayList<>(); urls.add(this.source);
        require(classpath.size() <= 256, "spec classpath contains more than 256 entries");
        for (Path entry : classpath) {
            Path dependency = entry.toRealPath();
            require(Files.isDirectory(dependency) || Files.isRegularFile(dependency)
                    && dependency.toString().endsWith(".jar") && Files.size(dependency) > 0
                    && Files.size(dependency) <= MAX_JAR_BYTES, "invalid spec classpath entry: " + entry);
            urls.add(dependency.toUri().toURL());
        }
        loader = new URLClassLoader(urls.toArray(new URL[0]), PlaytestSpec.class.getClassLoader());
    }

    ClassLoader classLoader() { return loader; }
    /** The compiled specs: a folder or a JAR. */
    Path path() { return sourcePath; }

    PlaytestSpec load(String name) throws ReflectiveOperationException {
        require(name != null && name.matches(
                "[A-Za-z_$][A-Za-z0-9_$]*(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)*"),
                "invalid spec class name");
        Class<? extends PlaytestSpec> type = Class.forName(name, true, loader).asSubclass(PlaytestSpec.class);
        require(type.getProtectionDomain().getCodeSource() != null
                && source.equals(type.getProtectionDomain().getCodeSource().getLocation()),
                "spec class was not loaded from the selected source");
        return type.getDeclaredConstructor().newInstance();
    }
    List<PlaytestSpec> loadAll(String name) throws ReflectiveOperationException, IOException {
        if (name != null && !"*".equals(name)) return Collections.singletonList(load(name));
        List<PlaytestSpec> specs = new ArrayList<>();
        for (String candidate : classNames()) {
            Class<?> type = Class.forName(candidate, false, loader);
            if (!PlaytestSpec.class.isAssignableFrom(type) || type == PlaytestSpec.class
                    || type.isInterface() || Modifier.isAbstract(type.getModifiers())) continue;
            @SuppressWarnings("unchecked")
            Class<? extends PlaytestSpec> spec = (Class<? extends PlaytestSpec>) type;
            require(spec.getProtectionDomain().getCodeSource() != null
                    && source.equals(spec.getProtectionDomain().getCodeSource().getLocation()),
                    "discovered spec was not loaded from the selected source");
            specs.add(spec.getDeclaredConstructor().newInstance());
        }
        require(!specs.isEmpty(), "no PlaytestSpec classes discovered"); return specs;
    }
    /** The extensions among the specs, and those that a JAR on the classpath names in its services file. */
    List<PlaytestExtension> extensions() throws ReflectiveOperationException, IOException {
        Map<Class<?>, PlaytestExtension> found = new LinkedHashMap<>();
        for (String candidate : classNames()) {
            Class<?> type = Class.forName(candidate, false, loader);
            if (PlaytestExtension.class.isAssignableFrom(type) && !Modifier.isAbstract(type.getModifiers()))
                found.put(type, (PlaytestExtension) type.getDeclaredConstructor().newInstance());
        }
        for (PlaytestExtension named : ServiceLoader.load(PlaytestExtension.class, loader))
            found.putIfAbsent(named.getClass(), named);
        return new ArrayList<>(found.values());
    }
    private List<String> classNames() throws IOException {
        List<String> values = new ArrayList<>();
        if (Files.isDirectory(sourcePath)) {
            List<Path> files = new ArrayList<>();
            collectFiles(sourcePath, files);
            for (Path path : files) add(values, sourcePath.relativize(path).toString().replace('\\', '/'));
        } else try (JarFile jar = new JarFile(sourcePath.toFile())) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement(); if (!entry.isDirectory()) add(values, entry.getName());
            }
        }
        Collections.sort(values); return values;
    }
    private static Path compileSources(Path sourceDir, List<Path> classpath) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        require(compiler != null, "cannot compile specs without a JDK compiler: " + sourceDir);
        List<Path> sources = new ArrayList<>();
        collectFiles(sourceDir, sources);
        sources.removeIf(p -> !p.toString().endsWith(".java"));
        require(!sources.isEmpty(), "no PlaytestSpec classes discovered");
        Path out = Files.createTempDirectory("playtest-spec-classes-");
        StringBuilder cp = new StringBuilder(System.getProperty("java.class.path", ""));
        for (Path entry : classpath) cp.append(java.io.File.pathSeparator).append(entry.toAbsolutePath());
        List<String> args = new ArrayList<>();
        args.add("--release"); args.add("8");
        args.add("-d"); args.add(out.toString());
        if (cp.length() > 0) { args.add("-classpath"); args.add(cp.toString()); }
        for (Path src : sources) args.add(src.toAbsolutePath().toString());
        java.io.ByteArrayOutputStream diag = new java.io.ByteArrayOutputStream();
        if (compiler.run(null, diag, diag, args.toArray(new String[0])) != 0)
            throw new IllegalArgumentException("failed to compile specs:\n" + diag.toString(StandardCharsets.UTF_8));
        return out;
    }
    private static boolean hasExtension(Path dir, String ext) throws IOException {
        List<Path> files = new ArrayList<>();
        collectFiles(dir, files);
        for (Path f : files) if (f.toString().endsWith(ext)) return true;
        return false;
    }
    private static void collectFiles(Path dir, List<Path> out) throws IOException {
        try (var stream = Files.list(dir)) {
            for (Path child : stream.toList()) {
                if (Files.isDirectory(child)) collectFiles(child, out);
                else if (Files.isRegularFile(child)) out.add(child);
            }
        }
    }
    private static void add(List<String> values, String name) {
        if (!name.endsWith(".class") || name.indexOf('$') >= 0 || name.equals("module-info.class")
                || name.endsWith("package-info.class")) return;
        require(values.size() < 10_000, "spec source contains more than 10000 classes");
        values.add(name.substring(0, name.length() - 6).replace('/', '.'));
    }
    @Override public void close() throws IOException {
        loader.close();
        if (tempCompiledDir != null) {
            try { RuntimeAcquisition.deleteTree(tempCompiledDir); }
            catch (Exception error) { System.err.println("playtest: cannot delete " + tempCompiledDir + ": " + error); }
        }
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
}
