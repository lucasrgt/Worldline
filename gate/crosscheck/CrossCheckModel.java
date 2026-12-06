import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/**
 * Shared result model, finding-ratchet evaluator, and file/TSV helpers for cross-oracle checks.
 */
final class CrossCheckModel {
    static final String FINDINGS_FILE = "gate/quality/cross-oracle-findings.properties";

    enum Status {
        AGREE,
        FINDING,
        HASH_ONLY_GAP
    }

    record CheckResult(String id, String axis, String oracles, String inputs, Status status, String detail) {
    }

    record FindingSpec(String id, String auditRef, String summary) {
    }

    private CrossCheckModel() {
    }

    static List<FindingSpec> loadKnownFindings(Path file) throws IOException {
        Properties props = StrictProperties.load(file);
        if (!"1".equals(props.getProperty("schema"))) {
            throw new IllegalStateException(FINDINGS_FILE + " must declare schema=1");
        }
        Set<String> ids = new TreeSet<>();
        for (String key : props.stringPropertyNames()) {
            if ("schema".equals(key)) {
                continue;
            }
            if (!key.startsWith("finding.") || (!key.endsWith(".audit") && !key.endsWith(".summary"))) {
                throw new IllegalStateException(FINDINGS_FILE + " has unknown key: " + key);
            }
            String body = key.substring("finding.".length());
            int dot = body.lastIndexOf('.');
            ids.add(body.substring(0, dot));
        }
        List<FindingSpec> specs = new ArrayList<>();
        for (String id : ids) {
            String audit = props.getProperty("finding." + id + ".audit", "").trim();
            String summary = props.getProperty("finding." + id + ".summary", "").trim();
            if (audit.isEmpty()) {
                throw new IllegalStateException(FINDINGS_FILE + " missing audit ref for " + id);
            }
            if (summary.split("\\s+").length < 5) {
                throw new IllegalStateException(FINDINGS_FILE + " summary too short for " + id);
            }
            specs.add(new FindingSpec(id, audit, summary));
        }
        return specs;
    }

    /**
     * Fails closed on any unregistered FINDING, any stale entry in known findings whose defect was
     * fixed, or any FINDING at all in strict mode.
     */
    static List<String> evaluate(List<CheckResult> results, List<FindingSpec> known, boolean strict) {
        List<String> problems = new ArrayList<>();
        Set<String> seenIds = new LinkedHashSet<>();
        Map<String, FindingSpec> knownById = new LinkedHashMap<>();
        for (FindingSpec spec : known) {
            knownById.put(spec.id(), spec);
        }
        Set<String> triggered = new LinkedHashSet<>();
        for (CheckResult result : results) {
            if (!seenIds.add(result.id())) {
                problems.add("duplicate cross-check id: " + result.id());
            }
            if (result.status() == Status.FINDING) {
                triggered.add(result.id());
                if (strict) {
                    problems.add("strict finding [" + result.id() + "] (" + result.oracles() + "): "
                            + result.detail());
                } else if (!knownById.containsKey(result.id())) {
                    problems.add("new cross-oracle disagreement [" + result.id() + "] ("
                            + result.oracles() + "): " + result.detail());
                }
            }
        }
        for (FindingSpec spec : known) {
            if (!triggered.contains(spec.id())) {
                problems.add("stale audited finding [" + spec.id() + "] no longer triggers; remove it from "
                        + FINDINGS_FILE);
            }
        }
        return problems;
    }

    static List<String> readLines(Path path) throws IOException {
        if (!Files.isRegularFile(path)) {
            throw new IllegalStateException("missing frozen evidence file: " + path);
        }
        return Files.readAllLines(path, StandardCharsets.UTF_8);
    }

    static String sha256File(Path path) throws IOException {
        try {
            return HexDigest.sha256Hex(Files.readAllBytes(path));
        } catch (IOException error) {
            throw error;
        } catch (Exception error) {
            throw new IllegalStateException("sha256 failed for " + path, error);
        }
    }

    static String verifySidecarSha256(Path dataFile, Path shaFile) throws IOException {
        String actual = sha256File(dataFile);
        List<String> lines = readLines(shaFile);
        String expected = lines.stream().map(String::trim).filter(s -> !s.isEmpty() && !s.startsWith("#"))
                .findFirst().orElse("").split("\\s+")[0];
        if (!actual.equals(expected)) {
            return dataFile.getFileName() + " sha256 " + actual + " != sidecar " + expected;
        }
        return null;
    }

    static Map<String, String> loadSuiteSignals(Path suiteTsv) throws IOException {
        Map<String, String> signals = new LinkedHashMap<>();
        for (String line : readLines(suiteTsv)) {
            if (line.isBlank() || line.startsWith("#") || line.startsWith("smoke\t")) {
                continue;
            }
            String[] cols = line.split("\t", 4);
            if (cols.length == 4) {
                signals.put(cols[0], cols[3]);
            }
        }
        return signals;
    }

    static Map<String, String> loadSuiteSignatures(Path suiteTsv) throws IOException {
        Map<String, String> sigs = new LinkedHashMap<>();
        for (String line : readLines(suiteTsv)) {
            if (line.isBlank() || line.startsWith("#") || line.startsWith("smoke\t")) {
                continue;
            }
            String[] cols = line.split("\t", 4);
            if (cols.length == 4) {
                sigs.put(cols[0], cols[2]);
            }
        }
        return sigs;
    }

    static Map<String, String> parseKeyValues(String csv) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String token : csv.split(",")) {
            int eq = token.indexOf('=');
            if (eq > 0) {
                map.put(token.substring(0, eq).trim(), token.substring(eq + 1).trim());
            }
        }
        return map;
    }

    static Map<String, String> parseSpaceKv(String line) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String token : line.trim().split("\\s+")) {
            int eq = token.indexOf('=');
            if (eq > 0) {
                map.put(token.substring(0, eq), token.substring(eq + 1));
            }
        }
        return map;
    }

    static List<String> listSortedNames(Path directory, String suffix) throws IOException {
        List<String> names = new ArrayList<>();
        try (var stream = Files.list(directory)) {
            for (Path child : stream.toList()) {
                String name = child.getFileName().toString();
                if (Files.isRegularFile(child) && name.endsWith(suffix)) {
                    names.add(name);
                }
            }
        }
        names.sort(null);
        return names;
    }
}
