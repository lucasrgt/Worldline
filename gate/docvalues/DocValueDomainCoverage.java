import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Computes raw-versus-reachable domain and bucket coverage metrics from TSVs and PINs. */
final class DocValueDomainCoverage {
    private static final List<String> BUCKET_ORDER = List.of(
            "block", "chunk", "entity", "spawner", "world", "items", "other", "server", "excluded");

    private DocValueDomainCoverage() { }

    static void collect(Path root, Map<String, long[]> b173Dead, Map<String, long[]> m125Dead,
            Map<String, long[]> b173RenderCat, Map<String, long[]> b173ClientCat,
            Map<String, long[]> m125ClientCat, Map<String, String> out) throws IOException {
        collectServerCoverage(root, "b173", "evidence/b1.7.3/vanilla/server-simulation/coverage.tsv",
                b173Dead, out);
        collectServerCoverage(root, "125", "evidence/1.2.5/vanilla/server-simulation/coverage.tsv",
                m125Dead, out);
        emitSetDead(b173Dead, DocValueClassSets.B173_SAVES, "cov.b173.saves",
                DocValueFormat.parseRatio(DocValueFormat.loadProps(
                        root.resolve("evidence/b1.7.3/vanilla/saves/PIN"))
                        .getProperty("coverage.mapped.branches")), out);
        emitSetDead(m125Dead, DocValueClassSets.MC125_SAVES, "cov.125.saves",
                DocValueFormat.parseRatio(DocValueFormat.loadProps(
                        root.resolve("evidence/1.2.5/vanilla/saves/PIN"))
                        .getProperty("coverage.mapped.branches")), out);
        emitWorldgen173(root, b173Dead, out);
        emitSetDead(m125Dead, DocValueClassSets.MC125_WORLDGEN, "cov.125.worldgen",
                DocValueFormat.parseRatio(DocValueFormat.loadProps(
                        root.resolve("evidence/1.2.5/vanilla/worldgen/PIN"))
                        .getProperty("coverage.mapped.branches")), out);
        emitRenderAndClient(root, b173RenderCat, b173ClientCat, m125ClientCat, out);
    }

    private static void emitRenderAndClient(Path root, Map<String, long[]> b173RenderCat,
            Map<String, long[]> b173ClientCat, Map<String, long[]> m125ClientCat,
            Map<String, String> out) throws IOException {
        long rDeadM = 0, rDeadB = 0;
        for (Map.Entry<String, Integer> e : DocValueClassSets.renderCategoryCounts().entrySet()) {
            long[] d = b173RenderCat.getOrDefault(e.getKey(), new long[2]);
            rDeadM += d[0];
            rDeadB += d[1];
            DocValueFormat.put(out, "cov.b173.render.cat." + e.getKey() + ".classes",
                    DocValueFormat.plain(e.getValue().longValue()));
            DocValueFormat.put(out, "cov.b173.render.cat." + e.getKey() + ".dead_m",
                    DocValueFormat.plain(d[0]));
            DocValueFormat.put(out, "cov.b173.render.cat." + e.getKey() + ".dead_b",
                    DocValueFormat.plain(d[1]));
        }
        DocValueFormat.put(out, "cov.b173.render.dead_m", DocValueFormat.plain(rDeadM));
        DocValueFormat.put(out, "cov.b173.render.dead_b", DocValueFormat.plain(rDeadB));
        for (String cat : List.of("logic", "render", "gl", "sound", "network", "library")) {
            long[] bd = b173ClientCat.getOrDefault(cat, new long[2]);
            DocValueFormat.put(out, "cov.b173.client.cat." + cat + ".dead_m", DocValueFormat.plain(bd[0]));
            DocValueFormat.put(out, "cov.b173.client.cat." + cat + ".dead_b", DocValueFormat.plain(bd[1]));
        }
        Properties cp125 = DocValueFormat.loadProps(
                root.resolve("evidence/1.2.5/vanilla/client-simulation/PIN"));
        for (String cat : List.of("logic", "network", "render", "gl", "sound", "library")) {
            long[] md = m125ClientCat.getOrDefault(cat, new long[2]);
            String pk = "cov.125.client.cat." + cat;
            DocValueFormat.put(out, pk + ".dead_m", DocValueFormat.plain(md[0]));
            DocValueFormat.put(out, pk + ".dead_b", DocValueFormat.plain(md[1]));
            String brStr = cp125.getProperty("coverage.official." + cat + ".branches");
            String mStr = cp125.getProperty("coverage.official." + cat + ".methods");
            if (brStr != null) {
                long[] br = DocValueFormat.parseRatio(brStr);
                long reachB = br[1] - md[1];
                DocValueFormat.put(out, pk + ".reach_branches", DocValueFormat.ratio(br[0], reachB));
                DocValueFormat.put(out, pk + ".reach_branches.compact", br[0] + "/" + reachB);
                DocValueFormat.put(out, pk + ".reach_branches.pct", DocValueFormat.pct1(br[0], reachB));
                DocValueFormat.put(out, pk + ".reach_branches_pct",
                        DocValueFormat.ratioPct1(br[0], reachB));
                DocValueFormat.put(out, pk + ".reach_branches_pp",
                        DocValueFormat.ppDiff1(br[0], reachB, br[1]));
            }
            if (mStr != null) {
                long[] m = DocValueFormat.parseRatio(mStr);
                DocValueFormat.put(out, pk + ".reach_methods_pct",
                        DocValueFormat.ratioPct1(m[0], m[1] - md[0]));
            }
        }
    }

    private static void collectServerCoverage(Path root, String gk, String relPath,
            Map<String, long[]> deadByCls, Map<String, String> out) throws IOException {
        List<String[]> rows = DocValueFormat.readTsv(root.resolve(relPath), true);
        Map<String, long[]> buckets = new LinkedHashMap<>();
        for (String b : BUCKET_ORDER) {
            buckets.put(b, new long[11]);
        }
        long[] sim = new long[11], all = new long[11], wgLock = new long[2];
        Map<String, long[]> forced = DocValueForced.byClass(root, "b173".equals(gk) ? "b1.7.3" : "1.2.5", "server");
        List<String> simMissed = new ArrayList<>();
        List<long[]> simMissedNums = new ArrayList<>();
        for (String[] r : rows) {
            String cls = r[0], sub = r[2];
            long[] m = DocValueFormat.parseRatio(r[3]);
            long[] b = DocValueFormat.parseRatio(r[4]);
            long[] ins = DocValueFormat.parseRatio(r[5]);
            long[] dead = deadByCls.getOrDefault(cls, new long[3]);
            long[] f = DocValueForced.of(forced, cls);
            addBucket(buckets.computeIfAbsent(sub, k -> new long[11]), m, b, ins, dead, f);
            addBucket(all, m, b, ins, dead, f);
            if ("b1.7.3".equals(gk) || "b173".equals(gk)) {
                if (DocValueClassSets.B173_WORLDGEN.contains(cls)) {
                    wgLock[0] += b[0];
                    wgLock[1] += b[1];
                }
            }
            if (ServerLockstepSubsystems.SIMULATION.contains(sub)) {
                addBucket(sim, m, b, ins, dead, f);
                simMissed.add(cls);
                simMissedNums.add(new long[] {b[1] - b[0]});
            }
        }
        DocValueFormat.put(out, "cov." + gk + ".server.classes", DocValueFormat.plain(rows.size()));
        for (Map.Entry<String, long[]> e : buckets.entrySet()) {
            emitBucket("cov." + gk + ".server.bucket." + e.getKey(), e.getValue(), out);
        }
        emitBucket("cov." + gk + ".server.sim", sim, out);
        emitBucket("cov." + gk + ".server.all", all, out);
        if ("b173".equals(gk)) {
            DocValueFormat.put(out, "cov.b173.worldgen.lockstep_branches",
                    DocValueFormat.ratio(wgLock[0], wgLock[1]));
            DocValueFormat.put(out, "cov.b173.worldgen.lockstep_branches.pct",
                    DocValueFormat.pct1(wgLock[0], wgLock[1]));
            DocValueFormat.put(out, "cov.b173.worldgen.lockstep_branches_pct",
                    DocValueFormat.ratioPct1(wgLock[0], wgLock[1]));
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < simMissed.size(); i++) {
                order.add(Integer.valueOf(i));
            }
            order.sort(Comparator.comparingLong((Integer i) -> -simMissedNums.get(i)[0])
                    .thenComparing(simMissed::get));
            List<String> top = new ArrayList<>();
            for (int i = 0; i < Math.min(4, order.size()); i++) {
                int idx = order.get(i).intValue();
                top.add(simMissed.get(idx) + " " + simMissedNums.get(idx)[0]);
            }
            DocValueFormat.put(out, "cov.b173.server.top_missed_raw", String.join(", ", top));
        }
    }

    private static void addBucket(long[] a, long[] m, long[] b, long[] ins, long[] d, long[] f) {
        a[0] += m[0]; a[1] += m[1]; a[2] += b[0]; a[3] += b[1];
        a[4] += ins[0]; a[5] += ins[1]; a[6] += d[0]; a[7] += d[1]; a[8] += d[2];
        a[9] += f[0]; a[10] += f[1];
    }

    private static void emitBucket(String prefix, long[] a, Map<String, String> out) {
        long mCov = a[0], mTot = a[1], bCov = a[2], bTot = a[3], iCov = a[4], iTot = a[5];
        long dm = a[6], db = a[7], nt = a[8];
        long mReach = mTot - dm, bReach = bTot - db, mLive = mCov - a[9], bLive = bCov - a[10];
        DocValueFormat.put(out, prefix + ".raw_methods", DocValueFormat.ratio(mCov, mTot));
        DocValueFormat.put(out, prefix + ".raw_methods.compact", mCov + "/" + mTot);
        DocValueFormat.put(out, prefix + ".raw_methods_pct", DocValueFormat.ratioPct1(mCov, mTot));
        DocValueFormat.put(out, prefix + ".dead_m", DocValueFormat.comma(dm));
        DocValueFormat.put(out, prefix + ".reach_methods_pct", DocValueFormat.ratioPct1(mLive, mReach));
        DocValueFormat.put(out, prefix + ".reach_methods_pp", DocValueFormat.ppDiff1(mLive, mReach, mTot));
        DocValueFormat.put(out, prefix + ".raw_branches", DocValueFormat.ratio(bCov, bTot));
        DocValueFormat.put(out, prefix + ".raw_branches.compact", bCov + "/" + bTot);
        DocValueFormat.put(out, prefix + ".raw_branches_pct", DocValueFormat.ratioPct1(bCov, bTot));
        DocValueFormat.put(out, prefix + ".dead_b", DocValueFormat.comma(db));
        DocValueFormat.put(out, prefix + ".nonterm_b", DocValueFormat.comma(nt));
        DocValueFormat.put(out, prefix + ".reach_branches", DocValueFormat.ratio(bLive, bReach));
        DocValueFormat.put(out, prefix + ".reach_branches.compact", bLive + "/" + bReach);
        DocValueFormat.put(out, prefix + ".reach_branches.pct", DocValueFormat.pct1(bLive, bReach));
        DocValueFormat.put(out, prefix + ".reach_branches.pct2", DocValueFormat.pct2(bLive, bReach));
        DocValueFormat.put(out, prefix + ".reach_branches_pct", DocValueFormat.ratioPct1(bLive, bReach));
        DocValueFormat.put(out, prefix + ".reach_branches_pp", DocValueFormat.ppDiff1(bLive, bReach, bTot));
        DocValueFormat.put(out, prefix + ".rem_reach_branches", DocValueFormat.comma(bReach - bLive));
        DocValueFormat.put(out, prefix + ".term_reach_branches",
                DocValueFormat.ratio(bLive, bReach - nt));
        DocValueFormat.put(out, prefix + ".term_reach_branches_pct",
                DocValueFormat.ratioPct1(bLive, bReach - nt));
        DocValueFormat.put(out, prefix + ".raw_instr", iCov + "/" + iTot);
        DocValueFormat.put(out, prefix + ".raw_instr.comma", DocValueFormat.ratio(iCov, iTot));
        DocValueFormat.put(out, prefix + ".raw_instr_pct", DocValueFormat.ratioPct1(iCov, iTot));
    }

    private static void emitSetDead(Map<String, long[]> deadByCls, Set<String> clsSet,
            String prefix, long[] rawB, Map<String, String> out) {
        long dm = 0, db = 0;
        for (String cls : clsSet) {
            long[] d = deadByCls.getOrDefault(cls, new long[3]);
            dm += d[0];
            db += d[1];
        }
        long reach = rawB[1] - db;
        DocValueFormat.put(out, prefix + ".dead_m", DocValueFormat.plain(dm));
        DocValueFormat.put(out, prefix + ".dead_b", DocValueFormat.plain(db));
        DocValueFormat.put(out, prefix + ".reach_branches", DocValueFormat.ratio(rawB[0], reach));
        DocValueFormat.put(out, prefix + ".reach_branches.compact", rawB[0] + "/" + reach);
        DocValueFormat.put(out, prefix + ".reach_branches.pct", DocValueFormat.pct1(rawB[0], reach));
        DocValueFormat.put(out, prefix + ".reach_branches_pct",
                DocValueFormat.ratioPct1(rawB[0], reach));
        DocValueFormat.put(out, prefix + ".reach_branches_pp",
                DocValueFormat.ppDiff1(rawB[0], reach, rawB[1]));
        DocValueFormat.put(out, prefix + ".rem_reach_branches", DocValueFormat.plain(reach - rawB[0]));
    }

    private static void emitWorldgen173(Path root, Map<String, long[]> deadByCls,
            Map<String, String> out) throws IOException {
        Properties pin = DocValueFormat.loadProps(root.resolve("evidence/b1.7.3/vanilla/worldgen/PIN"));
        long[] v41 = DocValueFormat.parseRatio(pin.getProperty("coverage.mapped.vanilla41.branches"));
        long dm = 0, db = 0, skyB = 0;
        for (String cls : DocValueClassSets.B173_WORLDGEN) {
            long[] d = deadByCls.getOrDefault(cls, new long[3]);
            dm += d[0];
            db += d[1];
            if ("ChunkProviderSky".equals(cls)) {
                skyB = d[1];
            }
        }
        long allRawTot = v41[1] + skyB;
        long reachTot = allRawTot - db;
        DocValueFormat.put(out, "cov.b173.worldgen.dead_m", DocValueFormat.plain(dm));
        DocValueFormat.put(out, "cov.b173.worldgen.dead_b", DocValueFormat.plain(db));
        DocValueFormat.put(out, "cov.b173.worldgen.dead_b_vanilla41", DocValueFormat.plain(db - skyB));
        DocValueFormat.put(out, "cov.b173.worldgen.all42_raw_branches",
                DocValueFormat.ratio(v41[0], allRawTot));
        DocValueFormat.put(out, "cov.b173.worldgen.all42_raw_branches.pct",
                DocValueFormat.pct1(v41[0], allRawTot));
        DocValueFormat.put(out, "cov.b173.worldgen.all42_raw_branches_pct",
                DocValueFormat.ratioPct1(v41[0], allRawTot));
        DocValueFormat.put(out, "cov.b173.worldgen.reach_branches",
                DocValueFormat.ratio(v41[0], reachTot));
        DocValueFormat.put(out, "cov.b173.worldgen.reach_branches.compact", v41[0] + "/" + reachTot);
        DocValueFormat.put(out, "cov.b173.worldgen.reach_branches.pct",
                DocValueFormat.pct1(v41[0], reachTot));
        DocValueFormat.put(out, "cov.b173.worldgen.reach_branches_pct",
                DocValueFormat.ratioPct1(v41[0], reachTot));
        DocValueFormat.put(out, "cov.b173.worldgen.reach_pp_all42",
                DocValueFormat.ppDiff1(v41[0], reachTot, allRawTot));
        Path unionTsv = root.resolve("census/subsystems/worldgen-union-b173.tsv");
        if (Files.isRegularFile(unionTsv)) {
            long ulc = 0, ult = 0, ubc = 0, ubt = 0;
            for (String[] r : DocValueFormat.readTsv(unionTsv, true)) {
                if (!"ChunkProviderSky".equals(r[0])) {
                    ulc += Long.parseLong(r[1]);
                    ult += Long.parseLong(r[2]);
                    ubc += Long.parseLong(r[3]);
                    ubt += Long.parseLong(r[4]);
                }
            }
            long uAllBt = ubt + skyB;
            long uReachBt = uAllBt - db;
            DocValueFormat.put(out, "cov.b173.worldgen.union_vanilla41_lines",
                    DocValueFormat.ratio(ulc, ult));
            DocValueFormat.put(out, "cov.b173.worldgen.union_vanilla41_lines.pct",
                    DocValueFormat.pct1(ulc, ult));
            DocValueFormat.put(out, "cov.b173.worldgen.union_vanilla41_lines_pct",
                    DocValueFormat.ratioPct1(ulc, ult));
            DocValueFormat.put(out, "cov.b173.worldgen.union_vanilla41_branches",
                    DocValueFormat.ratio(ubc, ubt));
            DocValueFormat.put(out, "cov.b173.worldgen.union_vanilla41_branches.pct",
                    DocValueFormat.pct1(ubc, ubt));
            DocValueFormat.put(out, "cov.b173.worldgen.union_vanilla41_branches_pct",
                    DocValueFormat.ratioPct1(ubc, ubt));
            DocValueFormat.put(out, "cov.b173.worldgen.union_all42_branches",
                    DocValueFormat.ratio(ubc, uAllBt));
            DocValueFormat.put(out, "cov.b173.worldgen.union_all42_branches.pct",
                    DocValueFormat.pct1(ubc, uAllBt));
            DocValueFormat.put(out, "cov.b173.worldgen.union_all42_branches_pct",
                    DocValueFormat.ratioPct1(ubc, uAllBt));
            DocValueFormat.put(out, "cov.b173.worldgen.union_reach_branches",
                    DocValueFormat.ratio(ubc, uReachBt));
            DocValueFormat.put(out, "cov.b173.worldgen.union_reach_branches.compact",
                    ubc + "/" + uReachBt);
            DocValueFormat.put(out, "cov.b173.worldgen.union_reach_branches.pct",
                    DocValueFormat.pct1(ubc, uReachBt));
            DocValueFormat.put(out, "cov.b173.worldgen.union_reach_branches_pct",
                    DocValueFormat.ratioPct1(ubc, uReachBt));
            DocValueFormat.put(out, "cov.b173.worldgen.union_rem_reach_branches",
                    DocValueFormat.plain(uReachBt - ubc));
        }
    }
}
