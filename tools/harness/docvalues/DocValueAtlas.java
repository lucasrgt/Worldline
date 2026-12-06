import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Sensitivity Atlas sweep counts from oracles/harness/sensitivity/atlas-sweep.tsv (one row per defect:
 * game, domain, mutant, defect class, final status, case, how it was closed or why it remains).
 * Keys: atlas.sweep.{defects,domains,detected,closed,survived,not_activated} and the same per domain
 * as atlas.sweep.GAME.DOMAIN.KEY with GAME b173 or 125.
 */
final class DocValueAtlas {
    static final String FILE = "oracles/harness/sensitivity/atlas-sweep.tsv";
    private static final List<String> STATUSES = List.of("detected", "closed", "survived", "not-activated");

    private DocValueAtlas() { }

    static void collect(Path root, Map<String, String> out) throws IOException {
        Path file = root.resolve(FILE);
        if (!Files.isRegularFile(file)) {
            return;
        }
        Map<String, long[]> byDomain = new TreeMap<>();
        long[] total = new long[STATUSES.size() + 1];
        for (String[] row : DocValueFormat.readTsv(file, true)) {
            int index = STATUSES.indexOf(row[4]);
            if (index < 0) {
                throw new IllegalStateException(FILE + ": unknown status " + row[4] + " for " + row[2]);
            }
            String game = row[0].equals("1.2.5") ? "125" : "b173";
            long[] counts = byDomain.computeIfAbsent(game + "." + row[1], unused -> new long[STATUSES.size() + 1]);
            counts[0]++;
            counts[index + 1]++;
            total[0]++;
            total[index + 1]++;
        }
        put(out, "atlas.sweep", total);
        DocValueFormat.put(out, "atlas.sweep.domains", DocValueFormat.plain(byDomain.size()));
        for (Map.Entry<String, long[]> entry : byDomain.entrySet()) {
            put(out, "atlas.sweep." + entry.getKey(), entry.getValue());
        }
    }

    private static void put(Map<String, String> out, String prefix, long[] counts) {
        DocValueFormat.put(out, prefix + ".defects", DocValueFormat.plain(counts[0]));
        for (int i = 0; i < STATUSES.size(); i++) {
            String key = prefix + "." + STATUSES.get(i).replace('-', '_');
            DocValueFormat.put(out, key, DocValueFormat.plain(counts[i + 1]));
        }
    }
}
