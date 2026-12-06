package worldline.testmodel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Structured comparison report naming the first divergent tick, chunk, frame, or packet. */
public final class TraceDiffReport {
    private final boolean matched;
    private final EvidenceDomain domain;
    private final String expectedLabel;
    private final String actualLabel;
    private final String firstUnitKind;
    private final String firstUnit;
    private final String firstField;
    private final String expectedValue;
    private final String actualValue;
    private final int lineNumber;
    private final int totalDiffs;
    private final List<String> details;

    private TraceDiffReport(boolean matched, EvidenceDomain domain, String expectedLabel,
            String actualLabel, String firstUnitKind, String firstUnit, String firstField,
            String expectedValue, String actualValue, int lineNumber, int totalDiffs,
            List<String> details) {
        this.matched = matched;
        this.domain = domain;
        this.expectedLabel = expectedLabel;
        this.actualLabel = actualLabel;
        this.firstUnitKind = firstUnitKind;
        this.firstUnit = firstUnit;
        this.firstField = firstField;
        this.expectedValue = expectedValue;
        this.actualValue = actualValue;
        this.lineNumber = lineNumber;
        this.totalDiffs = totalDiffs;
        this.details = Collections.unmodifiableList(new ArrayList<String>(details));
    }

    public static TraceDiffReport match(EvidenceDomain domain, String expectedLabel,
            String actualLabel) {
        return new TraceDiffReport(true, domain, expectedLabel, actualLabel,
                "", "", "", "", "", -1, 0, Collections.<String>emptyList());
    }

    public static TraceDiffReport diverged(EvidenceDomain domain, String expectedLabel,
            String actualLabel, String firstUnitKind, String firstUnit, String firstField,
            String expectedValue, String actualValue, int lineNumber, int totalDiffs,
            List<String> details) {
        return new TraceDiffReport(false, domain, expectedLabel, actualLabel, firstUnitKind,
                firstUnit, firstField, expectedValue, actualValue, lineNumber, totalDiffs,
                details == null ? Collections.<String>emptyList() : details);
    }

    public boolean matched() {
        return matched;
    }

    public EvidenceDomain domain() {
        return domain;
    }

    public String expectedLabel() {
        return expectedLabel;
    }

    public String actualLabel() {
        return actualLabel;
    }

    public String firstUnitKind() {
        return firstUnitKind;
    }

    public String firstUnit() {
        return firstUnit;
    }

    public String firstField() {
        return firstField;
    }

    public String expectedValue() {
        return expectedValue;
    }

    public String actualValue() {
        return actualValue;
    }

    public int lineNumber() {
        return lineNumber;
    }

    public int totalDiffs() {
        return totalDiffs;
    }

    public List<String> details() {
        return details;
    }

    public String render() {
        StringBuilder out = new StringBuilder();
        out.append("worldline-diff 2\n");
        out.append("domain=").append(domain.id()).append('\n');
        out.append("status=").append(matched ? "MATCH" : "DIVERGED").append('\n');
        out.append("expected.label=").append(expectedLabel).append('\n');
        out.append("actual.label=").append(actualLabel).append('\n');
        if (!matched) {
            out.append("first.unit.kind=").append(firstUnitKind).append('\n');
            out.append("first.unit=").append(firstUnit).append('\n');
            out.append("first.field=").append(firstField).append('\n');
            out.append("first.line=").append(lineNumber).append('\n');
            out.append("first.expected=").append(expectedValue).append('\n');
            out.append("first.actual=").append(actualValue).append('\n');
            out.append("total.diffs=").append(totalDiffs).append('\n');
            for (String detail : details) {
                out.append("detail=").append(detail).append('\n');
            }
        }
        return out.toString();
    }
}
