import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Self-test of {@code <entry>.evidence.legacy-prefix} on real evidence: the b1.7.3 worldgen and wire
 * entries of this repository are copied into a temp tree at their old paths, sealed there and moved;
 * nothing in the tree moves.
 */
public final class EvidencePinLegacyTest {
    private EvidencePinLegacyTest() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        testLegacyPrefixKeepsRealHashes();
        testLegacyPrefixFailsClosed();
        System.out.println("  evidence legacy-prefix self-test: passed");
    }

    /** Real PINs: moved byte for byte under a mapping, their hashes stay; a seal drops the mapping. */
    private static void testLegacyPrefixKeepsRealHashes() throws Exception {
        Path root = Files.createTempDirectory("worldline-pin-legacy-");
        try {
            Map<String, String> sealed = copyRealEntries(root);
            EvidencePin.verify(root);
            relocate(root, "vanilla/worldgen", Map.of("tools/harness/terrain/evidence/",
                    "evidence/b1.7.3/vanilla/worldgen/"), true);
            relocate(root, "vanilla/wire", WIRE_MOVES, true);
            EvidencePin.verify(root);
            Properties manifest = EvidencePin.load(root.resolve(EvidencePin.MANIFEST));
            for (Map.Entry<String, String> entry : sealed.entrySet()) {
                String key = entry.getKey();
                String files = manifest.getProperty(key + ".evidence");
                String legacy = manifest.getProperty(key + LegacyPrefix.KEY);
                require(!files.contains("tools/harness/") && legacy != null, key + " was not relocated");
                require(entry.getValue().equals(EvidencePin.evidenceHash(root, EvidencePin.list(manifest,
                        key + ".evidence"), LegacyPrefix.parse(manifest, key))), key + " hash moved");
                require(entry.getValue().equals(VerifyReceipt.evidenceHash(root, files, legacy)),
                        key + " receipt hash disagrees with EvidencePin under a legacy-prefix");
            }
            VerifyReceipt.write(root, "vanilla/wire", "verify", "passed", Map.of());
            onPinnedJdk(root, "evidence/b1.7.3/vanilla/wire/"); // this test runs no game
            EvidencePin.verify(root); // the receipt of a mapped entry carries the sealed hash
            EvidencePin.seal(root, "vanilla/worldgen");
            Properties resealed = EvidencePin.load(root.resolve(EvidencePin.MANIFEST));
            require(!resealed.containsKey("vanilla/worldgen" + LegacyPrefix.KEY),
                    "a seal must drop the legacy-prefix of its entry");
            require(resealed.containsKey("vanilla/wire" + LegacyPrefix.KEY),
                    "a seal must keep the legacy-prefix of other entries");
            String real = EvidencePin.load(root.resolve("evidence/b1.7.3/vanilla/worldgen/PIN"))
                    .getProperty("evidence.sha256");
            require(!real.equals(sealed.get("vanilla/worldgen")), "a reseal must hash the real paths");
            EvidencePin.verify(root);
        } finally {
            SafeTreeDelete.delete(root);
        }
    }

    /** Unmapped moves, wrong prefixes, stale and colliding mappings all fail verify. */
    private static void testLegacyPrefixFailsClosed() throws Exception {
        Path root = Files.createTempDirectory("worldline-pin-legacy-bad-");
        try {
            copyRealEntries(root);
            relocate(root, "vanilla/worldgen", Map.of("tools/harness/terrain/evidence/",
                    "evidence/b1.7.3/vanilla/worldgen/"), false);
            verifyFails(root, "vanilla/worldgen evidence drifted from its PIN");
            String key = "vanilla/worldgen" + LegacyPrefix.KEY;
            String good = "evidence/b1.7.3/vanilla/worldgen/|tools/harness/terrain/evidence/";
            setKey(root, key, "evidence/b1.7.3/vanilla/worldgen/|tools/harness/worldgen/evidence/");
            verifyFails(root, "vanilla/worldgen evidence drifted from its PIN");
            setKey(root, key, good + ",evidence/b1.7.3/vanilla/saves/|tools/harness/saves/evidence/");
            verifyFails(root, "stale legacy-prefix: no listed evidence file lives under "
                    + "evidence/b1.7.3/vanilla/saves/");
            setKey(root, key, good);
            EvidencePin.verify(root);
            setKey(root, "vanilla/saves" + LegacyPrefix.KEY, good);
            verifyFails(root, "names no manifest entry");
            setKey(root, "vanilla/saves" + LegacyPrefix.KEY, null);
            for (String bad : List.of("evidence/b1.7.3/vanilla/worldgen/", "evidence/b1.7.3/vanilla/worldgen|x/",
                    "evidence/b1.7.3/vanilla/worldgen/|evidence/b1.7.3/vanilla/worldgen/",
                    "evidence/b1.7.3/vanilla/worldgen/|../outside/")) {
                setKey(root, key, bad);
                verifyFails(root, LegacyPrefix.KEY);
            }
            setKey(root, key, good);
            Properties manifest = EvidencePin.load(root.resolve(EvidencePin.MANIFEST));
            String moved = manifest.getProperty("vanilla/worldgen.evidence").split(",")[0];
            String old = "tools/harness/terrain/evidence/" + moved.substring(moved.lastIndexOf('/') + 1);
            Files.copy(root.resolve(moved), root.resolve(old));
            setKey(root, "vanilla/worldgen.evidence", manifest.getProperty("vanilla/worldgen.evidence") + "," + old);
            verifyFails(root, "two evidence files are hashed as " + old);
        } finally {
            SafeTreeDelete.delete(root);
        }
    }

    private static final Map<String, String> WIRE_MOVES = wireMoves();
    private static final Map<String, String> TERRAIN_MOVES =
            Map.of("tools/harness/terrain/evidence/", "evidence/b1.7.3/vanilla/worldgen/");

    /** Gives the verify receipt the game JDK of the PIN beside it. */
    private static void onPinnedJdk(Path root, String directory) throws Exception {
        String jdk = EvidencePin.load(root.resolve(directory + "PIN")).getProperty("jdk").replace("temurin-", "");
        Path receipt = root.resolve(directory + "receipts/verify.properties");
        List<String> lines = new ArrayList<>(Files.readAllLines(receipt, StandardCharsets.UTF_8));
        lines.replaceAll(line -> line.startsWith("game.jdk=") ? "game.jdk=" + jdk : line);
        Files.writeString(receipt, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    }

    private static Map<String, String> wireMoves() {
        Map<String, String> moves = new LinkedHashMap<>(); // the longer prefix first
        moves.put("tools/harness/wire/evidence/b1.7.3-multi/", "evidence/b1.7.3/vanilla/wire/multi/");
        moves.put("tools/harness/wire/evidence/", "evidence/b1.7.3/vanilla/wire/");
        return moves;
    }

    /**
     * Copies the b1.7.3 worldgen and wire entries of this repository (manifest keys, PIN, evidence)
     * into {@code root} at their old paths and seals them there; returns the sealed hashes.
     */
    private static Map<String, String> copyRealEntries(Path root) throws Exception {
        Path repo = Path.of("").toAbsolutePath().normalize();
        Properties real = EvidencePin.load(repo.resolve(EvidencePin.MANIFEST));
        List<String> lines = new ArrayList<>(List.of("schema=2", "games=b1.7.3", "game=b1.7.3",
                "entries=vanilla/worldgen,vanilla/wire"));
        Map<String, String> sealed = new LinkedHashMap<>();
        for (String side : List.of("server", "client"))
            copy(repo, root, "games/b1.7.3/artifacts/minecraft-b1.7.3-" + side + ".properties");
        copy(repo, root, GameJdk.FILE);
        for (String key : List.of("vanilla/worldgen", "vanilla/wire")) {
            for (String field : List.of("title", "pin", "producers", "qualify"))
                lines.add(key + "." + field + "=" + real.getProperty(key + "." + field).trim());
            String pin = real.getProperty(key + ".pin").trim();
            copy(repo, root, pin);
            Map<String, String> old = new LinkedHashMap<>(); // new prefix to old
            (key.endsWith("wire") ? WIRE_MOVES : TERRAIN_MOVES).forEach((from, to) -> old.put(to, from));
            List<String> sealedPaths = new ArrayList<>();
            for (String file : EvidencePin.list(real, key + ".evidence")) {
                String prefix = LegacyPrefix.longest(old.keySet(), file);
                String spelled = prefix == null ? file : old.get(prefix) + file.substring(prefix.length());
                Path target = root.resolve(spelled);
                Files.createDirectories(target.getParent());
                Files.copy(repo.resolve(file), target);
                sealedPaths.add(spelled);
            }
            lines.add(key + ".evidence=" + String.join(",", sealedPaths));
        }
        EvidencePinTest.write(root, EvidencePin.MANIFEST, String.join("\n", lines) + "\n");
        for (String key : List.of("vanilla/worldgen", "vanilla/wire")) {
            EvidencePin.seal(root, key);
            sealed.put(key, EvidencePin.load(root.resolve(real.getProperty(key + ".pin").trim()))
                    .getProperty("evidence.sha256"));
        }
        return sealed;
    }

    /** Moves an entry's files from each old prefix to its new one; {@code map} adds the legacy-prefix. */
    private static void relocate(Path root, String key, Map<String, String> moves, boolean map) throws Exception {
        Properties manifest = EvidencePin.load(root.resolve(EvidencePin.MANIFEST));
        List<String> files = new ArrayList<>(), pairs = new ArrayList<>();
        for (String file : EvidencePin.list(manifest, key + ".evidence")) {
            String target = file;
            for (Map.Entry<String, String> move : moves.entrySet())
                if (file.startsWith(move.getKey())) {
                    target = move.getValue() + file.substring(move.getKey().length());
                    String pair = move.getValue() + "|" + move.getKey();
                    if (!pairs.contains(pair)) pairs.add(pair);
                    break;
                }
            if (!target.equals(file)) {
                Files.createDirectories(root.resolve(target).getParent());
                Files.move(root.resolve(file), root.resolve(target));
            }
            files.add(target);
        }
        setKey(root, key + ".evidence", String.join(",", files));
        if (map) setKey(root, key + LegacyPrefix.KEY, String.join(",", pairs));
    }

    /** Sets (or with {@code null} removes) one single-line key of the fixture manifest. */
    private static void setKey(Path root, String key, String value) throws Exception {
        Path path = root.resolve(EvidencePin.MANIFEST);
        List<String> lines = new ArrayList<>(Files.readAllLines(path, StandardCharsets.UTF_8));
        lines.removeIf(line -> line.startsWith(key + "="));
        if (value != null) lines.add(key + "=" + value);
        Files.writeString(path, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    }

    private static void copy(Path from, Path to, String relative) throws Exception {
        Path target = to.resolve(relative);
        Files.createDirectories(target.getParent());
        Files.copy(from.resolve(relative), target);
    }

    private static void verifyFails(Path root, String fragment) throws Exception {
        EvidencePinTest.expectFail(() -> EvidencePin.verify(root), fragment);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
