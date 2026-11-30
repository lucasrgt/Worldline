import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Formats canonical flaky-report.tsv output and prints per-class and top-20 risk summaries. */
final class ReportWriter {
    static final String HEADER = "scenario\twait_site\tbound\tunit\tclass\tfailure_probability\trecommended_fix";

    private ReportWriter() { }

    static List<WaitRecord> canonicalize(List<ScenarioSources.SuiteEntry> suite, List<WaitRecord> allWaits) {
        Map<String, List<WaitRecord>> byScenario = new LinkedHashMap<>();
        for (ScenarioSources.SuiteEntry entry : suite) byScenario.put(entry.id(), new ArrayList<>());
        for (WaitRecord record : allWaits) byScenario.get(record.scenario()).add(record);

        List<WaitRecord> rows = new ArrayList<>();
        for (ScenarioSources.SuiteEntry entry : suite) {
            List<WaitRecord> list = byScenario.get(entry.id());
            List<WaitRecord> nonDet = new ArrayList<>();
            int detCount = 0, apCount = 0;
            for (WaitRecord r : list) {
                if (r.waitClass() == WaitRecord.WaitClass.DETERMINISTIC) {
                    detCount++;
                } else if (r.plumbing() && r.waitSite().contains("#awaitPlayers")) {
                    apCount++;
                } else if (!r.plumbing()) {
                    nonDet.add(r);
                }
            }
            if (!nonDet.isEmpty()) {
                rows.addAll(dedupeNonDet(nonDet));
            } else if (apCount > 0) {
                rows.add(new WaitRecord(entry.id(),
                        "awaitPlayers(" + apCount + "x) + " + detCount + " deterministic waits",
                        "5000", "ms", "disconnect poll + deterministic protocol waits",
                        WaitRecord.WaitClass.TIMING, Double.NaN, "timing-dependent", 0L,
                        "replace 5000ms wall-clock awaitPlayers with explicit disconnect ack", false));
            } else {
                String site = detCount == 0
                        ? entry.runner() + "(in-process/no-wait)"
                        : "deterministic-waits(" + detCount + " sites)";
                rows.add(new WaitRecord(entry.id(), site, detCount == 0 ? "0" : "bounded",
                        detCount == 0 ? "none" : "protocol", "deterministic scenario actions",
                        WaitRecord.WaitClass.DETERMINISTIC, 0.0D, "0", 0L,
                        "none (deterministic)", false));
            }
        }
        return rows;
    }

    private static List<WaitRecord> dedupeNonDet(List<WaitRecord> list) {
        Map<String, WaitRecord> best = new LinkedHashMap<>();
        for (WaitRecord r : list) {
            String key = r.waitClass() == WaitRecord.WaitClass.RANDOM_TICK
                    || r.waitSite().contains("#killDropLoop")
                    ? r.waitSite()
                    : r.waitClass().label + "|" + r.waitSite().replaceAll(":\\d+#", "#");
            WaitRecord prev = best.get(key);
            if (prev == null || r.riskRank() > prev.riskRank()) best.put(key, r);
        }
        return new ArrayList<>(best.values());
    }

    static void writeTsv(Path target, List<WaitRecord> rows) throws IOException {
        Files.createDirectories(target.toAbsolutePath().normalize().getParent());
        StringBuilder out = new StringBuilder(HEADER).append('\n');
        for (WaitRecord row : rows) out.append(row.tsvRow()).append('\n');
        Files.writeString(target, out.toString(), StandardCharsets.UTF_8);
    }

    static void printSummary(List<ScenarioSources.SuiteEntry> suite, List<WaitRecord> allWaits,
                             List<WaitRecord> canonicalRows) {
        Map<WaitRecord.WaitClass, Integer> rawCounts = new EnumMap<>(WaitRecord.WaitClass.class);
        Map<WaitRecord.WaitClass, Integer> rowCounts = new EnumMap<>(WaitRecord.WaitClass.class);
        Map<WaitRecord.WaitClass, Integer> scenarioWorst = new EnumMap<>(WaitRecord.WaitClass.class);
        for (WaitRecord.WaitClass c : WaitRecord.WaitClass.values()) {
            rawCounts.put(c, 0); rowCounts.put(c, 0); scenarioWorst.put(c, 0);
        }
        for (WaitRecord w : allWaits) rawCounts.merge(w.waitClass(), 1, Integer::sum);
        for (WaitRecord w : canonicalRows) rowCounts.merge(w.waitClass(), 1, Integer::sum);

        Map<String, WaitRecord.WaitClass> worstByScenario = new LinkedHashMap<>();
        Map<String, WaitRecord> topByScenario = new LinkedHashMap<>();
        Map<String, Double> combinedPass = new LinkedHashMap<>();
        for (ScenarioSources.SuiteEntry e : suite) {
            worstByScenario.put(e.id(), WaitRecord.WaitClass.DETERMINISTIC);
            combinedPass.put(e.id(), 1.0D);
        }
        for (WaitRecord w : allWaits) {
            if (w.plumbing() && w.waitClass() == WaitRecord.WaitClass.TIMING) continue;
            WaitRecord.WaitClass cur = worstByScenario.get(w.scenario());
            if (w.waitClass().severity > cur.severity) worstByScenario.put(w.scenario(), w.waitClass());
            WaitRecord prev = topByScenario.get(w.scenario());
            if (prev == null || w.riskRank() > prev.riskRank()) topByScenario.put(w.scenario(), w);
            if (!Double.isNaN(w.failureProbability()) && w.failureProbability() > 0.0D
                    && !w.eventAwaited().startsWith("fallback ")) {
                combinedPass.merge(w.scenario(), 1.0D - w.failureProbability(), (a, b) -> a * b);
            }
        }
        for (WaitRecord.WaitClass c : worstByScenario.values()) scenarioWorst.merge(c, 1, Integer::sum);

        System.out.println("Protocol determinism audit summary:");
        System.out.println("  scenarios audited: " + suite.size());
        System.out.println("  total scanned wait sites: " + allWaits.size()
                + " (DETERMINISTIC=" + rawCounts.get(WaitRecord.WaitClass.DETERMINISTIC)
                + ", RANDOM-TICK=" + rawCounts.get(WaitRecord.WaitClass.RANDOM_TICK)
                + ", AI/COMBAT=" + rawCounts.get(WaitRecord.WaitClass.AI_COMBAT)
                + ", TIMING=" + rawCounts.get(WaitRecord.WaitClass.TIMING) + ")");
        System.out.println("  canonical flaky-report rows: " + canonicalRows.size()
                + " (DETERMINISTIC=" + rowCounts.get(WaitRecord.WaitClass.DETERMINISTIC)
                + ", RANDOM-TICK=" + rowCounts.get(WaitRecord.WaitClass.RANDOM_TICK)
                + ", AI/COMBAT=" + rowCounts.get(WaitRecord.WaitClass.AI_COMBAT)
                + ", TIMING=" + rowCounts.get(WaitRecord.WaitClass.TIMING) + ")");
        System.out.println("  scenarios by worst non-plumbing class:"
                + " RANDOM-TICK=" + scenarioWorst.get(WaitRecord.WaitClass.RANDOM_TICK)
                + ", AI/COMBAT=" + scenarioWorst.get(WaitRecord.WaitClass.AI_COMBAT)
                + ", TIMING=" + scenarioWorst.get(WaitRecord.WaitClass.TIMING)
                + ", DETERMINISTIC=" + scenarioWorst.get(WaitRecord.WaitClass.DETERMINISTIC));

        List<WaitRecord> ranked = new ArrayList<>(topByScenario.values());
        ranked.sort(Comparator.comparingDouble((WaitRecord r) -> {
            double comb = 1.0D - combinedPass.getOrDefault(r.scenario(), 1.0D);
            return comb > 0.0D ? 100.0D + comb : r.riskRank();
        }).reversed().thenComparing(WaitRecord::scenario));
        System.out.println("\nTop 25 riskiest scenarios (combined per-run fail prob):");
        int limit = Math.min(25, ranked.size());
        for (int i = 0; i < limit; i++) {
            WaitRecord r = ranked.get(i);
            double comb = 1.0D - combinedPass.getOrDefault(r.scenario(), 1.0D);
            String probTxt = comb > 0.0D ? WaitRecord.formatProbability(comb) : r.failureProbabilityText();
            System.out.printf("  %2d. %-46s %-11s bound=%-14s fail=%-12s <1e-9=%-7d site=%s%n",
                    i + 1, r.scenario(), r.waitClass().label, r.bound() + " " + r.unit(),
                    probTxt, r.boundFor1e9(), r.waitSite());
        }
    }
}
