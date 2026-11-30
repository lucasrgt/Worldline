import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CLI entry point for Worldline's bytecode-derived Beta 1.7.3 subsystem census.
 *
 * <pre>
 * java -Xmx1g -cp .worldline/gate/classes SubsystemCensus --dump|--generate|--summary|--verify
 * </pre>
 */
public final class SubsystemCensus {
    static final String CENSUS_PATH = "tools/harness/subsystems/census.tsv";
    static final String HEADER = "subsystem\tkind\tclass_or_member\tdomain\tstatus\tevidence";

    private SubsystemCensus() { }

    public static void main(String[] arguments) {
        try {
            String mode = arguments.length == 0 ? "--summary" : arguments[0];
            if (arguments.length > 1) throw new IllegalArgumentException("too many arguments");
            Path root = Path.of("").toAbsolutePath().normalize();
            switch (mode) {
                case "--dump" -> dump(root);
                case "--generate" -> generate(root);
                case "--summary" -> summary(root);
                case "--verify" -> SubsystemCensusCheck.execute(root, true);
                default -> throw new IllegalArgumentException(
                        "usage: SubsystemCensus [--dump|--generate|--summary|--verify]");
            }
        } catch (Exception error) {
            System.err.println("subsystem census failed: " + error.getMessage());
            System.exit(1);
        }
    }

    private static void dump(Path root) throws IOException {
        List<SubsystemExtractor.Item> items = SubsystemExtractor.extractFromRepo(root);
        Map<String, Integer> byKind = new LinkedHashMap<>();
        for (String kind : SubsystemExtractor.KINDS) byKind.put(kind, 0);
        for (SubsystemExtractor.Item item : items) {
            byKind.merge(item.kind(), 1, Integer::sum);
            System.out.println(item.subsystem() + "\t" + item.kind() + "\t"
                    + item.classOrMember() + "\t" + item.domain());
        }
        System.err.println("TOTAL=" + items.size() + " BY_KIND=" + byKind);
    }

    private static void generate(Path root) throws IOException {
        Path censusPath = root.resolve(CENSUS_PATH);
        Map<String, Row> existing = Files.isRegularFile(censusPath)
                ? readRowsByKey(censusPath) : Map.of();
        List<SubsystemExtractor.Item> items = SubsystemExtractor.extractFromRepo(root);
        StringBuilder out = new StringBuilder(HEADER).append('\n');
        for (SubsystemExtractor.Item item : items) {
            Row prev = existing.get(SubsystemExtractor.keyOf(item.kind(), item.subsystem()));
            String domain = prev != null ? prev.domain() : item.domain();
            String status = prev != null ? prev.status() : "UNCOVERED";
            String evidence = prev != null ? prev.evidence() : "none";
            out.append(item.subsystem()).append('\t')
                    .append(item.kind()).append('\t')
                    .append(item.classOrMember()).append('\t')
                    .append(domain).append('\t')
                    .append(status).append('\t')
                    .append(evidence).append('\n');
        }
        Files.writeString(censusPath, out.toString(), StandardCharsets.UTF_8);
        System.out.println("wrote " + items.size() + " rows to " + CENSUS_PATH);
    }

    private static void summary(Path root) throws IOException {
        List<Row> rows = readRows(root.resolve(CENSUS_PATH));
        Map<String, int[]> counts = new LinkedHashMap<>();
        for (String kind : SubsystemExtractor.KINDS) counts.put(kind, new int[3]);
        int[] total = new int[3];
        for (Row row : rows) {
            int idx = statusIndex(row.status());
            counts.get(row.kind())[idx]++;
            total[idx]++;
        }
        System.out.println("kind\ttotal\tCOVERED\tPARTIAL\tUNCOVERED");
        for (Map.Entry<String, int[]> e : counts.entrySet()) {
            int[] c = e.getValue();
            System.out.println(e.getKey() + "\t" + (c[0] + c[1] + c[2])
                    + "\t" + c[0] + "\t" + c[1] + "\t" + c[2]);
        }
        System.out.println("TOTAL\t" + (total[0] + total[1] + total[2])
                + "\t" + total[0] + "\t" + total[1] + "\t" + total[2]);
    }

    static List<Row> readRows(Path path) throws IOException {
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        if (lines.isEmpty() || !HEADER.equals(lines.get(0)))
            throw new IllegalStateException("census header drifted: " + path);
        List<Row> rows = new java.util.ArrayList<>(lines.size());
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) continue;
            String[] cols = line.split("\t", -1);
            if (cols.length != 6)
                throw new IllegalStateException("census row " + (i + 1) + " has " + cols.length + " cols");
            rows.add(new Row(cols[0], cols[1], cols[2], cols[3], cols[4], cols[5]));
        }
        return List.copyOf(rows);
    }

    static Map<String, Row> readRowsByKey(Path path) throws IOException {
        Map<String, Row> map = new LinkedHashMap<>();
        for (Row row : readRows(path)) {
            map.put(SubsystemExtractor.keyOf(row.kind(), row.subsystem()), row);
        }
        return map;
    }

    private static int statusIndex(String status) {
        return switch (status) {
            case "COVERED" -> 0;
            case "PARTIAL" -> 1;
            case "UNCOVERED" -> 2;
            default -> throw new IllegalStateException("invalid status: " + status);
        };
    }

    record Row(String subsystem, String kind, String classOrMember, String domain,
            String status, String evidence) { }
}
