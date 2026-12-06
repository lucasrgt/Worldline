import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Gate check for the Beta 1.7.3 subsystem census: validates {@code census.tsv} schema, evidence
 * references, live official-JAR bytecode completeness, and the shrink-only uncovered ratchet.
 */
public final class SubsystemCensusCheck {
    static final String BASELINE = "gate/quality/subsystem-uncovered-baseline.properties";
    private static final Comparator<SubsystemCensus.Row> ROW_ORDER = Comparator
            .comparingInt((SubsystemCensus.Row r) -> SubsystemExtractor.KINDS.indexOf(r.kind()))
            .thenComparing(SubsystemCensus.Row::subsystem);

    private SubsystemCensusCheck() { }

    public static void main(String[] arguments) {
        boolean strict = arguments.length == 1 && "--strict".equals(arguments[0]);
        if (arguments.length > 1 || (arguments.length == 1 && !strict)) {
            System.err.println("usage: SubsystemCensusCheck [--strict]");
            System.exit(2);
        }
        try {
            execute(Path.of("").toAbsolutePath().normalize(), strict);
        } catch (Exception error) {
            System.err.println("subsystem census check failed: " + error.getMessage());
            System.exit(1);
        }
    }

    static void execute(Path root, boolean strict) throws IOException {
        List<SubsystemCensus.Row> rows = SubsystemCensus.readRows(root.resolve(SubsystemCensus.CENSUS_PATH));
        Properties baseline = StrictProperties.load(root.resolve(BASELINE));
        List<SubsystemExtractor.Item> extracted = null;
        if (SubsystemExtractor.localInputsPresent(root)) {
            extracted = SubsystemExtractor.extractFromRepo(root);
        } else if (strict) {
            throw new IllegalStateException("official JARs or RetroMCP mappings absent for --strict");
        }
        List<String> problems = verifyData(root, rows, extracted, baseline);
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("; ", problems));
        long covered = rows.stream().filter(r -> "COVERED".equals(r.status())).count();
        long partial = rows.stream().filter(r -> "PARTIAL".equals(r.status())).count();
        long uncovered = rows.stream().filter(r -> "UNCOVERED".equals(r.status())).count();
        String mode = extracted != null ? "bytecode-verified" : "baseline-only";
        System.out.println("  subsystem census (" + mode + "): " + rows.size() + " items ("
                + covered + " covered, " + partial + " partial, " + uncovered + " uncovered)");
    }

    static List<String> verifyData(Path root, List<SubsystemCensus.Row> rows,
            List<SubsystemExtractor.Item> extracted, Properties baseline) {
        List<String> problems = new ArrayList<>();
        if (rows.isEmpty()) { problems.add("census.tsv has no rows"); return problems; }
        Map<String, SubsystemCensus.Row> byKey = validateRows(root, rows, problems);
        if (extracted != null) validateBytecodeCompleteness(byKey, extracted, problems);
        validateRatchet(rows, baseline, problems);
        return problems;
    }

    private static Map<String, SubsystemCensus.Row> validateRows(Path root,
            List<SubsystemCensus.Row> rows, List<String> problems) {
        Map<String, SubsystemCensus.Row> byKey = new LinkedHashMap<>();
        SubsystemCensus.Row prev = null;
        for (SubsystemCensus.Row row : rows) {
            if (row.subsystem().isBlank() || row.classOrMember().isBlank() || row.evidence().isBlank())
                problems.add("blank census field in " + row.subsystem());
            if (!SubsystemExtractor.KINDS.contains(row.kind()))
                problems.add("unknown kind: " + row.kind());
            if (!SubsystemExtractor.DOMAINS.contains(row.domain()))
                problems.add("unknown domain for " + row.subsystem() + ": " + row.domain());
            if (!SubsystemExtractor.STATUSES.contains(row.status()))
                problems.add("unknown status for " + row.subsystem() + ": " + row.status());
            String key = SubsystemExtractor.keyOf(row.kind(), row.subsystem());
            if (byKey.put(key, row) != null) problems.add("duplicate census key: " + row.subsystem());
            if (prev != null && ROW_ORDER.compare(prev, row) > 0)
                problems.add("census rows unsorted around: " + row.subsystem());
            prev = row;
            validateEvidence(root, row, problems);
        }
        return byKey;
    }

    private static void validateEvidence(Path root, SubsystemCensus.Row row, List<String> problems) {
        if ("UNCOVERED".equals(row.status())) {
            if (!"none".equals(row.evidence()))
                problems.add("UNCOVERED row must have evidence=none: " + row.subsystem());
            return;
        }
        if ("none".equals(row.evidence())) {
            problems.add(row.status() + " row lacks evidence: " + row.subsystem());
            return;
        }
        for (String token : row.evidence().split(";")) {
            String trimmed = token.trim();
            int hash = trimmed.indexOf('#');
            String rel = hash >= 0 ? trimmed.substring(0, hash) : trimmed;
            if (rel.isBlank() || rel.contains("..") || rel.startsWith("/")) {
                problems.add("invalid evidence path for " + row.subsystem() + ": " + trimmed);
                continue;
            }
            Path resolved = root.resolve(rel).normalize();
            if (!resolved.startsWith(root) || !Files.exists(resolved))
                problems.add("missing evidence path for " + row.subsystem() + ": " + rel);
        }
    }

    private static void validateBytecodeCompleteness(Map<String, SubsystemCensus.Row> byKey,
            List<SubsystemExtractor.Item> extracted, List<String> problems) {
        Map<String, SubsystemExtractor.Item> expected = new LinkedHashMap<>();
        for (SubsystemExtractor.Item item : extracted) {
            String key = SubsystemExtractor.keyOf(item.kind(), item.subsystem());
            expected.put(key, item);
            SubsystemCensus.Row row = byKey.get(key);
            if (row == null) {
                problems.add("unlisted bytecode subsystem: " + item.kind() + " " + item.subsystem());
            } else if (!row.classOrMember().equals(item.classOrMember())) {
                problems.add("class_or_member drifted for " + item.subsystem()
                        + ": " + row.classOrMember() + " != " + item.classOrMember());
            }
        }
        for (Map.Entry<String, SubsystemCensus.Row> entry : byKey.entrySet()) {
            if (!expected.containsKey(entry.getKey())) {
                problems.add("stale census row absent from bytecode: " + entry.getValue().subsystem());
            }
        }
    }

    private static void validateRatchet(List<SubsystemCensus.Row> rows, Properties baseline,
            List<String> problems) {
        if (!"1".equals(baseline.getProperty("schema"))) {
            problems.add("invalid schema in " + BASELINE);
            return;
        }
        Map<String, Integer> actualByKind = new LinkedHashMap<>();
        for (String kind : SubsystemExtractor.KINDS) actualByKind.put(kind, 0);
        int actualTotal = 0;
        for (SubsystemCensus.Row row : rows) {
            if ("UNCOVERED".equals(row.status())) {
                actualTotal++;
                actualByKind.merge(row.kind(), 1, Integer::sum);
            }
        }
        checkCount(baseline, "uncovered.total", actualTotal, problems);
        int kindSum = 0;
        for (String kind : SubsystemExtractor.KINDS) {
            int actual = actualByKind.get(kind);
            checkCount(baseline, "uncovered." + kind, actual, problems);
            String recorded = baseline.getProperty("uncovered." + kind);
            if (recorded != null) kindSum += Integer.parseInt(recorded.trim());
        }
        String recTotal = baseline.getProperty("uncovered.total");
        if (recTotal != null && kindSum != Integer.parseInt(recTotal.trim()))
            problems.add("per-kind baseline sum " + kindSum + " != uncovered.total " + recTotal);
    }

    private static void checkCount(Properties baseline, String key, int actual, List<String> problems) {
        String raw = baseline.getProperty(key);
        if (raw == null || raw.isBlank()) { problems.add("missing ratchet key: " + key); return; }
        int recorded = Integer.parseInt(raw.trim());
        if (actual > recorded) problems.add(key + " grew: " + actual + " > " + recorded);
        else if (actual < recorded)
            problems.add(key + " shrank: " + actual + " < " + recorded + "; lower " + BASELINE);
    }
}
