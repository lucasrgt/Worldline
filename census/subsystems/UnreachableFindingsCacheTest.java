import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;

/** Stored findings equal a fresh analysis; another JAR, another analyser or a damaged file analyses again. */
public final class UnreachableFindingsCacheTest {
    private UnreachableFindingsCacheTest() { }

    public static void main(String[] arguments) throws Exception {
        Path root = Files.createTempDirectory("worldline-findings-");
        try {
            Path store = root.resolve("store"), jar = jar(root.resolve("a.jar"), "HexDigest");
            var fresh = UnreachableAnalyzer.analyze(UnreachableClassFile.readJar(jar)).findings();
            require(new UnreachableFindingsCache(store, "s1", true).findings(jar).equals(fresh), "first run differs");
            require(count(store) == 1, "the findings were not stored");
            require(new UnreachableFindingsCache(store, "s1", true).findings(jar).equals(fresh),
                    "stored run differs");
            require(count(store) == 1, "the same key was stored twice");
            new UnreachableFindingsCache(store, "s2", true).findings(jar);
            require(count(store) == 2, "another analyser reused the findings");
            new UnreachableFindingsCache(store, "s1", true).findings(jar(root.resolve("b.jar"), "SafeTreeDelete"));
            require(count(store) == 3, "another JAR reused the findings");

            Path file = root.resolve("x.tsv");
            var finding = new UnreachableAnalyzer.Finding("branch", "a#b()V@3", 0, 2, "dead-branch:const-literal:1");
            UnreachableFindingsCache.write(file, Map.of("branch\ta#b()V@3", finding));
            String good = Files.readString(file);
            require(UnreachableFindingsCache.read(file).equals(Map.of("branch\ta#b()V@3", finding)), "round trip");
            Files.writeString(file, good.replace("\t2\t", "\t3\t"));
            require(UnreachableFindingsCache.read(file) == null, "an edited file was read");
            Files.writeString(file, good.substring(0, good.length() / 2));
            require(UnreachableFindingsCache.read(file) == null, "a cut file was read");
            require(UnreachableFindingsCache.read(root.resolve("none.tsv")) == null, "an absent file was read");
        } finally { SafeTreeDelete.delete(root); }
        System.out.println("  unreachable findings cache self-test: passed");
    }

    private static Path jar(Path target, String type) throws Exception {
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(target));
                var in = UnreachableFindingsCacheTest.class.getResourceAsStream(type + ".class")) {
            out.putNextEntry(new ZipEntry(type + ".class"));
            out.write(in.readAllBytes());
            out.closeEntry();
        }
        return target;
    }

    private static long count(Path store) throws Exception {
        try (var files = Files.list(store)) { return files.count(); }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
