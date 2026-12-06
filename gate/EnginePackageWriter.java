import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Deterministic archive writer and checksum helpers for Worldline engine packaging. */
final class EnginePackageWriter {
    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(1980, 2, 1, 0, 0, 0);
    private static final int MAX_ENTRY_BYTES = 16_777_216;

    private EnginePackageWriter() { }

    static void collectDirectory(
            Path rootDir, String prefix, boolean allowClasses, Set<String> skipNames, Map<String, byte[]> out)
            throws IOException {
        if (!Files.isDirectory(rootDir)) throw new IllegalStateException("missing directory: " + rootDir);
        collectInto(rootDir, rootDir, prefix, allowClasses, skipNames, out);
    }

    static void addSingleFile(Path file, String entryName, Map<String, byte[]> out) throws IOException {
        if (!Files.isRegularFile(file)) throw new IllegalStateException("missing file: " + file);
        guardName(entryName, false);
        byte[] bytes = Files.readAllBytes(file);
        if (bytes.length > MAX_ENTRY_BYTES) throw new IllegalStateException("entry too large: " + entryName);
        if (out.putIfAbsent(entryName, bytes) != null)
            throw new IllegalStateException("duplicate archive entry: " + entryName);
    }

    static void writeJar(
            Path target, Map<String, byte[]> entries, String mainClass, String version, Path repoRoot)
            throws IOException {
        TreeMap<String, byte[]> sorted = new TreeMap<>(entries);
        putNoticeEntries(sorted, "META-INF/", repoRoot);
        Files.createDirectories(target.getParent());
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(target))) {
            writeEntry(jar, new JarEntry("META-INF/MANIFEST.MF"), manifest(mainClass, version));
            for (var entry : sorted.entrySet()) {
                writeEntry(jar, new JarEntry(entry.getKey()), entry.getValue());
            }
        }
    }

    static void writeZip(Path target, Map<String, byte[]> entries, Path repoRoot) throws IOException {
        TreeMap<String, byte[]> sorted = new TreeMap<>(entries);
        putNoticeEntries(sorted, "", repoRoot);
        Files.createDirectories(target.getParent());
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(target))) {
            for (var entry : sorted.entrySet()) {
                writeEntry(zip, new ZipEntry(entry.getKey()), entry.getValue());
            }
        }
    }

    static void writeJavadocJar(
            Path target, String artifactId, String version, Set<String> entryNames, Path repoRoot)
            throws IOException {
        Map<String, Set<String>> packages = new TreeMap<>();
        for (String name : entryNames) {
            if (!name.endsWith(".class") || name.equals("module-info.class")) continue;
            if (name.matches(".*\\$\\d+\\.class")) continue;
            int slash = name.lastIndexOf('/');
            String pkg = slash > 0 ? name.substring(0, slash).replace('/', '.') : "(default)";
            String cls = (slash >= 0 ? name.substring(slash + 1, name.length() - 6)
                    : name.substring(0, name.length() - 6)).replace('$', '.');
            packages.computeIfAbsent(pkg, ignored -> new TreeSet<>()).add(cls);
        }
        TreeMap<String, byte[]> docs = new TreeMap<>();
        String pkgList = String.join("\n", packages.keySet()) + (packages.isEmpty() ? "" : "\n");
        docs.put("element-list", pkgList.getBytes(StandardCharsets.UTF_8));
        docs.put("package-list", pkgList.getBytes(StandardCharsets.UTF_8));
        StringBuilder index = new StringBuilder("<!DOCTYPE html><html><head><meta charset=\"UTF-8\">")
                .append("<title>").append(artifactId).append(" ").append(version)
                .append("</title></head><body><h1>").append(artifactId).append(" ")
                .append(version).append(" API</h1><ul>");
        for (var entry : packages.entrySet()) {
            String pkg = entry.getKey();
            String path = pkg.replace('.', '/') + "/package-summary.html";
            index.append("<li><a href=\"").append(path).append("\">").append(pkg).append("</a></li>");
            StringBuilder page = new StringBuilder("<!DOCTYPE html><html><head><meta charset=\"UTF-8\">")
                    .append("<title>").append(pkg).append("</title></head><body><h1>Package ")
                    .append(pkg).append("</h1><ul>");
            for (String cls : entry.getValue()) page.append("<li><code>").append(cls).append("</code></li>");
            page.append("</ul></body></html>\n");
            docs.put(path, page.toString().getBytes(StandardCharsets.UTF_8));
        }
        index.append("</ul></body></html>\n");
        docs.put("index.html", index.toString().getBytes(StandardCharsets.UTF_8));
        writeJar(target, docs, null, version, repoRoot);
    }

    static LockStats inspectJar(Path jarPath) throws Exception {
        String fileHash = HexDigest.sha256Hex(Files.readAllBytes(jarPath));
        long bytes = Files.size(jarPath);
        int entries = 0;
        int classes = 0;
        StringBuilder manifestLines = new StringBuilder();
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            List<JarEntry> sorted = jar.stream().filter(e -> !e.isDirectory())
                    .sorted(Comparator.comparing(JarEntry::getName)).toList();
            for (JarEntry entry : sorted) {
                entries++;
                if (entry.getName().endsWith(".class")) classes++;
                byte[] content = jar.getInputStream(entry).readAllBytes();
                manifestLines.append(entry.getName()).append('=').append(HexDigest.sha256Hex(content)).append('\n');
            }
        }
        String entriesHash = HexDigest.sha256Hex(manifestLines.toString().getBytes(StandardCharsets.UTF_8));
        return new LockStats(bytes, fileHash, entries, classes, entriesHash);
    }

    private static void collectInto(
            Path base, Path dir, String prefix, boolean allowClasses, Set<String> skipNames, Map<String, byte[]> out)
            throws IOException {
        List<Path> children;
        try (Stream<Path> stream = Files.list(dir)) {
            children = stream.sorted().toList();
        }
        for (Path child : children) {
            if (Files.isDirectory(child)) {
                collectInto(base, child, prefix, allowClasses, skipNames, out);
                continue;
            }
            if (skipNames.contains(child.getFileName().toString())) continue;
            String rel = base.relativize(child).toString().replace('\\', '/');
            String name = prefix + rel;
            guardName(name, allowClasses);
            byte[] bytes = Files.readAllBytes(child);
            if (bytes.length > MAX_ENTRY_BYTES) throw new IllegalStateException("entry too large: " + name);
            if (out.putIfAbsent(name, bytes) != null)
                throw new IllegalStateException("duplicate archive entry: " + name);
        }
    }

    private static void guardName(String name, boolean allowClasses) {
        if (name.startsWith("net/minecraft/") || name.startsWith("com/mojang/")
                || name.contains("minecraft.jar") || name.contains("minecraft_server.jar")
                || name.endsWith(".jar") || name.endsWith(".zip")) {
            throw new IllegalStateException("forbidden release entry: " + name);
        }
        if (!allowClasses && name.endsWith(".class")) {
            throw new IllegalStateException("compiled class in source bundle: " + name);
        }
    }

    private static void putNoticeEntries(Map<String, byte[]> entries, String prefix, Path repoRoot)
            throws IOException {
        Path license = repoRoot.resolve("LICENSE");
        Path notices = repoRoot.resolve("THIRD_PARTY_NOTICES.md");
        if (!Files.isRegularFile(license) || !Files.isRegularFile(notices))
            throw new IllegalStateException("missing LICENSE or THIRD_PARTY_NOTICES.md");
        entries.putIfAbsent(prefix + "LICENSE", Files.readAllBytes(license));
        entries.putIfAbsent(prefix + "THIRD_PARTY_NOTICES.md", Files.readAllBytes(notices));
    }

    private static byte[] manifest(String mainClass, String version) {
        StringBuilder sb = new StringBuilder();
        sb.append("Manifest-Version: 1.0\r\n");
        sb.append("Implementation-Title: Worldline\r\n");
        sb.append("Implementation-Version: ").append(version).append("\r\n");
        sb.append("Implementation-Vendor: Project Lazuria\r\n");
        if (mainClass != null) sb.append("Main-Class: ").append(mainClass).append("\r\n");
        sb.append("\r\n");
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void writeEntry(ZipOutputStream out, ZipEntry entry, byte[] bytes) throws IOException {
        entry.setTimeLocal(FIXED_TIME);
        out.putNextEntry(entry);
        out.write(bytes);
        out.closeEntry();
    }

    static final record LockStats(long bytes, String sha256, int entryCount, int classCount, String entriesSha256) { }
}
