import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Computes era-delta summary counts and functional/entity/item census table dimensions. */
final class DocValueTables {
    private DocValueTables() { }

    static void collect(Path root, Map<String, String> out) throws IOException {
        collectEraDelta(root, out);
        collectFunctionalCensus(root, out);
    }

    private static void collectEraDelta(Path root, Map<String, String> out) throws IOException {
        List<String[]> rows = DocValueFormat.readTsv(
                root.resolve("tools/harness/modscan/vanilla-era-delta-1.2.5-vs-b1.7.3.tsv"), true);
        Map<String, long[]> byConcept = new TreeMap<>();
        long[] tot = new long[8];
        for (String[] r : rows) {
            String concept = r[0], status = r[7];
            long[] c = byConcept.computeIfAbsent(concept, k -> new long[8]);
            c[0]++; tot[0]++;
            int clsIdx = switch (status) {
                case "same-semantics" -> 1;
                case "different-equivalent" -> 2;
                case "none" -> 3;
                default -> throw new IllegalStateException("Unknown class_status: " + status);
            };
            c[clsIdx]++; tot[clsIdx]++;
            long mTot = Long.parseLong(r[8]), mSame = Long.parseLong(r[9]);
            long mDiff = Long.parseLong(r[10]), mNone = Long.parseLong(r[11]);
            c[4] += mTot; c[5] += mSame; c[6] += mDiff; c[7] += mNone;
            tot[4] += mTot; tot[5] += mSame; tot[6] += mDiff; tot[7] += mNone;
        }
        DocValueFormat.put(out, "eradelta.concepts", DocValueFormat.plain(byConcept.size()));
        emitEraBucket("eradelta", tot, out);
        for (Map.Entry<String, long[]> e : byConcept.entrySet()) {
            emitEraBucket("eradelta.concept." + e.getKey(), e.getValue(), out);
        }
    }

    private static void emitEraBucket(String prefix, long[] a, Map<String, String> out) {
        DocValueFormat.put(out, prefix + ".classes", DocValueFormat.comma(a[0]));
        DocValueFormat.put(out, prefix + ".classes.same", DocValueFormat.comma(a[1]));
        DocValueFormat.put(out, prefix + ".classes.diff", DocValueFormat.comma(a[2]));
        DocValueFormat.put(out, prefix + ".classes.none", DocValueFormat.comma(a[3]));
        DocValueFormat.put(out, prefix + ".members", DocValueFormat.comma(a[4]));
        DocValueFormat.put(out, prefix + ".members.same", DocValueFormat.comma(a[5]));
        DocValueFormat.put(out, prefix + ".members.diff", DocValueFormat.comma(a[6]));
        DocValueFormat.put(out, prefix + ".members.none", DocValueFormat.comma(a[7]));
    }

    private static void collectFunctionalCensus(Path root, Map<String, String> out)
            throws IOException {
        Path base = root.resolve("behavior/functional-census");
        List<String[]> families = DocValueFormat.readTsv(base.resolve("families.tsv"), true);
        DocValueFormat.put(out, "func_census.families", DocValueFormat.plain(families.size()));
        long candTot = 0, verMinTot = 0;
        for (String[] f : families) {
            String fid = f[0], rel = f[1];
            long subj = Long.parseLong(f[3]), tmpl = Long.parseLong(f[4]);
            long cand = Long.parseLong(f[5]), verMin = Long.parseLong(f[6]);
            candTot += cand;
            verMinTot += verMin;
            String pk = "func_census.b173." + fid;
            DocValueFormat.put(out, pk + ".subjects", DocValueFormat.plain(subj));
            DocValueFormat.put(out, pk + ".templates", DocValueFormat.plain(tmpl));
            DocValueFormat.put(out, pk + ".candidates", DocValueFormat.comma(cand));
            DocValueFormat.put(out, pk + ".verified_min", DocValueFormat.comma(verMin));
            DocValueFormat.put(out, pk + ".claims_rows", DocValueFormat.plain(
                    DocValueFormat.readTsv(base.resolve(rel).resolve("claims.tsv"), true).size()));
        }
        DocValueFormat.put(out, "func_census.b173.candidates_total",
                DocValueFormat.comma(candTot));
        DocValueFormat.put(out, "func_census.b173.verified_total",
                DocValueFormat.comma(verMinTot));

        for (String grp : List.of("entities", "items")) {
            Path grpDir = base.resolve(grp);
            List<String[]> mRows = DocValueFormat.readTsv(grpDir.resolve("manifest.tsv"), true);
            int mCols = DocValueFormat.readTsvHeader(grpDir.resolve("manifest.tsv")).length;
            DocValueFormat.put(out, "census." + grp + ".manifest.rows",
                    DocValueFormat.plain(mRows.size()));
            DocValueFormat.put(out, "census." + grp + ".manifest.cols",
                    DocValueFormat.plain(mCols));
            for (String[] mr : mRows) {
                String ref = mr[0];
                String fileName = ref.substring(ref.lastIndexOf('/') + 1);
                String tKey = fileName.replace(".tsv", "");
                int tRows = DocValueFormat.readTsv(grpDir.resolve(fileName), true).size();
                int tCols = DocValueFormat.readTsvHeader(grpDir.resolve(fileName)).length;
                DocValueFormat.put(out, "census." + grp + "." + tKey + ".rows",
                        DocValueFormat.plain(tRows));
                DocValueFormat.put(out, "census." + grp + "." + tKey + ".rows.comma",
                        DocValueFormat.comma(tRows));
                DocValueFormat.put(out, "census." + grp + "." + tKey + ".cols",
                        DocValueFormat.plain(tCols));
            }
        }
    }
}
