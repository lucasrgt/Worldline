import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Computes unreachable-ledger totals and coordinates domain reachability calculations. */
final class DocValueCoverage {
    private DocValueCoverage() { }

    static void collect(Path root, Map<String, String> out) throws IOException {
        List<String[]> rows = DocValueFormat.readTsv(
                root.resolve("census/unreachable/unreachable.tsv"), true);
        Map<String, long[]> bySide = new LinkedHashMap<>();
        Map<String, long[]> byProof = new TreeMap<>();
        Map<String, long[]> b173DeadByCls = new HashMap<>();
        Map<String, long[]> m125DeadByCls = new HashMap<>();
        Map<String, long[]> b173ClientCat = new HashMap<>();
        Map<String, long[]> m125ClientCat = new HashMap<>();
        Map<String, long[]> b173RenderCat = new HashMap<>();
        long[] all = new long[8];

        for (String[] r : rows) {
            String game = r[0], side = r[1], kind = r[2], mapped = r[4], proof = r[7];
            long dm = Long.parseLong(r[5]), db = Long.parseLong(r[6]);
            addUnreachCounts(all, kind, dm, db);
            addUnreachCounts(bySide.computeIfAbsent(
                    DocValueEvidence.gameKey(game) + "." + side, k -> new long[8]), kind, dm, db);
            String pCat = proofCategory(proof);
            long[] pa = byProof.computeIfAbsent(pCat, k -> new long[4]);
            pa[0]++;
            pa[1] += dm;
            if ("nonterm-branch".equals(kind)) {
                pa[3] += db;
            } else {
                pa[2] += db;
            }
            recordSideDead(game, side, kind, mapped, dm, db,
                    b173DeadByCls, m125DeadByCls, b173ClientCat, m125ClientCat, b173RenderCat);
        }

        emitUnreachSummary("unreachable", all, out);
        DocValueFormat.put(out, "unreachable.rows.plain", DocValueFormat.plain(all[0]));
        for (Map.Entry<String, long[]> e : bySide.entrySet()) {
            emitUnreachSummary("unreachable." + e.getKey(), e.getValue(), out);
        }
        for (Map.Entry<String, long[]> e : byProof.entrySet()) {
            long[] v = e.getValue();
            String pk = "unreachable.proof." + e.getKey().replace(':', '.');
            DocValueFormat.put(out, pk + ".rows", DocValueFormat.comma(v[0]));
            DocValueFormat.put(out, pk + ".dead_methods", DocValueFormat.comma(v[1]));
            DocValueFormat.put(out, pk + ".dead_branches", DocValueFormat.comma(v[2]));
            DocValueFormat.put(out, pk + ".nonterm_branches", DocValueFormat.comma(v[3]));
        }
        DocValueDomainCoverage.collect(root, b173DeadByCls, m125DeadByCls,
                b173RenderCat, b173ClientCat, m125ClientCat, out);
        DocValueExtraCoverage.collect(root, b173RenderCat, b173ClientCat, m125ClientCat, out);
        DocValueAccount.collect(root, out);
    }

    private static void recordSideDead(String game, String side, String kind, String mapped,
            long dm, long db, Map<String, long[]> b173DeadByCls, Map<String, long[]> m125DeadByCls,
            Map<String, long[]> b173ClientCat, Map<String, long[]> m125ClientCat,
            Map<String, long[]> b173RenderCat) {
        if ("server".equals(side)) {
            Map<String, long[]> target = "b1.7.3".equals(game) ? b173DeadByCls : m125DeadByCls;
            long[] ca = target.computeIfAbsent(DocValueClassSets.simpleClass(mapped), k -> new long[3]);
            ca[0] += dm;
            if ("nonterm-branch".equals(kind)) {
                ca[2] += db;
            } else {
                ca[1] += db;
            }
            return;
        }
        if ("nonterm-branch".equals(kind)) {
            return;
        }
        String ccat = DocValueClassSets.clientCategory(mapped);
        Map<String, long[]> cTarget = "b1.7.3".equals(game) ? b173ClientCat : m125ClientCat;
        long[] cca = cTarget.computeIfAbsent(ccat, k -> new long[2]);
        cca[0] += dm;
        cca[1] += db;
        if ("b1.7.3".equals(game)) {
            String rcat = DocValueClassSets.renderCategory(mapped);
            if (rcat != null) {
                long[] rca = b173RenderCat.computeIfAbsent(rcat, k -> new long[2]);
                rca[0] += dm;
                rca[1] += db;
            }
        }
    }

    private static void addUnreachCounts(long[] a, String kind, long dm, long db) {
        a[0]++;
        switch (kind) {
            case "class" -> a[1]++;
            case "method" -> a[2]++;
            case "branch" -> a[3]++;
            case "handler" -> a[4]++;
            case "nonterm-branch" -> a[5]++;
            default -> throw new IllegalStateException("Unknown unreachable kind: " + kind);
        }
        a[6] += dm;
        if (!"nonterm-branch".equals(kind)) {
            a[7] += db;
        }
    }

    private static void emitUnreachSummary(String prefix, long[] a, Map<String, String> out) {
        DocValueFormat.put(out, prefix + ".rows", DocValueFormat.comma(a[0]));
        DocValueFormat.put(out, prefix + ".classes", DocValueFormat.comma(a[1]));
        DocValueFormat.put(out, prefix + ".methods_rows", DocValueFormat.comma(a[2]));
        DocValueFormat.put(out, prefix + ".branches_rows", DocValueFormat.comma(a[3]));
        DocValueFormat.put(out, prefix + ".handlers_rows", DocValueFormat.comma(a[4]));
        DocValueFormat.put(out, prefix + ".nonterm_rows", DocValueFormat.comma(a[5]));
        DocValueFormat.put(out, prefix + ".dead_methods", DocValueFormat.comma(a[6]));
        DocValueFormat.put(out, prefix + ".dead_branches", DocValueFormat.comma(a[7]));
        DocValueFormat.put(out, prefix + ".nonterm_branches", DocValueFormat.comma(a[5]));
    }

    private static String proofCategory(String proof) {
        int c1 = proof.indexOf(':');
        if (c1 < 0) {
            return proof;
        }
        int c2 = proof.indexOf(':', c1 + 1);
        return c2 < 0 ? proof : proof.substring(0, c2);
    }
}
