package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import worldline.testkit.FrozenCaseCheck.Result;
import worldline.testkit.FrozenCaseCheck.Status;
import worldline.testmodel.ScenarioHexDigest;
import worldline.testmodel.TraceDiffReport;

/**
 * Runs the script of a frozen case on the official game with mods installed, and compares it with the same
 * loader and no mod, so each difference comes from a mod. The loader alone must repeat its own frozen hash when
 * it has one for the case. {@link ModTrial} starts the game.
 */
final class FrozenModCheck {
    private final Path root;
    private final InstalledMods mods;
    private final ModTrialSide side;
    private final ModTrial trial;
    private final Path pin;

    FrozenModCheck(ScenarioRunnerOptions options, ModTrialSide side) throws IOException {
        this.root = options.repositoryRoot();
        this.mods = options.mods();
        this.side = side;
        this.pin = mods.pin(root, side);
        this.trial = new ModTrial(root, side, pin, mods, options.timeoutSeconds());
    }

    Result run(FrozenCase item, FrozenCasePlan plan, Path runDir) throws Exception {
        Map<String, String> environment = new java.util.HashMap<String, String>(System.getenv());
        if (side == ModTrialSide.CLIENT) { // a client with a loader runs on the Java of the harness only
            environment.keySet().removeAll(GameJava.VARIABLES);
        }
        boolean pinned = (side == ModTrialSide.CLIENT || !mods.needsLaterJava())
                && GameJava.selectFor(root, pin, environment);
        trial.driver(); // compiled before two games use it
        String expected, actual;
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try { // the two games do not depend on each other
            Future<String> alone = pool.submit(() -> loaderAlone(item, plan, runDir, environment, pinned));
            actual = trial.trace(plan.file(), mods.files(), runDir.resolve("mods-1"), environment);
            expected = alone.get();
        } catch (ExecutionException failure) {
            throw failure.getCause() instanceof Exception cause ? cause : failure;
        } finally {
            pool.close(); // waits for the loader alone, which has its own time limit
        }
        TraceDiffReport diff = DomainTraceDiff.compare(plan.input().domain(), mods.loader() + ":" + item.key(),
                expected, "with the mods", actual);
        if (diff.matched()) {
            return new Result(item, Status.SAME, "the mods change nothing here", diff, actual);
        }
        String detail = "first difference at " + diff.firstUnit() + ", " + diff.firstField() + ": without the mods "
                + diff.expectedValue() + ", with them " + diff.actualValue();
        if (!actual.equals(trial.trace(plan.file(), mods.files(), runDir.resolve("mods-2"), environment))) {
            detail += "; a second run with the mods gave another trace, so the mods are not repeatable here";
        }
        return new Result(item, Status.DIFFERENT, detail, diff, actual);
    }

    private String loaderAlone(FrozenCase item, FrozenCasePlan plan, Path runDir, Map<String, String> environment,
            boolean pinned) throws Exception {
        String frozen = pinned ? frozen(item) : null;
        Path kept = root.resolve(".worldline/playtest-vanilla/" + (frozen != null ? frozen : ScenarioHexDigest.sha256(
                Files.readString(pin) + plan.input().content() + environment.get("WORLDLINE_TWIN_JAVA"))) + ".gz");
        String trace = FrozenTraceStore.read(kept);
        if (trace != null && (frozen == null || frozen.equals(ScenarioHexDigest.sha256(trace)))) {
            return trace;
        }
        trace = trial.trace(plan.file(), List.of(), runDir.resolve("loader"), environment);
        String sha = ScenarioHexDigest.sha256(trace);
        if (frozen != null && !frozen.equals(sha)) {
            throw new IllegalStateException(mods.loader() + " with no mod gave sha256 " + sha
                    + ", the frozen one is " + frozen);
        }
        FrozenTraceStore.write(kept, trace);
        return trace;
    }

    /** The hash of the case on the loader with no mod, or null when the loader's evidence does not list it. */
    private String frozen(FrozenCase item) throws IOException {
        for (String line : Files.readAllLines(pin.resolveSibling("traces.sha256"), StandardCharsets.UTF_8)) {
            if (item.domain().equals(side.folder) && line.startsWith(item.name() + " ")) {
                return line.substring(item.name().length() + 1).trim();
            }
        }
        return null;
    }
}
