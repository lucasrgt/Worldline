import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keeps what the analyser found in one official JAR. The analysis takes minutes and depends only on the JAR, the
 * JDK and the analyser's own sources, so its key covers exactly those; the ledger is still compared on every run.
 * {@code WORLDLINE_TEST_CACHE=off} analyses again.
 */
final class UnreachableFindingsCache {
    private static final String SCHEMA = "unreachable-findings 1";
    private final Path directory;
    private final String sources;
    private final boolean reuse;

    UnreachableFindingsCache(Path directory, String sources, boolean reuse) {
        this.directory = directory;
        this.sources = sources;
        this.reuse = reuse;
    }

    static UnreachableFindingsCache of(Path root) throws Exception {
        String control = System.getenv("WORLDLINE_GATE_CONTROL");
        Path base = control == null || control.isBlank() ? root.resolve(".worldline/control") : Path.of(control);
        MessageDigest digest = HexDigest.sha256();
        for (String source : new CaseKeys(root, null).closure(HarnessLayout.GATE_SOURCES,
                List.of("UnreachableAnalyzer"), Set.of())) {
            digest.update((source + "\0").getBytes(StandardCharsets.UTF_8));
            digest.update(Files.readAllBytes(root.resolve(source)));
        }
        return new UnreachableFindingsCache(base.resolve("cache/unreachable-findings"),
                HexFormat.of().formatHex(digest.digest()),
                !"off".equalsIgnoreCase(System.getenv().getOrDefault("WORLDLINE_TEST_CACHE", "on")));
    }

    /** The findings in {@code jar}, by the analyser's own key: stored ones when the key matches. */
    Map<String, UnreachableAnalyzer.Finding> findings(Path jar) throws Exception {
        String key = HexDigest.sha256Hex((SCHEMA + "\0" + sources + "\0" + System.getProperty("java.runtime.version")
                + "\0" + HexDigest.sha256Hex(Files.readAllBytes(jar))).getBytes(StandardCharsets.UTF_8));
        Path file = directory.resolve(key + ".tsv");
        Map<String, UnreachableAnalyzer.Finding> stored = reuse ? read(file) : null;
        if (stored != null) return stored;
        Map<String, UnreachableAnalyzer.Finding> found =
                UnreachableAnalyzer.analyze(UnreachableClassFile.readJar(jar)).findings();
        write(file, found);
        return found;
    }

    /** The stored findings, or null when the file is absent, damaged or cut short. */
    static Map<String, UnreachableAnalyzer.Finding> read(Path file) throws Exception {
        if (!Files.isRegularFile(file)) return null;
        String text = Files.readString(file, StandardCharsets.UTF_8);
        int split = text.lastIndexOf("sha256\t");
        if (split < 0 || !text.substring(split).strip().equals("sha256\t" + sha(text.substring(0, split))))
            return null;
        Map<String, UnreachableAnalyzer.Finding> findings = new HashMap<>();
        for (String line : text.substring(0, split).split("\n")) {
            String[] cell = line.split("\t", -1);
            findings.put(cell[0] + "\t" + cell[1], new UnreachableAnalyzer.Finding(cell[0], cell[1],
                    Integer.parseInt(cell[2]), Integer.parseInt(cell[3]), cell[4]));
        }
        return findings;
    }

    static void write(Path file, Map<String, UnreachableAnalyzer.Finding> findings) throws Exception {
        List<String> lines = new ArrayList<>();
        for (UnreachableAnalyzer.Finding f : findings.values())
            lines.add(String.join("\t", f.kind(), f.obfTarget(), Integer.toString(f.deadMethods()),
                    Integer.toString(f.deadBranches()), f.proof()) + "\n");
        lines.sort(null);
        String body = String.join("", lines);
        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), "findings-", ".tmp");
        Files.writeString(temporary, body + "sha256\t" + sha(body) + "\n", StandardCharsets.UTF_8);
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String sha(String text) throws Exception {
        return HexDigest.sha256Hex(text.getBytes(StandardCharsets.UTF_8));
    }
}
