import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;

/** Shared four-process native capture protocol for declarative client and server families. */
public final class NativeDifferentialCapture {
    @FunctionalInterface
    interface Runner {
        String capture(Path root, List<String> command, int timeout) throws Exception;
    }

    private NativeDifferentialCapture() { }

    public static void execute(Path root, String id, Properties config) throws Exception {
        qualify(root, id, config, root.resolve(".worldline/smokes").resolve(id),
                TwinJava.resolve(), null, false, SmokeSupport::capture);
    }

    static void qualify(Path root, String id, Properties config, Path build, TwinJava twin,
            Path mappedBin, boolean compileOnly, Runner runner) throws Exception {
        require("1".equals(value(config, "native.capture.schema")), "unsupported native capture schema");
        Path smoke = root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(id);
        Path workspace = root.resolve(value(config, "workspace")).normalize();
        require(workspace.startsWith(root.resolve("local")), "native workspace escaped local inputs");
        String side = value(config, "side");
        require(side.equals("client") || side.equals("server"), "native side differs");
        boolean client = side.equals("client");
        String game = client ? "minecraft" : "minecraft_server";
        Path official = workspace.resolve("jars/" + game + ".jar");
        Path mappings = workspace.resolve("conf/mappings.tiny");
        String separator = System.getProperty("path.separator"), extra = "";
        List<String> options = new ArrayList<>();
        if (client) {
            Path lwjgl = workspace.resolve(value(config, "lwjgl.path"));
            Path natives = workspace.resolve("libraries/natives");
            if (!compileOnly) {
                verify(lwjgl, value(config, "lwjgl.jar.sha256"));
                verify(natives.resolve("lwjgl64.dll"), value(config, "lwjgl64.dll.sha256"));
            }
            options.add("-Djava.awt.headless=true");
            options.add("-Dorg.lwjgl.librarypath=" + natives.toAbsolutePath());
            extra = lwjgl.toString();
        }
        Files.createDirectories(build);
        Path classes = build.resolve("classes");
        Files.createDirectories(classes);
        List<String> compile = new ArrayList<>(List.of("javac", "--release", "8", "-encoding", "UTF-8",
                "-Xlint:all,-options", "-Werror", "-classpath", extra.isEmpty() ? "." : extra,
                "-d", classes.toString()));
        for (Path source : sources(root, id, config)) compile.add(source.toString());
        String main = value(config, "native.main");
        SmokeSupport.capture(root, compile);
        Path subjects = smoke.resolve("subjects.tsv");
        require(Files.isRegularFile(subjects), "native subjects.tsv absent: " + id);
        if (compileOnly) return;
        verify(official, value(config, side + ".jar.sha256"));
        verify(mappings, value(config, "mappings.tiny.sha256"));
        long subjectsCount = Files.readAllLines(subjects, StandardCharsets.UTF_8).stream()
                .skip(1).filter(line -> !line.isBlank()).count();
        Path binDir = mappedBin != null ? mappedBin : workspace.resolve(game + "/bin");
        Path toolShim = twin.major() < 21 && twin.javac() != null
                ? compileToolShim(root, build, twin) : null;
        int timeout = Integer.parseInt(config.getProperty("child.timeout.seconds", "300").trim());
        String prefix = value(config, "native.output.prefix"), baseline = null;
        for (String role : List.of("mapped", "official")) for (int attempt = 1; attempt <= 2; attempt++) {
            Path output = build.resolve(role + '-' + attempt + ".properties");
            String nativePath = role.equals("mapped")
                    ? binDir + separator + official : official.toString();
            List<String> command = new ArrayList<>();
            command.add(twin.executable());
            command.addAll(JvmThroughput.flags());
            if (toolShim != null) command.add("-Xbootclasspath/p:" + toolShim);
            command.addAll(options);
            command.addAll(List.of("-classpath", classes + separator + nativePath
                    + (extra.isEmpty() ? "" : separator + extra), main, role, mappings.toString(),
                    subjects.toString(), output.toString()));
            String log = runner.capture(root, command, timeout);
            Files.writeString(build.resolve(role + '-' + attempt + ".log"), log, StandardCharsets.UTF_8);
            require(SmokeSupport.line(log, prefix + "ROLE=").equals(role)
                    && SmokeSupport.line(log, prefix + "SUBJECTS=").equals(Long.toString(subjectsCount)),
                    "native capture role or family differs");
            String origin = SmokeSupport.line(log, prefix + "PROVENANCE=").replace('\\', '/');
            require(origin.contains(role.equals("mapped") ? game + "/bin/" : "jars/" + game + ".jar"),
                    "native capture provenance differs");
            String canonical = Files.readString(output, StandardCharsets.UTF_8);
            require(SmokeSupport.digest(output, "SHA-256").equals(
                    SmokeSupport.line(log, prefix + "SIGNATURE=")), "native capture output digest differs");
            if (baseline == null) baseline = canonical;
            else equivalent(baseline, canonical);
        }
        Path evidence = build.resolve("evidence.txt");
        Files.writeString(evidence, baseline, StandardCharsets.UTF_8);
        String signature = SmokeSupport.digest(evidence, "SHA-256");
        require(signature.equals(value(config, "expected.signature")),
                "native frozen signature differs: " + signature);
        System.out.println(prefix + "SET=" + value(config, "expected.signal"));
        System.out.println(prefix + "TRACE=" + value(config, "expected.trace"));
        System.out.println(prefix + "SIGNATURE=" + signature);
    }

    /** The row's native source closure and capture main, checked without compiling: the qualify preflight. */
    static List<Path> sources(Path root, String id, Properties config) {
        int count = Integer.parseInt(value(config, "native.sources.count"));
        require(count > 0 && count <= 64, "native source closure count differs");
        HashSet<String> unique = new HashSet<>();
        List<Path> sources = new ArrayList<>();
        for (int index = 1; index <= count; index++) {
            String source = value(config, "native.source." + index);
            require(sourcePath(source) && unique.add(source), "invalid native source closure: " + source);
            Path path = root.resolve(source);
            require(Files.isRegularFile(path), "native source is absent: " + source);
            sources.add(path);
        }
        String main = value(config, "native.main");
        require(main.matches("worldline[.][A-Za-z0-9_.]+"), "invalid native capture main");
        Path entry = root.resolve("oracles/protocol/scenarios").resolve(id)
                .resolve("src/" + main.replace('.', '/') + ".java");
        require(Files.isRegularFile(entry), "native capture main is absent: " + main);
        sources.add(entry);
        return sources;
    }

    static void selfTest() {
        require(sourcePath("playtest/api/src/main/java/worldline/testapi/Subject.java")
                && sourcePath("games/b1.7.3/adapters/server/src/testkit/java/worldline/b173server/Native.java")
                && !sourcePath("platform/engine-api/src/test/java/Probe.java")
                && sourcePath("platform/engine-api/src/main/java/worldline/api/Probe.java")
                && !sourcePath("games/b1.7.3/adapters/server/src/main/java/../../Foreign.java")
                && !sourcePath("games/../adapters/server/src/main/java/Foreign.java")
                && !sourcePath("adapters/b173-server/src/main/java/worldline/b173server/Native.java"),
                "native source confinement drift");
        equivalent("subject=one\n", "subject=one\n");
        try {
            equivalent("subject=one\n", "subject=two\n");
            throw new IllegalStateException("divergent native capture was accepted");
        } catch (IllegalArgumentException expected) { }
    }
    private static void equivalent(String first, String next) {
        if (first.isEmpty() || !first.equals(next))
            throw new IllegalArgumentException("native replica/oracle divergence");
    }
    private static boolean sourcePath(String path) {
        return path.matches("(?:games/[a-z0-9]+(?:[.][a-z0-9]+)*/(?:adapters|modules)/[a-z0-9-]+/src/(?:main|testkit)"
                + "|(?:platform|playtest)/[a-z0-9-]+/src/main)/java/[A-Za-z0-9_/]+[.]java");
    }
    private static void verify(Path path, String expected) throws Exception {
        require(SmokeSupport.digest(path, "SHA-256").equals(expected), "native input drift: " + path);
    }
    private static Path compileToolShim(Path root, Path build, TwinJava twin) throws Exception {
        Path shim = build.resolve("tool-shim");
        Path src = shim.resolve("src/javax/tools/ToolProvider.java");
        Files.createDirectories(src.getParent());
        String code = String.join("\n",
                "package javax.tools;",
                "import java.io.File;",
                "import java.lang.reflect.*;",
                "import java.net.URL;",
                "import java.net.URLClassLoader;",
                "import java.util.*;",
                "public final class ToolProvider {",
                "    private ToolProvider() {}",
                "    public static JavaCompiler getSystemJavaCompiler() {",
                "        try {",
                "            File home = new File(System.getProperty(\"java.home\"));",
                "            File jar = new File(home, \"../lib/tools.jar\");",
                "            if (!jar.isFile()) jar = new File(home, \"lib/tools.jar\");",
                "            URLClassLoader l = new URLClassLoader(",
                "                    new URL[] {jar.toURI().toURL()}, ToolProvider.class.getClassLoader());",
                "            final JavaCompiler c = (JavaCompiler) Class.forName(",
                "                    \"com.sun.tools.javac.api.JavacTool\", true, l)",
                "                    .getConstructor().newInstance();",
                "            return (JavaCompiler) Proxy.newProxyInstance(JavaCompiler.class.getClassLoader(),",
                "                    new Class<?>[] {JavaCompiler.class}, new InvocationHandler() {",
                "                public Object invoke(Object p, Method m, Object[] a) throws Throwable {",
                "                    if (\"run\".equals(m.getName()) && a != null && a.length == 4",
                "                            && a[3] instanceof String[]) {",
                "                        String[] raw = (String[]) a[3];",
                "                        List<String> clean = new ArrayList<String>(raw.length);",
                "                        for (int i = 0; i < raw.length; i++) {",
                "                            if (\"--release\".equals(raw[i]) && i + 1 < raw.length) i++;",
                "                            else clean.add(raw[i]);",
                "                        }",
                "                        a[3] = clean.toArray(new String[0]);",
                "                    }",
                "                    try { return m.invoke(c, a); }",
                "                    catch (InvocationTargetException e) { throw e.getCause(); }",
                "                }",
                "            });",
                "        } catch (Throwable t) { return null; }",
                "    }",
                "    public static DocumentationTool getSystemDocumentationTool() { return null; }",
                "    public static ClassLoader getSystemToolClassLoader() { return null; }",
                "}");
        Files.writeString(src, code + "\n", StandardCharsets.UTF_8);
        SmokeSupport.capture(root, List.of(twin.javac().toString(), "-d", shim.toString(), src.toString()));
        return shim;
    }
    private static String value(Properties values, String key) { return SmokeSupport.value(values, key); }
    private static void require(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
}
