import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/** Computes subsystem census, mod-surface ledger, run-loop/server-main census, and repo counts. */
final class DocValueCensus {
    private DocValueCensus() { }

    static void collect(Path root, Map<String, String> out) throws IOException {
        collectSubsystems(root, out);
        collectModSurfaces(root, out);
        collectExecutionCensuses(root, out);
        collectRepoMeta(root, out);
    }

    private static void collectSubsystems(Path root, Map<String, String> out) throws IOException {
        List<String[]> rows = DocValueFormat.readTsv(
                root.resolve("census/subsystems/census.tsv"), true);
        Map<String, long[]> byKind = new LinkedHashMap<>();
        long[] tot = new long[4];
        for (String[] r : rows) {
            String kind = r[1], status = r[4];
            long[] k = byKind.computeIfAbsent(kind, unused -> new long[4]);
            k[0]++;
            tot[0]++;
            int idx = switch (status) {
                case "COVERED" -> 1;
                case "PARTIAL" -> 2;
                case "UNCOVERED" -> 3;
                default -> throw new IllegalStateException("Unknown subsystem status: " + status);
            };
            k[idx]++;
            tot[idx]++;
        }
        DocValueFormat.put(out, "subsystems.total", DocValueFormat.plain(tot[0]));
        DocValueFormat.put(out, "subsystems.covered", DocValueFormat.plain(tot[1]));
        DocValueFormat.put(out, "subsystems.partial", DocValueFormat.plain(tot[2]));
        DocValueFormat.put(out, "subsystems.uncovered", DocValueFormat.plain(tot[3]));
        DocValueFormat.put(out, "subsystems.kinds", DocValueFormat.plain(byKind.size()));
        for (Map.Entry<String, long[]> e : byKind.entrySet()) {
            long[] v = e.getValue();
            String pk = "subsystems.kind." + e.getKey();
            DocValueFormat.put(out, pk + ".total", DocValueFormat.plain(v[0]));
            DocValueFormat.put(out, pk + ".covered", DocValueFormat.plain(v[1]));
            DocValueFormat.put(out, pk + ".partial", DocValueFormat.plain(v[2]));
            DocValueFormat.put(out, pk + ".uncovered", DocValueFormat.plain(v[3]));
            DocValueFormat.put(out, pk + ".covered_ratio", v[1] + "/" + v[0]);
        }
    }

    private static void collectModSurfaces(Path root, Map<String, String> out) throws IOException {
        Path base = root.resolve("census/mod-surface");
        long bLocal = emitLedger(base.resolve("mod-surface-b1.7.3.tsv"), "modsurface.b173.local", out);
        long bComm = emitLedger(base.resolve("mod-surface-b1.7.3-community.tsv"),
                "modsurface.b173.community", out);
        long bUnion = emitLedger(base.resolve("mod-surface-b1.7.3-union.tsv"),
                "modsurface.b173.union", out);
        DocValueFormat.put(out, "modsurface.b173.community_only",
                DocValueFormat.comma(bUnion - bLocal));
        DocValueFormat.put(out, "modsurface.b173.local_only",
                DocValueFormat.comma(bUnion - bComm));

        long mLocal = emitLedger(base.resolve("mod-surface-1.2.5.tsv"), "modsurface.125.local", out);
        long mComm = emitLedger(base.resolve("mod-surface-1.2.5-community.tsv"),
                "modsurface.125.community", out);
        long mUnion = emitLedger(base.resolve("mod-surface-1.2.5-union.tsv"),
                "modsurface.125.union", out);
        DocValueFormat.put(out, "modsurface.125.community_only",
                DocValueFormat.comma(mUnion - mLocal));
        DocValueFormat.put(out, "modsurface.125.local_only",
                DocValueFormat.comma(mUnion - mComm));

        collectMcArchive(base, "b1.7.3", "modsurface.b173", out);
        collectMcArchive(base, "1.2.5", "modsurface.125", out);

        emitGaps(base.resolve("mod-surface-gaps-b1.7.3.tsv"), "modsurface.b173.gaps", out);
        emitGaps(base.resolve("mod-surface-gaps-1.2.5.tsv"), "modsurface.125.gaps", out);
        emitLauncherPacks(base, "b1.7.3", "modsurface.b173", bUnion, out);
        emitLauncherPacks(base, "1.2.5", "modsurface.125", mUnion, out);
    }

    /** The launcher-pack corpus ledger, its union with local and community, and its gaps. */
    private static void emitLauncherPacks(Path base, String game, String prefix, long union,
            Map<String, String> out) throws IOException {
        emitLedger(base.resolve("mod-surface-" + game + "-launcherpacks.tsv"),
                prefix + ".launcherpacks", out);
        long all = emitLedger(base.resolve("mod-surface-" + game + "-union-launcherpacks.tsv"),
                prefix + ".union_launcherpacks", out);
        DocValueFormat.put(out, prefix + ".launcherpacks_only", DocValueFormat.comma(all - union));
        emitGaps(base.resolve("mod-surface-gaps-" + game + "-launcherpacks.tsv"),
                prefix + ".launcherpacks_gaps", out);
    }

    /**
     * The MCArchive corpus ledger, its gap list against the local plus community union, and the
     * union of all three corpora as a surface set: the union ledger's rows plus the MCArchive
     * rows it lacks. A surface keeps one evidence status, so the set union is exact for surfaces,
     * covered and uncovered; it carries no {@code calling_mods}.
     */
    private static void collectMcArchive(Path base, String game, String prefix,
            Map<String, String> out) throws IOException {
        Path mca = base.resolve("mod-surface-" + game + "-mcarchive.tsv");
        emitLedger(mca, prefix + ".mcarchive", out);
        emitGaps(base.resolve("mod-surface-gaps-" + game + "-mcarchive.tsv"),
                prefix + ".mcarchive.gaps", out);
        Map<String, String> all = new TreeMap<>();
        Path union = base.resolve("mod-surface-" + game + "-union.tsv");
        for (String[] r : DocValueFormat.readTsv(union, true)) {
            all.put(r[0] + "\t" + r[1], r[3]);
        }
        long only = 0;
        for (String[] r : DocValueFormat.readTsv(mca, true)) {
            if (all.putIfAbsent(r[0] + "\t" + r[1], r[3]) == null) {
                only++;
            }
        }
        long covered = all.values().stream().filter(v -> v.startsWith("covered-")).count();
        DocValueFormat.put(out, prefix + ".mcarchive_only", DocValueFormat.comma(only));
        DocValueFormat.put(out, prefix + ".all.total", DocValueFormat.comma(all.size()));
        DocValueFormat.put(out, prefix + ".all.uncovered",
                DocValueFormat.comma(all.size() - covered));
        DocValueFormat.put(out, prefix + ".all.covered_pct", DocValueFormat.comma(covered)
                + " (" + DocValueFormat.pct1(covered, all.size()) + ")");
    }

    private static long emitLedger(Path file, String prefix, Map<String, String> out)
            throws IOException {
        List<String[]> rows = DocValueFormat.readTsv(file, true);
        Map<String, Long> byStatus = new TreeMap<>();
        for (String s : List.of("covered-server", "covered-render", "covered-client",
                "covered-client-1.2.5", "covered-wire", "covered-saves",
                "uncovered-client", "uncovered-render-hook", "uncovered-server",
                "uncovered-other", "uncovered-unreachable-vanilla")) {
            byStatus.put(s, Long.valueOf(0L));
        }
        Map<String, long[]> byKind = new TreeMap<>();
        for (String k : List.of("class", "field", "method", "override", "reflect")) {
            byKind.put(k, new long[3]);
        }
        long covered = 0, uncovered = 0;
        for (String[] r : rows) {
            long[] kArr = byKind.computeIfAbsent(r[1], unused -> new long[3]);
            kArr[0]++;
            byStatus.merge(r[3], Long.valueOf(1L), Long::sum);
            if (r[3].startsWith("covered-")) {
                covered++;
                kArr[1]++;
            } else {
                uncovered++;
                kArr[2]++;
            }
        }
        long total = rows.size();
        DocValueFormat.put(out, prefix + ".total", DocValueFormat.comma(total));
        DocValueFormat.put(out, prefix + ".covered", DocValueFormat.comma(covered));
        DocValueFormat.put(out, prefix + ".uncovered", DocValueFormat.comma(uncovered));
        DocValueFormat.put(out, prefix + ".covered_pct",
                DocValueFormat.comma(covered) + " (" + DocValueFormat.pct1(covered, total) + ")");
        DocValueFormat.put(out, prefix + ".uncovered_pct",
                DocValueFormat.comma(uncovered) + " (" + DocValueFormat.pct1(uncovered, total) + ")");
        DocValueFormat.put(out, prefix + ".pct", DocValueFormat.pct1(covered, total));
        DocValueFormat.put(out, prefix + ".pct_uncov", DocValueFormat.pct1(uncovered, total));
        DocValueFormat.put(out, prefix + ".covered_ratio",
                DocValueFormat.comma(covered) + " / " + DocValueFormat.comma(total));
        for (Map.Entry<String, Long> e : byStatus.entrySet()) {
            long cnt = e.getValue().longValue();
            String sk = prefix + ".status." + e.getKey().replace('-', '_');
            DocValueFormat.put(out, sk, DocValueFormat.comma(cnt));
            DocValueFormat.put(out, sk + ".pct", DocValueFormat.pct1(cnt, total));
        }
        for (Map.Entry<String, long[]> e : byKind.entrySet()) {
            long[] kv = e.getValue();
            String kk = prefix + ".kind." + e.getKey();
            DocValueFormat.put(out, kk, DocValueFormat.comma(kv[0]));
            DocValueFormat.put(out, kk + ".covered", DocValueFormat.comma(kv[1]));
            DocValueFormat.put(out, kk + ".uncovered", DocValueFormat.comma(kv[2]));
        }
        return total;
    }

    private static void emitGaps(Path file, String prefix, Map<String, String> out)
            throws IOException {
        List<String[]> rows = DocValueFormat.readTsv(file, true);
        Map<String, Long> byDomain = new TreeMap<>();
        for (String d : List.of("client-simulation", "rendering", "server-simulation",
                "unreachable-vanilla")) {
            byDomain.put(d, Long.valueOf(0L));
        }
        Map<String, Long> byStatus = new TreeMap<>();
        for (String s : List.of("uncovered-client", "uncovered-render-hook",
                "uncovered-server", "uncovered-unreachable-vanilla")) {
            byStatus.put(s, Long.valueOf(0L));
        }
        for (String[] r : rows) {
            byDomain.merge(r[0], Long.valueOf(1L), Long::sum);
            byStatus.merge(r[4], Long.valueOf(1L), Long::sum);
        }
        DocValueFormat.put(out, prefix + ".total", DocValueFormat.comma(rows.size()));
        for (Map.Entry<String, Long> e : byDomain.entrySet()) {
            DocValueFormat.put(out, prefix + ".domain." + e.getKey().replace('-', '_'),
                    DocValueFormat.comma(e.getValue().longValue()));
        }
        for (Map.Entry<String, Long> e : byStatus.entrySet()) {
            DocValueFormat.put(out, prefix + ".status." + e.getKey().replace('-', '_'),
                    DocValueFormat.comma(e.getValue().longValue()));
        }
    }

    private static void collectExecutionCensuses(Path root, Map<String, String> out)
            throws IOException {
        emitLoopTable(root.resolve("census/run-loop/run-loop-census.tsv"), "runloop.b173", out);
        emitLoopTable(root.resolve("census/run-loop/run-loop-census-1.2.5.tsv"), "runloop.125", out);
        emitLoopTable(root.resolve("census/run-loop/server-main-census.tsv"), "servermain.b173", out);
        emitLoopTable(root.resolve("census/run-loop/server-main-census-1.2.5.tsv"), "servermain.125", out);
    }

    private static void emitLoopTable(Path file, String prefix, Map<String, String> out)
            throws IOException {
        String[] header = DocValueFormat.readTsvHeader(file);
        List<String[]> rows = DocValueFormat.readTsv(file, true);
        DocValueFormat.put(out, prefix + ".rows", DocValueFormat.plain(rows.size()));
        for (int col = 3; col < header.length; col++) {
            Map<String, Long> counts = new TreeMap<>();
            for (String[] r : rows) {
                String cell = r[col];
                int paren = cell.indexOf('(');
                String tag = paren >= 0 ? cell.substring(0, paren) : cell;
                if ("-".equals(tag)) {
                    tag = "vanilla";
                }
                counts.merge(tag, Long.valueOf(1L), Long::sum);
            }
            for (Map.Entry<String, Long> e : counts.entrySet()) {
                DocValueFormat.put(out, prefix + "." + header[col] + "." + e.getKey(),
                        DocValueFormat.plain(e.getValue().longValue()));
            }
        }
    }

    private static void collectRepoMeta(Path root, Map<String, String> out) throws IOException {
        int formats = DocValueFormat.countFiles(root.resolve("contracts/formats"), ".format");
        DocValueFormat.put(out, "repo.contracts.formats", DocValueFormat.plain(formats));

        Properties ratchets = DocValueFormat.loadProps(
                root.resolve("gate/architecture/ratchets.properties"));
        DocValueFormat.put(out, "repo.ratchets.frozen_smokes",
                ratchets.getProperty("frozen.smokes").trim());
        DocValueFormat.put(out, "repo.ratchets.lint_suppressions",
                ratchets.getProperty("lint.suppressions").trim());
        DocValueFormat.put(out, "repo.ratchets.duplicate_method_bodies",
                ratchets.getProperty("duplicate.method.bodies").trim());

        Properties findings = DocValueFormat.loadProps(
                root.resolve("gate/quality/cross-oracle-findings.properties"));
        long findingCount = findings.stringPropertyNames().stream()
                .filter(k -> k.startsWith("finding.") && k.endsWith(".summary")).count();
        DocValueFormat.put(out, "repo.findings.count", DocValueFormat.plain(findingCount));

        int flakyRows = DocValueFormat.readTsv(
                root.resolve("oracles/protocol/audit/flaky-report.tsv"), true).size();
        DocValueFormat.put(out, "repo.flaky.rows", DocValueFormat.plain(flakyRows));

        Properties dup = DocValueFormat.loadProps(
                root.resolve("gate/quality/duplication-ratchet.properties"));
        for (String key : dup.stringPropertyNames()) {
            DocValueFormat.put(out, "repo.duplication." + key.replace('-', '_'),
                    dup.getProperty(key).trim());
        }
    }
}
