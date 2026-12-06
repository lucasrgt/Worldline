package worldline.testmodel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable result of running a TestKit 2.0 scenario in twin or external-candidate mode. */
public final class ScenarioRunReport {
    private final EvidenceScenario scenario;
    private final CompiledScenario compiled;
    private final String mode;
    private final boolean passed;
    private final String baselineSha256;
    private final String actualSha256;
    private final String traceText;
    private final TraceDiffReport diff;
    private final List<String> observationFailures;
    private final String summary;
    private final long durationMillis;

    public ScenarioRunReport(EvidenceScenario scenario, CompiledScenario compiled, String mode,
            boolean passed, String baselineSha256, String actualSha256, String traceText,
            TraceDiffReport diff, List<String> observationFailures, String summary,
            long durationMillis) {
        if (scenario == null || compiled == null || mode == null || diff == null) {
            throw new NullPointerException("run report field");
        }
        this.scenario = scenario;
        this.compiled = compiled;
        this.mode = mode;
        this.passed = passed;
        this.baselineSha256 = baselineSha256 == null ? "" : baselineSha256;
        this.actualSha256 = actualSha256 == null ? "" : actualSha256;
        this.traceText = traceText == null ? "" : traceText;
        this.diff = diff;
        this.observationFailures = Collections.unmodifiableList(
                new ArrayList<String>(observationFailures == null
                        ? Collections.<String>emptyList() : observationFailures));
        this.summary = summary == null ? "" : summary;
        this.durationMillis = durationMillis;
    }

    public EvidenceScenario scenario() {
        return scenario;
    }

    public CompiledScenario compiled() {
        return compiled;
    }

    public String mode() {
        return mode;
    }

    public boolean passed() {
        return passed;
    }

    public String baselineSha256() {
        return baselineSha256;
    }

    public String actualSha256() {
        return actualSha256;
    }

    public String traceText() {
        return traceText;
    }

    public TraceDiffReport diff() {
        return diff;
    }

    public List<String> observationFailures() {
        return observationFailures;
    }

    public String summary() {
        return summary;
    }

    public long durationMillis() {
        return durationMillis;
    }

    public String render() {
        StringBuilder out = new StringBuilder();
        out.append("WORLDLINE_PLAYTEST_RUN=").append(passed ? "PASS" : "FAIL").append('\n');
        out.append("scenario=").append(scenario.name()).append('\n');
        out.append("game=").append(scenario.gameVersion()).append('\n');
        out.append("variant=").append(scenario.variant().id()).append('\n');
        out.append("domain=").append(scenario.domain().id()).append('\n');
        out.append("mode=").append(mode).append('\n');
        out.append("compiled.format=").append(compiled.targetFormat()).append('\n');
        out.append("compiled.sha256=").append(compiled.sha256()).append('\n');
        out.append("baseline.sha256=").append(baselineSha256).append('\n');
        out.append("actual.sha256=").append(actualSha256).append('\n');
        out.append("duration.ms=").append(durationMillis).append('\n');
        if (!summary.isEmpty()) {
            out.append("summary=").append(summary).append('\n');
        }
        out.append(diff.render());
        if (!observationFailures.isEmpty()) {
            out.append("observation.failures=").append(observationFailures.size()).append('\n');
            for (String failure : observationFailures) {
                out.append("observation.failure=").append(failure).append('\n');
            }
        }
        return out.toString();
    }
}
