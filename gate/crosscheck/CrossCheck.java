import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Cross-domain consistency checker for the Worldline gate. Runs strictly over committed frozen
 * evidence (zero game processes) across all six consistency axes, failing closed on any new
 * cross-oracle disagreement or any stale entry in {@code gate/quality/cross-oracle-findings.properties}.
 */
public final class CrossCheck {
    private CrossCheck() {
    }

    public static void main(String[] arguments) {
        boolean strict = false;
        boolean verbose = false;
        Path tracesDir = null;
        for (int i = 0; i < arguments.length; i++) {
            String arg = arguments[i];
            if ("--strict".equals(arg)) {
                strict = true;
            } else if ("--verbose".equals(arg)) {
                verbose = true;
            } else if ("--traces-dir".equals(arg) && i + 1 < arguments.length) {
                tracesDir = Path.of(arguments[++i]).toAbsolutePath().normalize();
            } else {
                System.err.println("usage: CrossCheck [--strict] [--verbose] [--traces-dir DIR]");
                System.exit(2);
            }
        }
        try {
            execute(Path.of("").toAbsolutePath().normalize(), strict, verbose, tracesDir);
        } catch (Exception error) {
            System.err.println("cross-oracle check failed: " + error.getMessage());
            System.exit(1);
        }
    }

    static List<CrossCheckModel.CheckResult> runAll(Path root, Path tracesDir) throws IOException {
        List<CrossCheckModel.CheckResult> results = new ArrayList<>();
        results.addAll(CrossCheckSpawn.run(root));
        results.addAll(CrossCheckVariants.run(root));
        results.addAll(CrossCheckBlocks.run(root));
        results.addAll(CrossCheckPackets.run(root));
        results.add(CrossCheckClientWire.run(root));
        results.add(CrossCheckWireReplay.run(root));
        results.addAll(CrossCheckNbt.run(root));
        results.addAll(CrossCheckLight.run(root));
        results.addAll(CrossCheckTileTicks.run(root));
        if (tracesDir != null) {
            results.addAll(CrossCheckTraceOverlay.run(root, tracesDir));
        }
        return results;
    }

    static void execute(Path root, boolean strict, boolean verbose, Path tracesDir) throws IOException {
        long started = System.nanoTime();
        List<CrossCheckModel.CheckResult> results = runAll(root, tracesDir);
        List<CrossCheckModel.FindingSpec> known = CrossCheckModel.loadKnownFindings(
                root.resolve(CrossCheckModel.FINDINGS_FILE));
        List<String> problems = CrossCheckModel.evaluate(results, known, strict);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        if (verbose) {
            for (CrossCheckModel.CheckResult r : results) {
                System.out.println("  [" + r.status() + "] " + r.axis() + " :: " + r.id()
                        + " (" + r.oracles() + ") -> " + r.detail());
            }
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException(String.join("; ", problems));
        }
        long agree = results.stream().filter(r -> r.status() == CrossCheckModel.Status.AGREE).count();
        long findings = results.stream().filter(r -> r.status() == CrossCheckModel.Status.FINDING).count();
        long gaps = results.stream().filter(r -> r.status() == CrossCheckModel.Status.HASH_ONLY_GAP).count();
        System.out.println("  cross-oracle checks: " + results.size() + " checks (" + agree + " agree, "
                + findings + " audited findings, " + gaps + " hash-only gaps) in " + elapsedMs + "ms");
    }
}
