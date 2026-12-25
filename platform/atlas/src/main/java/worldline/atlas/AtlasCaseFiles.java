package worldline.atlas;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/** Reads the frozen files of one evidence entry into cases: a name, a hash and a description each. */
final class AtlasCaseFiles {
    private static final int DESCRIPTION = 240;

    private AtlasCaseFiles() {}

    static List<Case> read(Path root, Properties manifest, String game, String entry, String key)
            throws IOException {
        int slash = entry.indexOf('/');
        Case origin = new Case(game, entry.substring(0, slash), entry.substring(slash + 1));
        List<String> names = list(manifest.getProperty(key + ".cases"));
        if (!names.isEmpty()) return scripted(root, manifest, origin, key, names);
        if ("protocol".equals(origin.domain)) return suite(root, origin);
        if ("saves".equals(origin.domain)) return saves(root, origin);
        if ("realtime".equals(origin.domain)) return bands(root, origin);
        if ("worldgen".equals(origin.domain) || "wire".equals(origin.domain))
            return digests(root, origin, list(manifest.getProperty(key + ".evidence")));
        throw new IllegalArgumentException("evidence entry without a reader " + key);
    }

    private static List<Case> scripted(Path root, Properties manifest, Case origin, String key,
            List<String> names) throws IOException {
        Path traces = root.resolve(origin.folder()).resolve("traces.sha256");
        Map<String, String> hashes = Files.isRegularFile(traces) ? hashes(traces)
                : new LinkedHashMap<String, String>();
        String vanilla = AtlasSchema.SCOPE.equals(origin.game) ? "" : origin.game + "/";
        vanilla += "vanilla/" + origin.domain + ".case.";
        List<Case> cases = new ArrayList<Case>();
        for (String name : names) {
            String base = manifest.getProperty(key + ".case." + name, origin.folder() + "/" + name).trim();
            Path own = root.resolve(base + ".sha256");
            boolean single = Files.isRegularFile(own);
            String hash = single ? lines(own).get(0).trim().split("\\s+")[0] : hashes.get(name);
            String source = single ? base + ".sha256" : origin.folder() + "/traces.sha256";
            Path script = root.resolve(base + ".script");
            if (!Files.isRegularFile(script))
                script = root.resolve(manifest.getProperty(vanilla + name, base).trim() + ".script");
            String text = Files.isRegularFile(script) ? comment(script) : "";
            cases.add(origin.with(name, hash, source, text));
        }
        return cases;
    }

    private static List<Case> suite(Path root, Case origin) throws IOException {
        String source = origin.folder() + "/suite.tsv";
        List<Case> cases = new ArrayList<Case>();
        for (AtlasTable.Row row : AtlasTable.read(root.resolve(source)))
            cases.add(origin.with(row.get("scenario"), row.get("signature"), source,
                    row.get("pillar") + ": " + row.get("signal")));
        return cases;
    }

    private static List<Case> saves(Path root, Case origin) throws IOException {
        String source = origin.folder() + "/index.txt";
        List<Case> cases = new ArrayList<Case>();
        for (String line : lines(root.resolve(source))) {
            if (!line.startsWith("case ")) continue;
            String[] parts = line.split(" ");
            String hash = parts[parts.length - 1];
            cases.add(origin.with(parts[1], hash.substring(hash.indexOf('=') + 1), source,
                    parts[1].replace('-', ' ') + ", " + parts[2].replace('=', ' ')));
        }
        return cases;
    }

    private static List<Case> bands(Path root, Case origin) throws IOException {
        String source = origin.folder() + "/bands.txt";
        String hash = AtlasHashes.sha256(Files.readAllBytes(root.resolve(source)));
        List<Case> cases = new ArrayList<Case>();
        cases.add(origin.with("bands", hash, source, "Wall-clock tolerance bands of the official game"));
        return cases;
    }

    /** Worldgen files hold one seed and dimension per line; each wire file holds one session. */
    private static List<Case> digests(Path root, Case origin, List<String> files) throws IOException {
        List<Case> cases = new ArrayList<Case>();
        for (String file : files) {
            if (!file.endsWith(".sha256")) continue;
            String stem = file.substring(origin.folder().length() + 1, file.length() - ".sha256".length());
            for (String line : lines(root.resolve(file))) {
                if (line.trim().isEmpty() || line.startsWith("#")) continue;
                String[] parts = line.trim().split("\\s+");
                boolean seeded = "worldgen".equals(origin.domain);
                String name = seeded ? stem + "/" + parts[0] + "/dimension" + parts[1] : stem;
                String text = seeded ? "Generated terrain of " + parts[0] + ", dimension " + parts[1]
                        : "Recorded network session " + stem.replace('/', ' ');
                cases.add(origin.with(name, parts[seeded ? 2 : 0], file, text));
            }
        }
        return cases;
    }

    private static Map<String, String> hashes(Path file) throws IOException {
        Map<String, String> hashes = new LinkedHashMap<String, String>();
        for (String line : lines(file)) {
            if (line.trim().isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.trim().split("\\s+");
            hashes.put(parts[0], parts[1]);
        }
        return hashes;
    }

    /** The comment a script opens with, without the lines that hold options such as "clientstep: ...". */
    static String comment(Path script) throws IOException {
        StringBuilder text = new StringBuilder();
        for (String line : lines(script)) {
            if (line.startsWith("#")) {
                String value = line.substring(1).trim();
                if (!value.matches("[a-z]+: [a-z-]+")) text.append(value).append(' ');
            } else if (text.length() > 0) break;
        }
        return text(text.toString(), DESCRIPTION);
    }

    /** One line without the characters a record subject cannot hold, cut between words. */
    static String text(String value, int limit) {
        String line = value.replace('=', ':').replaceAll("\\s+", " ").trim();
        if (line.length() <= limit) return line;
        int end = line.lastIndexOf(' ', limit);
        return line.substring(0, end < 1 ? limit : end) + "...";
    }

    static List<String> list(String value) {
        List<String> items = new ArrayList<String>();
        if (value != null) for (String item : value.split(",")) {
            if (!item.trim().isEmpty()) items.add(item.trim());
        }
        return items;
    }

    static Properties properties(Path path) throws IOException {
        Properties fields = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { fields.load(reader); }
        return fields;
    }

    private static List<String> lines(Path path) throws IOException {
        return Files.readAllLines(path, StandardCharsets.UTF_8);
    }

    static final class Case {
        final String game, variant, domain, name, signature, source, description;

        Case(String game, String variant, String domain) { this(game, variant, domain, "", "", "", ""); }

        private Case(String game, String variant, String domain, String name, String signature,
                String source, String description) {
            this.game = game; this.variant = variant; this.domain = domain; this.name = name;
            this.signature = signature; this.source = source; this.description = description;
        }

        Case with(String name, String signature, String source, String description) {
            if (!AtlasSchema.shaToken(signature))
                throw new IllegalArgumentException("case without a frozen hash " + folder() + " " + name);
            String text = description.isEmpty() ? name.replace('-', ' ') : description;
            return new Case(game, variant, domain, name, signature, source, text(text, DESCRIPTION));
        }

        String folder() { return "evidence/" + game + "/" + variant + "/" + domain; }
    }
}
