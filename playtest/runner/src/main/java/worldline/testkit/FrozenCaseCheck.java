package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import worldline.testmodel.EvidenceDomain;
import worldline.testmodel.ScenarioHexDigest;
import worldline.testmodel.TraceDiffReport;

/**
 * Runs one frozen case. Without a candidate, the official game must repeat the frozen hash. With one, the
 * candidate gets the same input and its trace is compared with the official one, tick by tick. The official
 * trace comes from the evidence when it is published there. Otherwise the official game records it once, and
 * it is kept under its own hash for the next candidate.
 */
public final class FrozenCaseCheck {
    /** What a check found. */
    public enum Status { SAME, DIFFERENT, FAILED, SKIPPED }

    /** The result of one case; {@code diff} and {@code trace} are null unless a candidate ran. */
    public record Result(FrozenCase item, Status status, String detail, TraceDiffReport diff, String trace) {
    }

    private final ScenarioRunnerOptions options;

    public FrozenCaseCheck(ScenarioRunnerOptions options) {
        this.options = options;
    }

    /** Why this case cannot run on its own, or null when it can. */
    public String skipped(FrozenCase item) throws IOException {
        if (item.domain().equals(FrozenServerCheck.DOMAIN)) {
            return FrozenServerCheck.skipped(options.repositoryRoot(), item);
        }
        return FrozenCasePlan.of(options.repositoryRoot(), item, options.workDirectory()).skipped();
    }

    public Result run(FrozenCase item) throws Exception {
        Path runDir = options.workDirectory().resolve(item.key().replace('/', '-'));
        DomainScenarioRunner.cleanDirectory(runDir);
        Files.createDirectories(runDir);
        try {
            String skipped = skipped(item);
            if (skipped == null && options.mods() != null) {
                skipped = ModTrialSide.skipped(item);
            } else if (skipped == null && !item.domain().equals(FrozenServerCheck.DOMAIN) && options.server() != null) {
                skipped = "--server is for the protocol cases";
            } else if (skipped == null && item.domain().equals(FrozenServerCheck.DOMAIN)) {
                if (!options.hasExternalCandidate()) {
                    return FrozenServerCheck.run(item, options, runDir);
                }
                skipped = "a protocol case needs --server, not --candidate";
            }
            if (skipped != null) {
                return new Result(item, Status.SKIPPED, skipped, null, null);
            }
            if (item.domain().equals(FrozenServerCheck.DOMAIN)) {
                return new FrozenModServerCheck(ModTrial.of(options, EvidenceDomain.PROTOCOL), options)
                        .run(item, runDir);
            }
            FrozenCasePlan plan = FrozenCasePlan.of(options.repositoryRoot(), item, runDir);
            if (options.mods() != null) {
                return new FrozenModCheck(ModTrial.of(options, plan.input().domain())).run(item, plan, runDir);
            }
            if (!options.hasExternalCandidate()) {
                official(item, plan, runDir);
                return new Result(item, Status.SAME, "the official game repeats sha256 " + item.sha256(), null, null);
            }
            return plan.input() == null
                    ? new Result(item, Status.SKIPPED, "no input file: only the official game runs it", null, null)
                    : candidate(item, plan, runDir);
        } catch (IllegalStateException failure) {
            return new Result(item, Status.FAILED, failure.getMessage(), null, null);
        } finally {
            if (!options.keepScratch()) {
                DomainScenarioRunner.cleanDirectory(runDir);
            }
        }
    }

    private Result candidate(FrozenCase item, FrozenCasePlan plan, Path runDir) throws Exception {
        Path kept = options.repositoryRoot().resolve(".worldline/playtest-vanilla/" + item.sha256() + ".gz");
        String expected = published(item);
        if (expected == null) {
            expected = FrozenTraceStore.read(kept);
        }
        if (expected != null && !ScenarioHexDigest.sha256(expected).equals(item.sha256())) {
            expected = null;
        }
        if (expected == null) {
            expected = official(item, plan, runDir);
            FrozenTraceStore.write(kept, expected);
        }
        Path input = plan.file();
        if (input == null) {
            input = runDir.resolve(plan.input().scenarioName() + "." + plan.input().fileExtension());
            Files.writeString(input, plan.input().content(), StandardCharsets.UTF_8);
        }
        String actual = ExternalCandidateExecutor.run(plan.input(), input, runDir, options);
        TraceDiffReport diff = DomainTraceDiff.compare(plan.input().domain(), "official:" + item.key(), expected,
                "candidate", actual);
        return new Result(item, diff.matched() ? Status.SAME : Status.DIFFERENT, diff.matched()
                ? "the candidate matches the official game" : "first difference at " + diff.firstUnit() + ", "
                + diff.firstField() + ": official " + diff.expectedValue() + ", candidate " + diff.actualValue(),
                diff, actual);
    }

    private String official(FrozenCase item, FrozenCasePlan plan, Path runDir) throws Exception {
        String trace = plan.recorder().record(options.repositoryRoot(), runDir.resolve("recorder.log"),
                options.timeoutSeconds());
        String sha = trace == null ? item.sha256() : ScenarioHexDigest.sha256(trace);
        if (!sha.equals(item.sha256())) {
            throw new IllegalStateException("the official game gave sha256 " + sha + ", the frozen one is "
                    + item.sha256());
        }
        return trace;
    }

    /** The official trace the evidence publishes beside the hash, or null when it holds only the hash. */
    private String published(FrozenCase item) throws IOException {
        Path source = options.repositoryRoot().resolve(item.source());
        for (String stem : List.of(FrozenCasePlan.stem(item), item.name())) {
            for (String suffix : List.of(".trace", ".digest", ".evidence", ".txt")) {
                Path file = source.resolveSibling(stem + suffix);
                if (Files.isRegularFile(file)) {
                    String trace = Files.readString(file, StandardCharsets.UTF_8);
                    if (ScenarioHexDigest.sha256(trace).equals(item.sha256())) {
                        return trace;
                    }
                }
            }
        }
        return null;
    }
}
