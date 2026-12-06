import java.util.Locale;

/** One statically discovered wait site across a protocol scenario or its adapter/testkit helpers. */
record WaitRecord(
        String scenario,
        String waitSite,
        String bound,
        String unit,
        String eventAwaited,
        WaitClass waitClass,
        double failureProbability,
        String failureProbabilityText,
        long boundFor1e9,
        String recommendedFix,
        boolean plumbing) {

    enum WaitClass {
        DETERMINISTIC("DETERMINISTIC", 0),
        TIMING("TIMING", 1),
        AI_COMBAT("AI/COMBAT", 2),
        RANDOM_TICK("RANDOM-TICK", 3);

        final String label;
        final int severity;

        WaitClass(String label, int severity) {
            this.label = label;
            this.severity = severity;
        }
    }

    String tsvRow() {
        String siteWithEvent = eventAwaited.isEmpty()
                ? waitSite : waitSite + "[" + clean(eventAwaited) + "]";
        return String.join("\t",
                clean(scenario),
                clean(siteWithEvent),
                clean(bound),
                clean(unit),
                waitClass.label,
                clean(failureProbabilityText),
                clean(recommendedFix));
    }

    double riskRank() {
        if (eventAwaited.startsWith("fallback ")) return 85.0D;
        if (!Double.isNaN(failureProbability) && failureProbability > 0.0D) {
            return 100.0D + failureProbability;
        }
        if (waitClass == WaitClass.RANDOM_TICK) return 90.0D;
        if (waitClass == WaitClass.AI_COMBAT) return 50.0D;
        if (waitClass == WaitClass.TIMING) return 10.0D;
        return 0.0D;
    }

    static String formatProbability(double probability) {
        if (Double.isNaN(probability)) return "non-analytic";
        if (probability <= 0.0D) return "0";
        if (probability < 1.0E-15D) return "<1e-15";
        if (probability >= 0.01D) return String.format(Locale.ROOT, "%.4f", probability);
        return String.format(Locale.ROOT, "%.3e", probability);
    }

    private static String clean(String value) {
        return value == null ? "" : value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
    }
}
