import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Methods and branches that a frozen case forces by hand although the ledger proves that no game runs them.
 * JaCoCo counts them as covered, so the reachable numbers leave them out ({@code census/unreachable/forced.tsv}).
 */
final class DocValueForced {
    private static final long[] NONE = new long[2];

    private DocValueForced() { }

    /** Class name -> forced methods and branches; each count is at most what the ledger proves dead there. */
    static Map<String, long[]> byClass(Path root, String game, String side) throws IOException {
        Map<String, long[]> forced = new HashMap<>();
        Path table = root.resolve("census/unreachable/forced.tsv");
        if (!Files.isRegularFile(table)) {
            return forced;
        }
        for (String[] r : DocValueFormat.readTsv(table, true)) {
            if (game.equals(r[0]) && side.equals(r[1])) {
                forced.put(r[2], new long[] {Long.parseLong(r[3]), Long.parseLong(r[4])});
            }
        }
        Map<String, long[]> dead = new HashMap<>();
        for (String[] r : DocValueFormat.readTsv(root.resolve("census/unreachable/unreachable.tsv"), true)) {
            if (game.equals(r[0]) && side.equals(r[1])) {
                String mapped = r[4].split("[#@]", 2)[0];
                long[] sum = dead.computeIfAbsent(mapped.substring(mapped.lastIndexOf('/') + 1), k -> new long[2]);
                sum[0] += Long.parseLong(r[5]);
                sum[1] += Long.parseLong(r[6]);
            }
        }
        for (Map.Entry<String, long[]> e : forced.entrySet()) {
            long[] sum = dead.getOrDefault(e.getKey(), NONE);
            if (e.getValue()[0] > sum[0] || e.getValue()[1] > sum[1]) {
                throw new IllegalStateException("forced.tsv has more than the dead part of " + e.getKey());
            }
        }
        return forced;
    }

    static long[] of(Map<String, long[]> forced, String name) {
        return forced.getOrDefault(name, NONE);
    }
}
