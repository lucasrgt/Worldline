import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Emits tracked lighting, render, and client-simulation JaCoCo coverage keys for DocValues. */
final class DocValueExtraCoverage {
    private static final Pattern CRITERION_PAT = Pattern.compile(
            "(?:RenderFeatures\\.)?Criterion\\(\\s*\"[^\"]+\"\\s*,\\s*\"[^\"]+\"\\s*,\\s*\"([^\"]+)\"",
            Pattern.DOTALL);
    private static final Pattern DEFECT_PAT = Pattern.compile(
            "(?:RenderFeatures\\.)?Defect\\(\\s*\"([^\"]+)\"", Pattern.DOTALL);

    private DocValueExtraCoverage() { }

    static void collect(Path root, Map<String, long[]> b173RenderCat, Map<String, long[]> b173ClientCat,
            Map<String, long[]> m125ClientCat, Map<String, String> out) throws IOException {
        collectRenderCriteria(root, out);
        collectLighting(root, out);
        collectRenderCoverage(root, b173RenderCat, out);
        collectClientCoverage(root, "b1.7.3", "b173", "tools/harness/subsystems/client-coverage-b173.tsv",
                "tools/harness/subsystems/mod-surface-b1.7.3.tsv", b173ClientCat, out);
        collectClientCoverage(root, "1.2.5", "125", "tools/harness/subsystems/client-coverage-125.tsv",
                "tools/harness/subsystems/mod-surface-1.2.5.tsv", m125ClientCat, out);
    }

    private static void collectRenderCriteria(Path root, Map<String, String> out) throws IOException {
        String core = Files.readString(root.resolve("tools/harness/render/runner/RenderFeatures.java"));
        String vk = Files.readString(root.resolve("tools/harness/render/runner/RenderFeaturesVulkan.java"));
        Set<String> scenes = new TreeSet<>();
        int coreCrit = countCriteria(core, "CORE_CRITERIA = List.of(", "CORE_DEFECTS", scenes);
        int vkCrit = countCriteria(vk, "CRITERIA = List.of(", "DEFECTS", scenes);
        int coreDef = countDefects(core, "CORE_DEFECTS = List.of(", "private RenderFeatures(");
        int vkDef = countDefects(vk, "DEFECTS = List.of(", "private RenderFeaturesVulkan(");
        DocValueFormat.put(out, "render.b173.core_criteria", DocValueFormat.plain(coreCrit));
        DocValueFormat.put(out, "render.b173.vulkan_criteria", DocValueFormat.plain(vkCrit));
        DocValueFormat.put(out, "render.b173.criteria", DocValueFormat.plain(coreCrit + vkCrit));
        DocValueFormat.put(out, "render.b173.criteria_scenes", DocValueFormat.plain(scenes.size()));
        DocValueFormat.put(out, "render.b173.defects", DocValueFormat.plain(coreDef + vkDef));
    }

    private static int countCriteria(String src, String start, String end, Set<String> scenes) {
        String slice = sliceBlock(src, start, end);
        Matcher m = CRITERION_PAT.matcher(slice);
        int n = 0;
        while (m.find()) {
            n++;
            scenes.add(m.group(1));
        }
        return n;
    }

    private static int countDefects(String src, String start, String end) {
        String slice = sliceBlock(src, start, end);
        Matcher m = DEFECT_PAT.matcher(slice);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }

    private static String sliceBlock(String src, String start, String end) {
        int a = src.indexOf(start);
        int b = src.indexOf(end, Math.max(0, a));
        return (a >= 0 && b > a) ? src.substring(a, b) : "";
    }

    private static void collectLighting(Path root, Map<String, String> out) throws IOException {
        Path p = root.resolve("tools/harness/subsystems/lighting-coverage.tsv");
        if (!Files.isRegularFile(p)) {
            return;
        }
        List<String[]> rows = DocValueFormat.readTsv(p, true);
        Map<String, long[]> methodDead = loadLightingMethodDead(root);
        Set<String> classes = new HashSet<>();
        long[] sum = new long[7]; // [ic, it, bc, bt, mc, mt, deadB]
        for (String[] r : rows) {
            classes.add(r[0]);
            sum[0] += Long.parseLong(r[4]);
            sum[1] += Long.parseLong(r[5]);
            sum[2] += Long.parseLong(r[6]);
            sum[3] += Long.parseLong(r[7]);
            sum[4] += Long.parseLong(r[8]);
            sum[5] += Long.parseLong(r[9]);
            long[] md = methodDead.get(r[0] + "#" + r[1]);
            if (md != null) {
                sum[6] += md[1];
            }
        }
        DocValueFormat.put(out, "cov.b173.lighting.classes", DocValueFormat.plain(classes.size()));
        DocValueFormat.put(out, "cov.b173.lighting.methods", DocValueFormat.plain(rows.size()));
        emitSummary("cov.b173.lighting", sum[0], sum[1], sum[2], sum[3], sum[4], sum[5], 0L, sum[6], true, out);
    }

    private static Map<String, long[]> loadLightingMethodDead(Path root) throws IOException {
        Map<String, long[]> dead = new HashMap<>();
        for (String[] r : DocValueFormat.readTsv(root.resolve("tools/harness/subsystems/unreachable.tsv"), true)) {
            if ("b1.7.3".equals(r[0]) && "server".equals(r[1]) && !"nonterm-branch".equals(r[2])) {
                int at = r[3].indexOf('@');
                String key = at > 0 ? r[3].substring(0, at) : r[3];
                long[] cur = dead.computeIfAbsent(key, k -> new long[2]);
                cur[0] += Long.parseLong(r[5]);
                cur[1] += Long.parseLong(r[6]);
            }
        }
        return dead;
    }

    private static void collectRenderCoverage(Path root, Map<String, long[]> b173RenderCat,
            Map<String, String> out) throws IOException {
        Path p = root.resolve("tools/harness/subsystems/render-coverage.tsv");
        if (!Files.isRegularFile(p)) {
            return;
        }
        Map<String, long[]> byCat = new LinkedHashMap<>();
        long[] all = new long[7]; // [ic, it, bc, bt, mc, mt, execClasses]
        long allClasses = 0L;
        long[] targetTot = new long[7];
        for (String[] r : DocValueFormat.readTsv(p, true)) {
            String cat = r[0];
            long ic = Long.parseLong(r[3]), it = Long.parseLong(r[4]);
            long bc = Long.parseLong(r[5]), bt = Long.parseLong(r[6]);
            long mc = Long.parseLong(r[9]), mt = Long.parseLong(r[10]);
            allClasses++;
            addRow(all, ic, it, bc, bt, mc, mt);
            if (!"other".equals(cat)) {
                addRow(targetTot, ic, it, bc, bt, mc, mt);
                addRow(byCat.computeIfAbsent(cat, k -> new long[7]), ic, it, bc, bt, mc, mt);
            }
        }
        long totDeadM = 0L, totDeadB = 0L;
        for (Map.Entry<String, long[]> e : byCat.entrySet()) {
            long[] v = e.getValue();
            long[] d = b173RenderCat.getOrDefault(e.getKey(), new long[2]);
            totDeadM += d[0];
            totDeadB += d[1];
            emitSummary("cov.b173.render.cat." + e.getKey(), v[0], v[1], v[2], v[3], v[4], v[5],
                    d[0], d[1], false, out);
        }
        emitSummary("cov.b173.render", targetTot[0], targetTot[1], targetTot[2], targetTot[3],
                targetTot[4], targetTot[5], totDeadM, totDeadB, false, out);
        DocValueFormat.put(out, "cov.b173.render.all.classes", DocValueFormat.plain(allClasses));
        DocValueFormat.put(out, "cov.b173.render.all.exec_classes", DocValueFormat.plain(all[6]));
        emitSummary("cov.b173.render.all", all[0], all[1], all[2], all[3], all[4], all[5], 0L, 0L, false, out);
    }

    private static void collectClientCoverage(Path root, String game, String gk, String tsvRel,
            String modRel, Map<String, long[]> clientCatDead, Map<String, String> out) throws IOException {
        Path p = root.resolve(tsvRel);
        if (!Files.isRegularFile(p)) {
            return;
        }
        Set<String> modFull = loadModClasses(root.resolve(modRel));
        Set<String> modSimple = new HashSet<>();
        for (String s : modFull) {
            int slash = s.lastIndexOf('/');
            modSimple.add(slash >= 0 ? s.substring(slash + 1) : s);
        }
        Map<String, long[]> byCat = new LinkedHashMap<>();
        Map<String, Long> clsCnt = new LinkedHashMap<>();
        long[] all = new long[7], mod = new long[7];
        long allClasses = 0L, modClasses = 0L;
        for (String[] r : DocValueFormat.readTsv(p, true)) {
            String cat = r[0], named = r[1], off = r[2];
            long ic = Long.parseLong(r[3]), it = Long.parseLong(r[4]);
            long bc = Long.parseLong(r[5]), bt = Long.parseLong(r[6]);
            long mc = Long.parseLong(r[7]), mt = Long.parseLong(r[8]);
            allClasses++;
            addRow(all, ic, it, bc, bt, mc, mt);
            clsCnt.merge(cat, 1L, Long::sum);
            addRow(byCat.computeIfAbsent(cat, k -> new long[7]), ic, it, bc, bt, mc, mt);
            if ((off.indexOf('/') < 0 || off.startsWith("net/minecraft/")) && modSimple.contains(named)) {
                modClasses++;
                addRow(mod, ic, it, bc, bt, mc, mt);
            }
        }
        long allDeadM = 0L, allDeadB = 0L;
        for (Map.Entry<String, long[]> e : byCat.entrySet()) {
            String cat = e.getKey();
            long[] v = e.getValue(), d = clientCatDead.getOrDefault(cat, new long[2]);
            allDeadM += d[0];
            allDeadB += d[1];
            String cp = "cov." + gk + ".client.cat." + cat;
            DocValueFormat.put(out, cp + ".classes", DocValueFormat.plain(clsCnt.getOrDefault(cat, 0L)));
            DocValueFormat.put(out, cp + ".exec_classes", DocValueFormat.plain(v[6]));
            emitSummary(cp, v[0], v[1], v[2], v[3], v[4], v[5], d[0], d[1], false, out);
        }
        long[] modDead = loadModUsedClientDead(root, game, modFull);
        long[] l = byCat.getOrDefault("logic", new long[7]), n = byCat.getOrDefault("network", new long[7]);
        long[] ld = clientCatDead.getOrDefault("logic", new long[2]);
        long[] nd = clientCatDead.getOrDefault("network", new long[2]);
        long lnCls = clsCnt.getOrDefault("logic", 0L) + clsCnt.getOrDefault("network", 0L);
        DocValueFormat.put(out, "cov." + gk + ".client.logic_network.classes", DocValueFormat.plain(lnCls));
        emitSummary("cov." + gk + ".client.logic_network", l[0] + n[0], l[1] + n[1], l[2] + n[2],
                l[3] + n[3], l[4] + n[4], l[5] + n[5], ld[0] + nd[0], ld[1] + nd[1], true, out);
        DocValueFormat.put(out, "cov." + gk + ".client.all.classes", DocValueFormat.comma(allClasses));
        DocValueFormat.put(out, "cov." + gk + ".client.all.classes.plain", DocValueFormat.plain(allClasses));
        DocValueFormat.put(out, "cov." + gk + ".client.all.exec_classes", DocValueFormat.plain(all[6]));
        emitSummary("cov." + gk + ".client.all", all[0], all[1], all[2], all[3], all[4], all[5],
                allDeadM, allDeadB, true, out);
        DocValueFormat.put(out, "cov." + gk + ".client.mod_used.classes", DocValueFormat.plain(modClasses));
        DocValueFormat.put(out, "cov." + gk + ".client.mod_used.exec_classes", DocValueFormat.plain(mod[6]));
        emitSummary("cov." + gk + ".client.mod_used", mod[0], mod[1], mod[2], mod[3], mod[4], mod[5],
                modDead[0], modDead[1], true, out);
    }

    private static Set<String> loadModClasses(Path p) throws IOException {
        Set<String> set = new HashSet<>();
        for (String[] r : DocValueFormat.readTsv(p, true)) {
            if ("class".equals(r[1])) {
                set.add(r[0]);
            }
        }
        return set;
    }

    private static long[] loadModUsedClientDead(Path root, String game, Set<String> modFull) throws IOException {
        long[] dead = new long[2];
        for (String[] r : DocValueFormat.readTsv(root.resolve("tools/harness/subsystems/unreachable.tsv"), true)) {
            if (game.equals(r[0]) && "client".equals(r[1]) && !"nonterm-branch".equals(r[2])) {
                String mappedCls = r[4].split("[#@]", 2)[0];
                if (modFull.contains(mappedCls)) {
                    dead[0] += Long.parseLong(r[5]);
                    dead[1] += Long.parseLong(r[6]);
                }
            }
        }
        return dead;
    }

    private static void addRow(long[] acc, long ic, long it, long bc, long bt, long mc, long mt) {
        acc[0] += ic;
        acc[1] += it;
        acc[2] += bc;
        acc[3] += bt;
        acc[4] += mc;
        acc[5] += mt;
        if (mc > 0L) {
            acc[6]++;
        }
    }

    private static void emitSummary(String prefix, long ic, long it, long bc, long bt, long mc, long mt,
            long deadM, long deadB, boolean emitDead, Map<String, String> out) {
        if (emitDead) {
            putChecked(out, prefix + ".dead_m", DocValueFormat.comma(deadM));
            putChecked(out, prefix + ".dead_b", DocValueFormat.comma(deadB));
        }
        putChecked(out, prefix + ".raw_instr", DocValueFormat.ratio(ic, it));
        putChecked(out, prefix + ".raw_instr.compact", ic + "/" + it);
        putChecked(out, prefix + ".raw_instr.pct", DocValueFormat.pct1(ic, it));
        putChecked(out, prefix + ".raw_instr_pct", DocValueFormat.ratioPct1(ic, it));
        putChecked(out, prefix + ".raw_methods", DocValueFormat.ratio(mc, mt));
        putChecked(out, prefix + ".raw_methods.compact", mc + "/" + mt);
        putChecked(out, prefix + ".raw_methods.pct", DocValueFormat.pct1(mc, mt));
        putChecked(out, prefix + ".raw_methods_pct", DocValueFormat.ratioPct1(mc, mt));
        putChecked(out, prefix + ".raw_branches", DocValueFormat.ratio(bc, bt));
        putChecked(out, prefix + ".raw_branches.compact", bc + "/" + bt);
        putChecked(out, prefix + ".raw_branches.pct", DocValueFormat.pct1(bc, bt));
        putChecked(out, prefix + ".raw_branches_pct", DocValueFormat.ratioPct1(bc, bt));
        long reachM = Math.max(mc, mt - deadM), reachB = Math.max(bc, bt - deadB);
        putChecked(out, prefix + ".reach_methods", DocValueFormat.ratio(mc, reachM));
        putChecked(out, prefix + ".reach_methods.pct", DocValueFormat.pct1(mc, reachM));
        putChecked(out, prefix + ".reach_methods_pct", DocValueFormat.ratioPct1(mc, reachM));
        putChecked(out, prefix + ".reach_branches", DocValueFormat.ratio(bc, reachB));
        putChecked(out, prefix + ".reach_branches.compact", bc + "/" + reachB);
        putChecked(out, prefix + ".reach_branches.pct", DocValueFormat.pct1(bc, reachB));
        putChecked(out, prefix + ".reach_branches.pct2", DocValueFormat.pct2(bc, reachB));
        putChecked(out, prefix + ".reach_branches_pct", DocValueFormat.ratioPct1(bc, reachB));
        putChecked(out, prefix + ".reach_branches_pp", DocValueFormat.ppDiff1(bc, reachB, bt));
    }

    private static void putChecked(Map<String, String> out, String key, String value) {
        String existing = out.get(key);
        if (existing != null) {
            if (!existing.equals(value)) {
                throw new IllegalStateException("Doc-value mismatch on " + key + ": "
                        + existing + " vs " + value);
            }
            return;
        }
        DocValueFormat.put(out, key, value);
    }
}
