package worldline.testkit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import worldline.analysis.TraceDiff;
import worldline.testkit.DomainTraceFields.FieldDiff;
import worldline.testmodel.EvidenceDomain;
import worldline.testmodel.TraceDiffReport;
import worldline.trace.CanonicalStateDocument;

/** Structured trace diff engine naming the first divergent tick, chunk, frame, file, or packet. */
public final class DomainTraceDiff {
    private static final int MAX_DETAILS = 25;

    private DomainTraceDiff() {
    }

    public static TraceDiffReport compare(EvidenceDomain domain, String expected, String actual) {
        return compare(domain, "expected", expected, "actual", actual);
    }

    public static TraceDiffReport compare(EvidenceDomain domain, String expectedLabel,
            String expected, String actualLabel, String actual) {
        if (domain == null || expected == null || actual == null) {
            throw new NullPointerException("trace diff input");
        }
        String left = expected.replace("\r\n", "\n").replace('\r', '\n');
        String right = actual.replace("\r\n", "\n").replace('\r', '\n');
        if (left.equals(right)) {
            return TraceDiffReport.match(domain, expectedLabel, actualLabel);
        }
        if (left.startsWith("v2|seed=") && right.startsWith("v2|seed=")) {
            return compareCanonical(domain, expectedLabel, left, actualLabel, right);
        }
        List<String> leftLines = splitLines(left);
        List<String> rightLines = splitLines(right);
        String header = leftLines.isEmpty() ? "" : leftLines.get(0);
        if (header.startsWith("probe-trace ")) {
            return scan(domain, expectedLabel, leftLines, actualLabel, rightLines, Mode.PROBE);
        }
        if (domain == EvidenceDomain.SERVER_SIMULATION || domain == EvidenceDomain.LIGHTING
                || header.startsWith("lockstep-trace ")) {
            return scan(domain, expectedLabel, leftLines, actualLabel, rightLines, Mode.LOCKSTEP);
        }
        if (domain == EvidenceDomain.CLIENT_SIMULATION || header.startsWith("client-trace ")) {
            return scan(domain, expectedLabel, leftLines, actualLabel, rightLines, Mode.CLIENT);
        }
        if (domain == EvidenceDomain.WORLDGEN || header.startsWith("terrain-trace ")) {
            return scan(domain, expectedLabel, leftLines, actualLabel, rightLines, Mode.TERRAIN);
        }
        if (domain == EvidenceDomain.RENDERING || header.startsWith("render-evidence ")) {
            return scan(domain, expectedLabel, leftLines, actualLabel, rightLines, Mode.RENDER);
        }
        if (domain == EvidenceDomain.SAVES || header.startsWith("saves-digest ")) {
            return scan(domain, expectedLabel, leftLines, actualLabel, rightLines, Mode.SAVES);
        }
        return scan(domain, expectedLabel, leftLines, actualLabel, rightLines, Mode.WIRE);
    }

    private enum Mode { LOCKSTEP, CLIENT, TERRAIN, RENDER, SAVES, WIRE, PROBE }

    private static TraceDiffReport compareCanonical(EvidenceDomain domain, String expectedLabel,
            String left, String actualLabel, String right) {
        TraceDiff diff = TraceDiff.compare(CanonicalStateDocument.parse(left.trim()),
                CanonicalStateDocument.parse(right.trim()));
        if (!diff.diverged()) {
            return TraceDiffReport.match(domain, expectedLabel, actualLabel);
        }
        String unit = diff.recordLabel().isEmpty() ? "header" : diff.recordLabel();
        List<String> details = Arrays.asList(diff.kind() + " at " + unit + " field=" + diff.field()
                + " expected=" + diff.left() + " actual=" + diff.right());
        return TraceDiffReport.diverged(domain, expectedLabel, actualLabel, domain.unitKind(),
                unit, diff.field(), diff.left(), diff.right(), Math.max(1, diff.recordIndex() + 1),
                1, details);
    }

    private static TraceDiffReport scan(EvidenceDomain domain, String expectedLabel,
            List<String> left, String actualLabel, List<String> right, Mode mode) {
        String context = mode == Mode.RENDER ? "frame" : "header";
        boolean inLuma = false;
        int lumaRow = 0;
        FieldDiff first = null;
        int firstLine = -1;
        int totalDiffs = 0;
        List<String> details = new ArrayList<String>();
        int max = Math.max(left.size(), right.size());
        for (int index = 0; index < max; index++) {
            String a = index < left.size() ? left.get(index) : "<EOF>";
            String b = index < right.size() ? right.get(index) : "<EOF>";
            if (mode == Mode.LOCKSTEP || mode == Mode.CLIENT) {
                context = updateTickUnit(context, a, b);
            } else if (mode == Mode.RENDER && a.startsWith("name ")) {
                context = "frame " + a.substring(5).trim();
            } else if (mode == Mode.SAVES && a.startsWith("file ")) {
                String[] parts = a.split("\\s+");
                if (parts.length >= 2) {
                    context = parts[1];
                }
            }
            boolean lumaHeader = mode == Mode.RENDER && a.startsWith("luma_grid ");
            if (a.equals(b)) {
                if (lumaHeader) {
                    inLuma = true;
                    lumaRow = 0;
                } else if (inLuma) {
                    lumaRow++;
                }
                continue;
            }
            totalDiffs++;
            FieldDiff fd = diffLine(mode, context, inLuma && !lumaHeader, lumaRow, a, b);
            if (inLuma && !lumaHeader) {
                lumaRow++;
            }
            if (first == null) {
                first = fd;
                firstLine = index + 1;
            }
            if (details.size() < MAX_DETAILS) {
                details.add("line " + (index + 1) + " [" + fd.unit + "] " + fd.field
                        + ": expected=" + fd.expected + " actual=" + fd.actual);
            }
        }
        if (first == null) {
            return TraceDiffReport.match(domain, expectedLabel, actualLabel);
        }
        return TraceDiffReport.diverged(domain, expectedLabel, actualLabel, first.unitKind,
                first.unit, first.field, first.expected, first.actual, firstLine, totalDiffs,
                details);
    }

    private static FieldDiff diffLine(Mode mode, String context, boolean lumaRowActive,
            int lumaRow, String a, String b) {
        if (mode == Mode.LOCKSTEP) {
            return "header".equals(context) ? DomainTraceFields.diffHeaderLine(a, b)
                    : DomainTraceFields.diffLockstepLine(context, a, b);
        }
        if (mode == Mode.CLIENT) {
            return "header".equals(context) ? DomainTraceFields.diffHeaderLine(a, b)
                    : DomainTraceFields.diffClientLine(context, a, b);
        }
        if (mode == Mode.TERRAIN) {
            return DomainTraceFields.diffTerrainLine(a, b);
        }
        if (mode == Mode.SAVES) {
            return DomainTraceFields.diffSavesLine(context, a, b);
        }
        if (mode == Mode.WIRE) {
            return DomainTraceFields.diffWireLine(a, b);
        }
        if (mode == Mode.RENDER) {
            if (lumaRowActive) {
                return new FieldDiff("frame", context, "luma_grid[" + lumaRow + "]", a, b);
            }
            FieldDiff header = DomainTraceFields.diffHeaderLine(a, b);
            return new FieldDiff("frame", context, header.field, header.expected, header.actual);
        }
        String[] leftSplit = a.split("\\s+", 2);
        String[] rightSplit = b.split("\\s+", 2);
        String key = leftSplit.length > 0 && !leftSplit[0].isEmpty() ? leftSplit[0] : "line";
        if (leftSplit[0].equals(rightSplit.length > 0 ? rightSplit[0] : "")
                && (a.contains("=") || b.contains("="))) {
            return DomainTraceFields.diffKeyValues("probe", key, "", a, b, 1);
        }
        return new FieldDiff("probe", key, key,
                leftSplit.length > 1 ? leftSplit[1] : a,
                rightSplit.length > 1 ? rightSplit[1] : b);
    }

    private static String updateTickUnit(String current, String left, String right) {
        String probe = !left.isEmpty() ? left : right;
        if (probe.startsWith("setup ") || "setup".equals(probe)) {
            return "setup";
        }
        if (probe.startsWith("t ")) {
            String[] parts = probe.split("\\s+");
            if (parts.length >= 2 && DomainTraceFields.isInteger(parts[1])) {
                return "tick " + parts[1];
            }
        }
        return current;
    }

    private static List<String> splitLines(String text) {
        if (text.isEmpty()) {
            return new ArrayList<String>();
        }
        String trimmed = text.endsWith("\n") ? text.substring(0, text.length() - 1) : text;
        return Arrays.asList(trimmed.split("\n", -1));
    }
}
