package worldline.testkit;

import java.util.ArrayList;
import java.util.List;
import worldline.testmodel.ScenarioObservation;

/** Evaluates declarative TestKit 2.0 observations against a recorded trace. */
public final class ObservationEvaluator {
    private static final String UNSUPPORTED = "unsupported observation kind: ";

    private ObservationEvaluator() {
    }

    public static List<String> evaluate(List<ScenarioObservation> observations, String traceText,
            String traceSha256, boolean twinsMatched) {
        List<String> failures = new ArrayList<String>();
        if (observations == null || observations.isEmpty()) {
            return failures;
        }
        TickObservations ticks = null;
        String normalized = traceText == null ? "" : traceText.replace("\r\n", "\n");
        String[] lines = normalized.isEmpty() ? new String[0] : normalized.split("\n", -1);
        for (ScenarioObservation obs : observations) {
            boolean ticked = TickObservations.KINDS.contains(obs.kind());
            if (ticked && ticks == null) {
                ticks = new TickObservations(lines);
            }
            String failure = ticked ? ticks.check(obs.kind(), obs.args())
                    : check(obs, normalized, lines, traceSha256, twinsMatched);
            if (failure != null) {
                failures.add(failure);
            }
        }
        return failures;
    }

    /** Fails on an observation no trace can pass, so a mistake shows before the game runs. */
    static void validate(List<ScenarioObservation> observations) {
        for (String failure : evaluate(observations, "", "", true)) {
            if (failure.startsWith(UNSUPPORTED)) {
                throw new IllegalArgumentException(failure);
            }
        }
    }

    private static String check(ScenarioObservation obs, String text, String[] lines,
            String sha256, boolean twinsMatched) {
        String kind = obs.kind();
        List<String> args = obs.args();
        if ("twins-match".equals(kind)) {
            return twinsMatched ? null : "twins-match failed";
        }
        if ("contains".equals(kind) || "marker".equals(kind)) {
            String needle = String.join(" ", args);
            return !needle.isEmpty() && text.contains(needle)
                    ? null : kind + " missing: " + needle;
        }
        if ("line-prefix".equals(kind)) {
            String prefix = String.join(" ", args);
            for (String line : lines) {
                if (line.startsWith(prefix)) {
                    return null;
                }
            }
            return "line-prefix missing: " + prefix;
        }
        if ("sha256".equals(kind)) {
            String expected = requireArg(args, 0, kind);
            return expected.equals(sha256) ? null
                    : "sha256 mismatch: expected=" + expected + " actual=" + sha256;
        }
        if ("min-ticks".equals(kind)) {
            int required = Integer.parseInt(requireArg(args, 0, kind));
            int maxTick = -1;
            for (String line : lines) {
                if (line.startsWith("t ")) {
                    String[] parts = line.split("\\s+");
                    if (parts.length >= 2) {
                        maxTick = Math.max(maxTick, Integer.parseInt(parts[1]));
                    }
                }
            }
            return maxTick >= required ? null
                    : "min-ticks failed: expected>=" + required + " actual=" + maxTick;
        }
        if ("block-state-seen".equals(kind)) {
            String id = requireArg(args, 0, kind);
            String meta = args.size() > 1 ? args.get(1) : null;
            for (String line : lines) {
                if (line.startsWith("b ")) {
                    String[] parts = line.split("\\s+");
                    if (parts.length >= 6 && parts[4].equals(id)
                            && (meta == null || parts[5].equals(meta))) {
                        return null;
                    }
                }
            }
            return "block-state-seen missing: " + id + (meta == null ? "" : ":" + meta);
        }
        if ("block-changes-at-least".equals(kind)) {
            int required = Integer.parseInt(requireArg(args, 0, kind));
            int count = 0;
            for (String line : lines) {
                if (line.startsWith("b ")) {
                    count++;
                }
            }
            return count >= required ? null
                    : "block-changes-at-least failed: expected>=" + required + " actual=" + count;
        }
        if ("chunk-count".equals(kind)) {
            int required = Integer.parseInt(requireArg(args, 0, kind));
            for (String line : lines) {
                if (line.startsWith("end ")) {
                    int actual = Integer.parseInt(line.substring(4).trim());
                    return actual == required ? null
                            : "chunk-count mismatch: expected=" + required + " actual=" + actual;
                }
            }
            return "chunk-count missing end marker";
        }
        if ("populated-all".equals(kind)) {
            int chunks = 0;
            for (String line : lines) {
                if (line.contains(" populated=")) {
                    chunks++;
                    if (!line.endsWith(" populated=1")) {
                        return "unpopulated chunk: " + line;
                    }
                }
            }
            return chunks > 0 ? null : "populated-all found zero chunks";
        }
        if ("chunk-field".equals(kind)) {
            String cx = requireArg(args, 0, kind);
            String cz = requireArg(args, 1, kind);
            String key = requireArg(args, 2, kind);
            String expected = requireArg(args, 3, kind);
            String prefix = cx + " " + cz + " ";
            String token = key + "=" + expected;
            for (String line : lines) {
                if (line.startsWith(prefix)) {
                    return line.contains(token) ? null
                            : "chunk-field mismatch at (" + cx + "," + cz + "): expected " + token;
                }
            }
            return "chunk-field missing chunk (" + cx + "," + cz + ")";
        }
        return UNSUPPORTED + kind;
    }

    private static String requireArg(List<String> args, int index, String kind) {
        if (index >= args.size()) {
            throw new IllegalArgumentException(
                    "observation '" + kind + "' missing argument " + index);
        }
        return args.get(index);
    }
}
