import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** CLI entry point for static nondeterminism auditing of Worldline's protocol suite. */
public final class ProtocolAuditMain {
    private ProtocolAuditMain() { }

    public static void main(String[] arguments) throws Exception {
        Path root = Path.of("").toAbsolutePath().normalize();
        Path out = root.resolve("tools/harness/protocol-audit/flaky-report.tsv");
        boolean allSites = false;
        boolean selfTest = false;
        for (int i = 0; i < arguments.length; i++) {
            switch (arguments[i]) {
                case "--out" -> out = root.resolve(arguments[++i]).normalize();
                case "--all-sites" -> allSites = true;
                case "--self-test" -> selfTest = true;
                default -> throw new IllegalArgumentException("unknown argument: " + arguments[i]);
            }
        }
        if (selfTest) {
            runSelfTest();
            return;
        }
        ScenarioSources sources = new ScenarioSources(root);
        List<ScenarioSources.SuiteEntry> suite = sources.loadSuite();
        WaitScanner scanner = new WaitScanner(root);
        List<WaitRecord> allWaits = new ArrayList<>();
        for (ScenarioSources.SuiteEntry entry : suite) {
            for (WaitScanner.RawWait raw : scanner.scan(entry)) {
                allWaits.add(WaitClassifier.classify(raw));
            }
        }
        List<WaitRecord> canonical = ReportWriter.canonicalize(suite, allWaits);
        List<WaitRecord> targetRows = allSites ? allWaits : canonical;
        ReportWriter.writeTsv(out, targetRows);
        ReportWriter.printSummary(suite, allWaits, canonical);
        System.out.println("\nWrote " + targetRows.size() + " rows to " + root.relativize(out));
    }

    private static void runSelfTest() {
        require(Math.abs(RandomTickMath.P_RT - 0.0024384656D) < 1.0E-8D, "P_RT drift");
        double pFarmland = RandomTickMath.anyHitFail(3200, 4.0D * RandomTickMath.DRAW_PROB / 5.0D);
        require(Math.abs(pFarmland - 0.0019303D) < 1.0E-5D, "farmland prob drift: " + pFarmland);
        long nFarmland = RandomTickMath.anyHitBound(4.0D * RandomTickMath.DRAW_PROB / 5.0D);
        require(nFarmland == 10611L, "farmland 1e-9 bound drift: " + nFarmland);
        double pOre = RandomTickMath.singleStageAllFail(1200, 1, RandomTickMath.DRAW_PROB);
        require(Math.abs(pOre - 0.053411D) < 1.0E-5D, "redstone ore prob drift: " + pOre);
        double pWheat = RandomTickMath.wheatDryToWetFail(8000, 3);
        require(Math.abs(pWheat - 0.130481D) < 1.0E-4D, "wheat prob drift: " + pWheat);
        double pCane = RandomTickMath.multiStagePlantFail(14400, 16);
        require(Math.abs(pCane - 1.079456E-4D) < 1.0E-6D, "sugar cane prob drift: " + pCane);
        double pFish = RandomTickMath.fishingCatchFail(35, 120);
        require(Math.abs(pFish - 0.003227D) < 1.0E-4D, "fishing prob drift: " + pFish);
        System.out.println("protocol-audit self-test passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
