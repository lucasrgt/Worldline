import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Values of the Beta 1.7.3 branch account: tested, proved dead, and listed with a reason. */
final class DocValueAccount {
    private DocValueAccount() { }

    static void collect(Path root, Map<String, String> out) throws IOException {
        Map<String, Long> dead = new TreeMap<>(), listed = new TreeMap<>(), reasons = new TreeMap<>();
        for (String[] row : DocValueFormat.readTsv(root.resolve("census/unreachable/unreachable.tsv"), true))
            if (row[0].equals("b1.7.3")) dead.merge(part(row[1], row[4]), Long.parseLong(row[6]), Long::sum);
        for (String[] row : DocValueFormat.readTsv(root.resolve("census/unreachable/untested.tsv"), true)) {
            String part = part(row[0], row[3]);
            listed.merge(part, Long.parseLong(row[4]), Long::sum);
            reasons.merge(part + "." + row[1].replace('-', '_'), Long.parseLong(row[4]), Long::sum);
        }
        for (String part : List.of("server", "client"))
            for (String category : List.of("guard", "border", "other_side", "crafted_save", "host_fault",
                    "real_window", "witnessed", "rare_state"))
                reasons.putIfAbsent(part + "." + category, 0L);
        reasons.forEach((key, count) ->
                DocValueFormat.put(out, "account.b173." + key, DocValueFormat.comma(count)));
        for (String[] row : DocValueFormat.readTsv(root.resolve("census/unreachable/account.tsv"), true)) {
            String key = "account.b173." + row[0];
            long total = Long.parseLong(row[1]), tested = Long.parseLong(row[2]), copies = Long.parseLong(row[3]);
            long called = Long.parseLong(row[4]);
            long proved = dead.getOrDefault(row[0], 0L), gaps = reasons.getOrDefault(row[0] + ".rare_state", 0L);
            DocValueFormat.put(out, key + ".total", DocValueFormat.comma(total));
            DocValueFormat.put(out, key + ".tested", DocValueFormat.comma(tested));
            DocValueFormat.put(out, key + ".dead", DocValueFormat.comma(proved));
            DocValueFormat.put(out, key + ".called", DocValueFormat.comma(called));
            DocValueFormat.put(out, key + ".played", DocValueFormat.comma(tested - called));
            DocValueFormat.put(out, key + ".copies", DocValueFormat.comma(copies));
            DocValueFormat.put(out, key + ".listed", DocValueFormat.comma(listed.getOrDefault(row[0], 0L)));
            DocValueFormat.put(out, key + ".reasoned", DocValueFormat.comma(listed.getOrDefault(row[0], 0L) - gaps));
            DocValueFormat.put(out, key + ".tested_pct", DocValueFormat.pct1(tested, total - proved - copies));
            DocValueFormat.put(out, key + ".settled_pct", DocValueFormat.pct1(total - gaps, total));
            DocValueFormat.put(out, key + ".accounted_pct", DocValueFormat.pct1(
                    tested + proved + copies + listed.getOrDefault(row[0], 0L), total));
        }
    }

    private static String part(String side, String mapped) {
        return side.equals("client") && mapped.matches("(paulscode/|com/jcraft/|net/minecraft/src/J_).*")
                ? "library" : side;
    }
}
