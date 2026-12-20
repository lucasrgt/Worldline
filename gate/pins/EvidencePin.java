import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;

/**
 * One PIN per (game, variant, domain), bound to the content hash of its evidence and to the
 * official JARs of its game version.
 *
 * <p>{@code evidence/manifest.properties} lists each {@code <variant>/<domain>} (default game)
 * or {@code <game>/<variant>/<domain>} entry with its PIN and evidence files. A PIN's
 * {@code evidence.sha256} is the SHA-256 of the sorted {@code path\tsha256\n} lines of those
 * files. {@code verify} recomputes every hash; {@code seal [GAME/]VARIANT/DOMAIN} rewrites the
 * hash after a reviewed evidence change.
 *
 * <p>An optional {@code <entry>.evidence.legacy-prefix} ({@link LegacyPrefix}) keeps a hash after a
 * byte-for-byte move by hashing moved files under their old paths; a seal hashes the real paths.
 *
 * <p>A PIN's {@code jdk} names the game JDK of its evidence ({@link GameJdk}); every receipt beside it must
 * have run on that JDK, and a seal takes it from the receipts of the sealed evidence.
 */
final class EvidencePin {
    static final String MANIFEST = "evidence/manifest.properties";
    static final List<String> REQUIRED = List.of("schema", "game", "variant", "domain",
            "official.server.sha256", "official.client.sha256", "mapped.twin", "jdk",
            "evidence.sha256", "inputs", "twins", "divergence", "qualified.commit");
    private static final String HEX = "[0-9a-f]{64}";
    private static final String GAME_ID = "[a-z0-9]+(?:\\.[a-z0-9]+)*";
    private static final String VARIANT_ID = "[a-z0-9+.-]+";
    private static final String DOMAIN_ID = "[a-z-]+";

    private EvidencePin() { }

    public static void main(String[] arguments) throws Exception {
        Path root = Path.of("").toAbsolutePath().normalize();
        if (arguments.length == 0 || arguments.length == 1 && arguments[0].equals("verify")) {
            verify(root);
        } else if (arguments.length == 2 && arguments[0].equals("seal")) {
            seal(root, arguments[1]);
        } else {
            throw new IllegalArgumentException("usage: EvidencePin [verify|seal [GAME/]VARIANT/DOMAIN]");
        }
    }

    static void verify(Path root) throws Exception {
        Properties manifest = load(root.resolve(MANIFEST));
        String schema = value(manifest, "schema");
        require("1".equals(schema) || "2".equals(schema), MANIFEST + " schema must be 1 or 2");
        String defaultGame = value(manifest, "game");
        List<String> games = "2".equals(schema) ? list(manifest, "games") : List.of(defaultGame);
        require(!games.isEmpty(), MANIFEST + " lists no games");
        require(games.contains(defaultGame), MANIFEST + " games must include default game " + defaultGame);
        Map<String, GameArtifacts> artifacts = new LinkedHashMap<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String game : games) {
            require(game.matches(GAME_ID), "invalid game version id: " + game);
            require(!artifacts.containsKey(game), "duplicate game in " + MANIFEST + ": " + game);
            artifacts.put(game, loadGameArtifacts(root, game));
            counts.put(game, 0);
        }
        List<EntryRef> entries = collectEntries(manifest, defaultGame, games);
        require(!entries.isEmpty(), MANIFEST + " lists no entries");
        GameJdk jdk = GameJdk.load(root);
        LegacyPrefix.requireEntries(manifest, entries.stream().map(EntryRef::keyPrefix).toList());
        for (EntryRef entry : entries) {
            verifyEntry(root, manifest, entry, artifacts.get(entry.game), jdk);
            counts.put(entry.game, counts.get(entry.game) + 1);
        }
        System.out.println("  evidence pins: " + formatSummary(entries.size(), counts));
        System.out.println("  evidence game JDK: " + jdk.summary());
    }

    private static void verifyEntry(Path root, Properties manifest, EntryRef entry,
            GameArtifacts expected, GameJdk jdk) throws Exception {
        String pinRel = value(manifest, entry.keyPrefix + ".pin");
        String expectedRel = "evidence/" + entry.game + "/" + entry.variant + "/" + entry.domain + "/PIN";
        require(expectedRel.equals(pinRel),
                entry.keyPrefix + ".pin must be " + expectedRel + ", got " + pinRel);
        Path path = root.resolve(pinRel);
        Properties pin = load(path);
        for (String key : REQUIRED) {
            require(!pin.getProperty(key, "").isBlank(), path + " lacks " + key);
        }
        String pinSchema = pin.getProperty("schema");
        require(pinSchema.equals("2") || pinSchema.equals("3"),
                path + " schema must be 2 (vanilla) or 3 (a loader or mod set)");
        require(pinSchema.equals("3") != pin.getProperty("variant").equals("vanilla"),
                path + " uses schema 3 exactly when its variant is not vanilla");
        if (pinSchema.equals("3")) modSet(root, path, pin);
        require(entry.game.equals(pin.getProperty("game"))
                && entry.variant.equals(pin.getProperty("variant"))
                && entry.domain.equals(pin.getProperty("domain")),
                path + " names another game, variant or domain");
        require(expected.serverSha256.equals(pin.getProperty("official.server.sha256")),
                path + " is bound to another official server JAR");
        require(expected.clientSha256.equals(pin.getProperty("official.client.sha256")),
                path + " is bound to another official client JAR");
        require(pin.getProperty("evidence.sha256").matches(HEX),
                path + " evidence.sha256 is malformed");
        require("0".equals(pin.getProperty("divergence")), path + " records divergence");
        require(!list(manifest, entry.keyPrefix + ".producers").isEmpty()
                && !manifest.getProperty(entry.keyPrefix + ".qualify", "").isBlank(),
                entry.keyPrefix + " must declare producers and a qualify command");
        String actual = evidenceHash(root, list(manifest, entry.keyPrefix + ".evidence"),
                LegacyPrefix.parse(manifest, entry.keyPrefix));
        require(actual.equals(pin.getProperty("evidence.sha256")),
                entry.keyPrefix + " evidence drifted from its PIN: " + actual);
        coverage(path, pin);
        jdk.checkPin(path, entry.keyPrefix, pin);
        receipts(path, pin, jdk);
    }

    /** Every receipt beside a PIN (VerifyReceipt) must describe the sealed evidence of that PIN. */
    static void receipts(Path path, Properties pin, GameJdk jdk) throws IOException {
        Path directory = path.resolveSibling("receipts");
        if (!Files.isDirectory(directory)) return;
        try (var files = Files.list(directory)) {
            for (Path file : files.sorted().toList()) {
                require(file.toString().endsWith(".properties"), "not a receipt: " + file);
                Properties receipt = load(file);
                for (String key : List.of("game", "variant", "domain", "evidence.sha256"))
                    require(pin.getProperty(key, "").equals(receipt.getProperty(key)), file + " " + key + "="
                            + receipt.getProperty(key) + " does not match its PIN; rerun the full verify");
                require(List.of("full", "seal").contains(receipt.getProperty("mode")), file + " is no full receipt");
                String game = GameJdk.receiptJdk(receipt);
                require(jdk.sameEvidence(pin.getProperty("jdk"), game), file + " ran on game JDK " + game
                        + ", its PIN names " + pin.getProperty("jdk") + "; reseal it");
            }
        }
    }

    /**
     * Schema 3 binds the exact loader and mod set: {@code loader.N}, {@code library.N} (a runtime
     * library of a Knot launch) and {@code mod.N} are
     * {@code id@sha256} of descriptors under loaders/artifacts and loaders/mods, plus the
     * configuration hash and a claim of {@code loader-neutral} or {@code native-era}.
     */
    static void modSet(Path root, Path path, Properties pin) throws IOException {
        modSetKeys(path, pin);
        for (String kind : List.of("loader", "library", "mod"))
            for (int index = 1; pin.containsKey(kind + "." + index); index++) {
                String[] part = pin.getProperty(kind + "." + index).split("@");
                Path descriptor = root.resolve(kind.equals("mod") ? "loaders/mods" : "loaders/artifacts")
                        .resolve(part[0] + ".properties");
                require(part.length == 2 && Files.isRegularFile(descriptor)
                        && part[1].equals(load(descriptor).getProperty("expected.sha256")),
                        path + " " + kind + "." + index + " is not a pinned descriptor id@sha256");
            }
    }

    /**
     * The schema-3 key rule, shared by this verify and the server-simulation run
     * ({@code ServerLockstepVariant}): {@code claim}, {@code loader.launch}, {@code loader.hooks},
     * {@code loader.1} and {@code mod.config.sha256} are present, the claim is
     * {@code loader-neutral} or {@code native-era}, the launch is {@code jar-mod} or {@code knot}
     * and the configuration hash is a SHA-256. Values are compared trimmed.
     */
    static void modSetKeys(Path path, Properties pin) {
        for (String key : List.of("claim", "loader.launch", "loader.hooks", "loader.1", "mod.config.sha256"))
            require(!pin.getProperty(key, "").isBlank(), path + " lacks " + key);
        require(List.of("loader-neutral", "native-era").contains(pin.getProperty("claim").trim()),
                path + " claim must be loader-neutral or native-era");
        require(List.of("jar-mod", "knot").contains(pin.getProperty("loader.launch").trim()),
                path + " loader.launch must be jar-mod or knot");
        require(pin.getProperty("mod.config.sha256").trim().matches(HEX), path + " mod.config.sha256 is malformed");
    }

    /** Every {@code coverage.X=covered/total} must meet its {@code coverage.floor.X} percentage. */
    static void coverage(Path path, Properties pin) {
        for (String key : pin.stringPropertyNames()) {
            if (!key.startsWith("coverage.floor.")) continue;
            String metric = key.substring("coverage.floor.".length());
            String measured = pin.getProperty("coverage." + metric, "");
            require(measured.matches("\\d+/\\d+"), path + " lacks coverage." + metric);
            String[] parts = measured.split("/");
            double percent = 100.0 * Long.parseLong(parts[0]) / Math.max(1, Long.parseLong(parts[1]));
            require(percent >= Double.parseDouble(pin.getProperty(key)),
                    path + " coverage." + metric + " is below its floor");
        }
    }

    static void seal(Path root, String selector) throws Exception {
        VerifyMode.require(false, "EvidencePin seal");
        Properties manifest = load(root.resolve(MANIFEST));
        String schema = value(manifest, "schema");
        String defaultGame = value(manifest, "game");
        List<String> games = "2".equals(schema) ? list(manifest, "games") : List.of(defaultGame);
        EntryRef match = null;
        for (EntryRef entry : collectEntries(manifest, defaultGame, games)) {
            String qualified = entry.game + "/" + entry.variant + "/" + entry.domain;
            if (entry.keyPrefix.equals(selector) || qualified.equals(selector)) {
                match = entry;
                break;
            }
        }
        require(match != null, "unknown entry " + selector);
        Path path = root.resolve(value(manifest, match.keyPrefix + ".pin"));
        String hash = evidenceHash(root, list(manifest, match.keyPrefix + ".evidence"));
        List<String> lines = new ArrayList<>(Files.readAllLines(path, StandardCharsets.UTF_8));
        lines.replaceAll(line -> line.startsWith("evidence.sha256=") ? "evidence.sha256=" + hash : line);
        Files.writeString(path, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
        System.out.println(match.keyPrefix + " evidence.sha256=" + hash);
        LegacyPrefix.drop(root, match.keyPrefix);
        Path receipts = path.resolveSibling("receipts"); // receipts of the old evidence no longer apply
        GameJdk jdk = GameJdk.load(root);
        String sealed = jdk.seal(path, hash); // the game JDK of the sealed evidence, from its receipts
        if (Files.isDirectory(receipts))
            try (var files = Files.list(receipts)) {
                for (Path file : files.sorted().toList()) {
                    Properties receipt = load(file);
                    if (!hash.equals(receipt.getProperty("evidence.sha256"))
                            || !jdk.sameEvidence(sealed, GameJdk.receiptJdk(receipt))) {
                        Files.delete(file);
                        System.out.println("  dropped the stale receipt " + root.relativize(file));
                    }
                }
            }
        VerifyReceipt.write(root, match.keyPrefix, "seal", "resealed", Map.of());
    }

    /** The hash of {@code files} under their real paths, as a seal and every new PIN write it. */
    static String evidenceHash(Path root, List<String> files) throws Exception {
        return evidenceHash(root, files, Map.of());
    }

    /**
     * The hash of {@code files}, each spelled under its legacy path when a {@code NEW} prefix of
     * {@code legacy} (new prefix to old prefix) matches it. Fails when a pair matches no file or
     * when two files end up under one spelling.
     */
    static String evidenceHash(Path root, List<String> files, Map<String, String> legacy) throws Exception {
        require(!files.isEmpty(), "an entry must list evidence files");
        Map<String, String> sorted = new TreeMap<>();
        Set<String> used = new LinkedHashSet<>();
        for (String file : files) {
            require(!file.contains("..") && !file.startsWith("/"),
                    "evidence path escapes the root: " + file);
            Path path = root.resolve(file);
            require(Files.isRegularFile(path), "evidence file is missing: " + file);
            String spelled = file;
            String prefix = LegacyPrefix.longest(legacy.keySet(), file);
            if (prefix != null) {
                used.add(prefix);
                spelled = legacy.get(prefix) + file.substring(prefix.length());
            }
            require(sorted.put(spelled, sha256(Files.readAllBytes(path))) == null,
                    "two evidence files are hashed as " + spelled);
        }
        for (String prefix : legacy.keySet())
            require(used.contains(prefix), "stale legacy-prefix: no listed evidence file lives under " + prefix);
        StringBuilder listing = new StringBuilder();
        sorted.forEach((file, hash) -> listing.append(file).append('\t').append(hash).append('\n'));
        return sha256(listing.toString().getBytes(StandardCharsets.UTF_8));
    }

    static String sha256(byte[] bytes) throws Exception {
        return HexDigest.sha256Hex(bytes);
    }

    static List<String> list(Properties properties, String key) {
        String raw = properties.getProperty(key, "").trim();
        return raw.isEmpty() ? List.of() : Arrays.stream(raw.split(",")).map(String::trim).toList();
    }

    private static List<EntryRef> collectEntries(Properties manifest, String defaultGame,
            List<String> games) {
        List<EntryRef> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String raw : list(manifest, "entries")) {
            EntryRef ref = parseEntry(raw, defaultGame, games);
            String id = ref.game + "/" + ref.variant + "/" + ref.domain;
            require(seen.add(id), "duplicate manifest entry: " + id);
            out.add(ref);
        }
        for (String game : games) {
            for (String raw : list(manifest, game + ".entries")) {
                String[] parts = raw.split("/", -1);
                require(parts.length == 2 && parts[0].matches(VARIANT_ID) && parts[1].matches(DOMAIN_ID),
                        game + ".entries item is not <variant>/<domain>: " + raw);
                String id = game + "/" + parts[0] + "/" + parts[1];
                require(seen.add(id), "duplicate manifest entry: " + id);
                out.add(new EntryRef(game, parts[0], parts[1], id));
            }
        }
        return out;
    }

    private static EntryRef parseEntry(String raw, String defaultGame, List<String> games) {
        String[] parts = raw.split("/", -1);
        if (parts.length == 2) {
            require(parts[0].matches(VARIANT_ID) && parts[1].matches(DOMAIN_ID),
                    "entry is not <variant>/<domain>: " + raw);
            return new EntryRef(defaultGame, parts[0], parts[1], raw);
        }
        if (parts.length == 3) {
            require(games.contains(parts[0]), "entry names undeclared game " + parts[0] + ": " + raw);
            require(parts[1].matches(VARIANT_ID) && parts[2].matches(DOMAIN_ID),
                    "entry is not <game>/<variant>/<domain>: " + raw);
            return new EntryRef(parts[0], parts[1], parts[2], raw);
        }
        throw new IllegalStateException("malformed manifest entry: " + raw);
    }

    private static GameArtifacts loadGameArtifacts(Path root, String game) throws IOException {
        Properties server = load(root.resolve("games/" + game + "/artifacts/minecraft-" + game
                + "-server.properties"));
        Properties client = load(root.resolve("games/" + game + "/artifacts/minecraft-" + game
                + "-client.properties"));
        String serverSha = server.getProperty("expected.sha256", "").trim();
        String clientSha = client.getProperty("expected.sha256", "").trim();
        require(serverSha.matches(HEX), "invalid server expected.sha256 for game " + game);
        require(clientSha.matches(HEX), "invalid client expected.sha256 for game " + game);
        return new GameArtifacts(serverSha, clientSha);
    }

    private static String formatSummary(int total, Map<String, Integer> counts) {
        if (counts.size() == 1) {
            String only = counts.keySet().iterator().next();
            return total + " " + only + " entries bound to official JARs";
        }
        List<String> parts = new ArrayList<>();
        counts.forEach((game, count) -> parts.add(game + ": " + count));
        return total + " entries across " + counts.size() + " games ("
                + String.join(", ", parts) + ") bound to official JARs";
    }

    private static String value(Properties properties, String key) {
        String raw = properties.getProperty(key, "").trim();
        require(!raw.isEmpty(), MANIFEST + " lacks " + key);
        return raw;
    }

    static Properties load(Path path) throws IOException {
        require(Files.isRegularFile(path), "missing " + path);
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        return properties;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private record GameArtifacts(String serverSha256, String clientSha256) { }
    private record EntryRef(String game, String variant, String domain, String keyPrefix) { }
}
