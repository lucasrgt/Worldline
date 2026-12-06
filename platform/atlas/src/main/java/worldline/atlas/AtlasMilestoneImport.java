package worldline.atlas;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Indexes explicitly scoped smoke evidence, 1.x review pages, and tracked symbols maps. */
final class AtlasMilestoneImport {
    private static final Pattern MILESTONE = Pattern.compile("^m(\\d+)(?:-.*)?$");
    static final String REVIEWS = "gate/quality/behavior/legacy-cycle-reviews.txt";

    private AtlasMilestoneImport() {}

    static List<AtlasRecord> load(Path root) throws IOException {
        if (root == null) throw new NullPointerException("root");
        List<AtlasRecord> records = new ArrayList<AtlasRecord>();
        Path smokes = root.resolve("evidence/b1.7.3/vanilla/protocol/smokes");
        if (!Files.isDirectory(smokes)) throw new IllegalArgumentException("missing smokes");
        Set<String> reviewed = reviews(root);
        try (DirectoryStream<Path> dirs = Files.newDirectoryStream(smokes)) {
            for (Path dir : dirs) {
                if (!Files.isDirectory(dir)) continue;
                Path properties = dir.resolve("smoke.properties");
                if (Files.isRegularFile(properties)) records.add(experiment(root, dir, properties, reviewed));
                Path symbols = dir.resolve("symbols.map");
                if (Files.isRegularFile(symbols)) records.add(symbolsMap(dir, symbols));
            }
        }
        Collections.sort(records, new Comparator<AtlasRecord>() {
            @Override public int compare(AtlasRecord left, AtlasRecord right) {
                return left.id().compareTo(right.id());
            }
        });
        return Collections.unmodifiableList(records);
    }

    private static AtlasRecord experiment(Path root, Path dir, Path properties, Set<String> reviewed)
            throws IOException {
        Properties fields = loadProperties(properties);
        String folder = dir.getFileName().toString();
        String id = fields.getProperty("id", folder).trim();
        if (id.isEmpty()) id = folder;
        if (!folder.equals(id)) throw new IllegalArgumentException("smoke id mismatch " + folder);
        String signature = fields.getProperty("expected.signature", "").trim();
        Path map = dir.resolve("MAP.md");
        String mapText = Files.isRegularFile(map)
                ? new String(Files.readAllBytes(map), StandardCharsets.UTF_8) : "";
        if (!signature.isEmpty() && !mapText.toLowerCase().contains(signature.toLowerCase())) {
            throw new IllegalArgumentException("MAP does not freeze expected.signature " + id);
        }
        List<String> evidence = new ArrayList<String>();
        if (!signature.isEmpty()) {
            evidence.add("expected.signature=" + signature.toLowerCase());
            evidence.add("map-signature-freeze");
        }
        if (!mapText.isEmpty()) evidence.add(AtlasHashes.sha256(mapText));
        if (hasNonclaims(mapText)) evidence.add("map-nonclaims");
        if (evidence.isEmpty()) evidence.add("smoke.properties");
        List<String> refs = new ArrayList<String>();
        addSubsystems(refs, required(fields, "atlas.subsystems", id));
        addRefs(refs, fields.getProperty("atlas.roles", ""), "atlas.role.");
        addRefs(refs, fields.getProperty("atlas.boundaries", ""), "atlas.boundary.");
        String cycle = cyclePath(id, reviewed);
        if (!cycle.isEmpty()) evidence.add(cycle);
        return AtlasRecord.of("atlas.experiment." + id, AtlasKind.EXPERIMENT,
                AtlasStatus.OBSERVATIONAL, artifact(fields, id), AtlasSchema.SCOPE, id, "", 0,
                evidence, refs);
    }

    private static AtlasRecord symbolsMap(Path dir, Path symbols) throws IOException {
        String folder = dir.getFileName().toString();
        String hash = AtlasHashes.sha256(Files.readAllBytes(symbols));
        List<String> evidence = Collections.singletonList(hash);
        List<String> refs = new ArrayList<String>();
        refs.add("atlas.subsystem.mappings");
        refs.add("atlas.subsystem.tick-lifecycle");
        return AtlasRecord.of("atlas.experiment.symbols-map." + folder, AtlasKind.EXPERIMENT,
                AtlasStatus.OBSERVATIONAL, AtlasSchema.CLIENT, AtlasSchema.SCOPE,
                "evidence/b1.7.3/vanilla/protocol/smokes/" + folder + "/symbols.map", "", 0, evidence, refs);
    }

    private static String required(Properties fields, String key, String id) {
        String value = fields.getProperty(key, "").trim();
        if (value.isEmpty()) throw new IllegalArgumentException("missing " + key + " " + id);
        return value;
    }

    private static String artifact(Properties fields, String id) {
        String value = required(fields, "atlas.artifact", id);
        if ("client".equals(value)) return AtlasSchema.CLIENT;
        if ("server".equals(value)) return AtlasSchema.SERVER;
        if ("worldline".equals(value)) return AtlasSchema.WORLDLINE;
        throw new IllegalArgumentException("unknown atlas.artifact " + value + " " + id);
    }

    private static void addSubsystems(List<String> refs, String value) {
        for (String subsystem : tokens(value)) {
            if (!AtlasSubsystems.known(subsystem)) {
                throw new IllegalArgumentException("unknown atlas subsystem " + subsystem);
            }
            refs.add("atlas.subsystem." + subsystem);
        }
    }

    private static void addRefs(List<String> refs, String value, String prefix) {
        for (String token : tokens(value)) refs.add(prefix + token);
    }

    private static List<String> tokens(String value) {
        List<String> tokens = new ArrayList<String>();
        for (String token : value.trim().split("[,\\s]+")) {
            if (!token.isEmpty()) tokens.add(token);
        }
        return tokens;
    }

    private static boolean hasNonclaims(String text) {
        return text.contains("Nonclaims:") || text.contains("Non-claims:")
                || text.toLowerCase().contains("does not claim");
    }

    private static String cyclePath(String id, Set<String> reviewed) {
        Matcher matcher = MILESTONE.matcher(id);
        if (!matcher.matches() || !reviewed.contains(matcher.group(1))) return "";
        return "docs/history/1.x/M" + matcher.group(1) + "_CYCLE.md";
    }

    /** The smoke numbers whose 1.x review page is kept in the docs-history-1.x tag. */
    private static Set<String> reviews(Path root) throws IOException {
        Set<String> numbers = new HashSet<String>();
        Path list = root.resolve(REVIEWS);
        if (!Files.isRegularFile(list)) return numbers;
        for (String line : Files.readAllLines(list, StandardCharsets.UTF_8)) {
            String value = line.trim();
            if (value.isEmpty() || value.startsWith("#")) continue;
            if (!value.matches("\\d+")) throw new IllegalArgumentException("invalid review number " + value);
            numbers.add(value);
        }
        return numbers;
    }

    private static Properties loadProperties(Path path) throws IOException {
        Properties fields = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            fields.load(reader);
        }
        return fields;
    }
}
