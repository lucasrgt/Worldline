import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Extracts deterministic counts from {@code tools/harness/subsystems/backport-surface-1.2.5.tsv}.
 */
final class DocValueBackport {
    private static final String LEDGER = "tools/harness/subsystems/backport-surface-1.2.5.tsv";

    private DocValueBackport() { }

    static void collect(Path root, Map<String, String> out) throws IOException {
        Path path = root.resolve(LEDGER);
        if (!Files.isRegularFile(path)) {
            return;
        }
        long total = 0;
        long mergedOverlaps = 0;
        long combinedSigShifts = 0;
        Map<String, Long> cls = new LinkedHashMap<>();
        Map<String, Long> corr = new LinkedHashMap<>();
        Map<String, Long> shifts = new LinkedHashMap<>();
        Map<String, Long> buckets = new LinkedHashMap<>();
        for (String[] r : DocValueFormat.readTsv(path, true)) {
            if (r.length < 11 || "mc125_member".equals(r[0])) {
                continue;
            }
            total++;
            if (r[1].contains("+")) {
                mergedOverlaps++;
            }
            cls.merge(r[2], 1L, Long::sum);
            corr.merge(r[4], 1L, Long::sum);
            boolean hasSemanticShift = false;
            if (!"-".equals(r[5])) {
                for (String tok : r[5].split(";")) {
                    shifts.merge(tok, 1L, Long::sum);
                    if (!"inherited-in-b1.7.3".equals(tok)
                            && !"retromcp-screen-collision".equals(tok)) {
                        hasSemanticShift = true;
                    }
                }
            }
            if ("signature-changed".equals(r[2]) && hasSemanticShift) {
                combinedSigShifts++;
            }
            if (!"-".equals(r[6])) {
                buckets.merge(r[6], 1L, Long::sum);
            }
        }
        DocValueFormat.put(out, "backport.total", DocValueFormat.comma(total));
        DocValueFormat.put(out, "backport.total.plain", DocValueFormat.plain(total));
        DocValueFormat.put(out, "backport.merged_overlaps", DocValueFormat.comma(mergedOverlaps));
        DocValueFormat.put(out, "backport.combined_sig_shifts",
                DocValueFormat.comma(combinedSigShifts));
        DocValueFormat.put(out, "backport.buckets", DocValueFormat.plain(buckets.size()));
        emitCounts("backport.cls.", cls, out);
        emitCounts("backport.corr.", corr, out);
        emitCounts("backport.shift.", shifts, out);
        for (Map.Entry<String, Long> e : buckets.entrySet()) {
            DocValueFormat.put(out, "backport.bucket." + e.getKey() + ".members",
                    DocValueFormat.comma(e.getValue()));
        }
    }

    private static void emitCounts(String prefix, Map<String, Long> map, Map<String, String> out) {
        for (Map.Entry<String, Long> e : map.entrySet()) {
            DocValueFormat.put(out, prefix + e.getKey(), DocValueFormat.comma(e.getValue()));
        }
    }
}
