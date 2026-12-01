import java.io.IOException;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Axis 6: TileTicks schema presence, 1.2.5 saves negative TileTicks.t delay detection (SV-05),
 * and cross-PIN consistency (-XX:hashCode=2, hazard declarations, official JAR hashes, JDK pins).
 */
final class CrossCheckTileTicks {
    private static final String AXIS = "tileticks";
    private static final Pattern TILETICK_T = Pattern.compile(
            "Level\\.TileTicks\\[\\d+\\]\\.t TAG_Int (-?\\d+) -> (-?\\d+)");

    private CrossCheckTileTicks() {
    }

    static List<CrossCheckModel.CheckResult> run(Path root) throws IOException {
        List<CrossCheckModel.CheckResult> results = new ArrayList<>();
        results.add(checkChunkSchemaTileTicksPresence(root));
        results.add(check125SavesRoundtripTileTicks(root));
        results.addAll(checkPinConsistencyAcrossDomains(root));
        results.add(new CrossCheckModel.CheckResult(
                "tileticks.125.wire-vs-lockstep-vs-saves-gap", AXIS,
                "wire vs server-simulation vs saves (1.2.5)",
                "tools/harness/wire/evidence/1.2.5/session.trace; "
                        + "evidence/1.2.5/vanilla/server-simulation/*.sha256; "
                        + "evidence/1.2.5/vanilla/saves/*.digest",
                CrossCheckModel.Status.HASH_ONLY_GAP,
                "wire transcripts do not carry server-side Level.TileTicks, 1.2.5 lockstep commits only "
                        + "whole-trace SHA-256 digests (no pending= lines), saves digests hash chunks without "
                        + "listing TileTicks entries, and each oracle runs a distinct 1.2.5 scenario"));
        return results;
    }

    static CrossCheckModel.CheckResult checkChunkSchemaTileTicksPresence(Path root) throws IOException {
        Map<String, String> b173 = CrossCheckNbt.parseSchema(
                root.resolve("tools/harness/saves/evidence/schemas/chunk.schema"));
        Map<String, String> v125 = CrossCheckNbt.parseSchema(
                root.resolve("evidence/1.2.5/vanilla/saves/schemas/chunk.schema"));
        List<String> issues = new ArrayList<>();
        if (b173.containsKey("Level.TileTicks")) {
            issues.add("b1.7.3 McRegion chunk.schema unexpectedly contains Level.TileTicks");
        }
        Map<String, String> expected125 = Map.of(
                "Level.TileTicks", "TAG_List<TAG_Compound>",
                "Level.TileTicks[].i", "TAG_Int",
                "Level.TileTicks[].t", "TAG_Int",
                "Level.TileTicks[].x", "TAG_Int",
                "Level.TileTicks[].y", "TAG_Int",
                "Level.TileTicks[].z", "TAG_Int");
        for (Map.Entry<String, String> e : expected125.entrySet()) {
            if (!e.getValue().equals(v125.get(e.getKey()))) {
                issues.add("1.2.5 chunk.schema " + e.getKey() + " expected " + e.getValue()
                        + ", got " + v125.get(e.getKey()));
            }
        }
        return new CrossCheckModel.CheckResult("tileticks.chunk-schema-era-contract", AXIS,
                "saves b1.7.3 vs saves 1.2.5 chunk schemas",
                "saves/evidence/schemas/chunk.schema; 1.2.5/vanilla/saves/schemas/chunk.schema",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? "b1.7.3 omits Level.TileTicks; 1.2.5 Anvil defines TileTicks[].{i,t,x,y,z} TAG_Int"
                        : String.join("; ", issues));
    }

    static CrossCheckModel.CheckResult check125SavesRoundtripTileTicks(Path root) throws IOException {
        Path diffSaveAll = wholeDiff(root, "roundtrip-diff.txt");
        Path diffStop = wholeDiff(root, "roundtrip-diff-stop.txt");
        if (diffSaveAll == null || diffStop == null) {
            return new CrossCheckModel.CheckResult("sv05-saves-125-negative-tiletick-delay", AXIS,
                    "saves 1.2.5 roundtrip-diff vs vanilla non-negative TileTicks.t",
                    "evidence/1.2.5/vanilla/saves/{roundtrip-diff.txt,roundtrip-diff-stop.txt}",
                    CrossCheckModel.Status.HASH_ONLY_GAP,
                    "the committed diffs are summaries and the whole diffs are not under "
                            + "local/evidence/1.2.5/vanilla/saves/");
        }
        List<String> issues = new ArrayList<>();
        int[] saveAllStats = scanTileTickDiffs(diffSaveAll);
        int[] stopStats = scanTileTickDiffs(diffStop);
        if (saveAllStats[0] > 0 || stopStats[0] > 0) {
            issues.add("SV-05: negative Level.TileTicks[].t values in frozen 1.2.5 saves roundtrip diffs "
                    + "(save-all=" + saveAllStats[0] + " neg entries across " + saveAllStats[1] + " chunks, "
                    + "stop=" + stopStats[0] + " neg entries across " + stopStats[1] + " chunks; "
                    + "min t=" + Math.min(saveAllStats[2], stopStats[2]) + " from unshifted setWorldTime(18000))");
        }
        return new CrossCheckModel.CheckResult("sv05-saves-125-negative-tiletick-delay", AXIS,
                "saves 1.2.5 roundtrip-diff vs vanilla non-negative TileTicks.t",
                "evidence/1.2.5/vanilla/saves/{roundtrip-diff.txt,roundtrip-diff-stop.txt}",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? "all Level.TileTicks[].t entries in 1.2.5 saves roundtrip diffs are non-negative"
                        : String.join("; ", issues));
    }

    /**
     * The 1.2.5 round-trip diff to scan: the committed file, or, when it is a summary
     * (saves-roundtrip-diff-summary 1), the whole diff kept under local/; null when that is absent.
     */
    private static Path wholeDiff(Path root, String name) throws IOException {
        Path committed = root.resolve("evidence/1.2.5/vanilla/saves/" + name);
        List<String> lines = CrossCheckModel.readLines(committed);
        if (lines.isEmpty() || !lines.get(0).equals("saves-roundtrip-diff-summary 1")) {
            return committed;
        }
        Path whole = root.resolve("local/evidence/1.2.5/vanilla/saves/" + name);
        return Files.isRegularFile(whole) ? whole : null;
    }

    static List<CrossCheckModel.CheckResult> checkPinConsistencyAcrossDomains(Path root) throws IOException {
        Properties manifest = StrictProperties.load(root.resolve("evidence/manifest.properties"));
        Map<String, Properties> pins = new LinkedHashMap<>();
        for (String key : new TreeSet<>(manifest.stringPropertyNames())) {
            if (!key.endsWith(".pin")) {
                continue;
            }
            String pinPath = manifest.getProperty(key).trim();
            pins.put(pinPath, StrictProperties.load(root.resolve(pinPath)));
        }
        List<CrossCheckModel.CheckResult> out = new ArrayList<>();
        out.add(checkJarHashParity(pins));
        out.add(check125HashCode2Consistency(pins));
        out.add(check125HazardDeclarations(pins));
        out.add(checkB173JdkPinSplit(pins));
        return out;
    }

    private static CrossCheckModel.CheckResult checkJarHashParity(Map<String, Properties> pins) {
        Map<String, Set<String>> serverHashes = new LinkedHashMap<>();
        Map<String, Set<String>> clientHashes = new LinkedHashMap<>();
        for (Properties pin : pins.values()) {
            String game = pin.getProperty("game", "").trim();
            String srv = pin.getProperty("official.server.sha256", "").trim();
            String cli = pin.getProperty("official.client.sha256", "").trim();
            if (!srv.isEmpty()) {
                serverHashes.computeIfAbsent(game, k -> new LinkedHashSet<>()).add(srv);
            }
            if (!cli.isEmpty()) {
                clientHashes.computeIfAbsent(game, k -> new LinkedHashSet<>()).add(cli);
            }
        }
        List<String> issues = new ArrayList<>();
        for (Map.Entry<String, Set<String>> e : serverHashes.entrySet()) {
            if (e.getValue().size() != 1) {
                issues.add(e.getKey() + " PINs disagree on official.server.sha256: " + e.getValue());
            }
        }
        for (Map.Entry<String, Set<String>> e : clientHashes.entrySet()) {
            if (e.getValue().size() != 1) {
                issues.add(e.getKey() + " PINs disagree on official.client.sha256: " + e.getValue());
            }
        }
        return new CrossCheckModel.CheckResult("tileticks.pins.official-jar-sha256-parity", AXIS,
                "all evidence PINs (b1.7.3 & 1.2.5)",
                "evidence/manifest.properties; evidence/*/*/*/PIN",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? pins.size() + " PINs agree on exact official server/client JAR SHA-256 per game"
                        : String.join("; ", issues));
    }

    private static CrossCheckModel.CheckResult check125HashCode2Consistency(Map<String, Properties> pins) {
        List<String> withFlag = new ArrayList<>();
        List<String> withoutFlag = new ArrayList<>();
        for (Map.Entry<String, Properties> e : pins.entrySet()) {
            Properties pin = e.getValue();
            if (!"1.2.5".equals(pin.getProperty("game", "").trim())) {
                continue;
            }
            String domain = pin.getProperty("domain", "").trim();
            if ("worldgen".equals(domain)) {
                continue;
            }
            String opts = pin.getProperty("jvm.options", "");
            if (opts.contains("-XX:hashCode=2")) {
                withFlag.add(e.getKey());
            } else {
                withoutFlag.add(e.getKey());
            }
        }
        List<String> issues = new ArrayList<>();
        if (!withFlag.isEmpty() && !withoutFlag.isEmpty()) {
            issues.add("C5: 1.2.5 server/saves PINs pin -XX:hashCode=2 (" + withFlag.size()
                    + " PINs) for scheduledTickSet tree-bin ties, but omitted in " + withoutFlag);
        }
        return new CrossCheckModel.CheckResult("c5-wire-125-missing-hashcode2", AXIS,
                "1.2.5 wire PIN vs server-simulation & saves PINs",
                "evidence/1.2.5/*/PIN",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? "all 1.2.5 server/saves/wire PINs align on -XX:hashCode=2"
                        : String.join("; ", issues));
    }

    private static CrossCheckModel.CheckResult check125HazardDeclarations(Map<String, Properties> pins) {
        Properties wirePin = pins.get("evidence/1.2.5/vanilla/wire/PIN");
        Properties savesPin = pins.get("evidence/1.2.5/vanilla/saves/PIN");
        Properties worldgenPin = pins.get("evidence/1.2.5/vanilla/worldgen/PIN");
        int wireHazards = countHazards(wirePin);
        int savesHazards = countHazards(savesPin);
        int worldgenHazards = countHazards(worldgenPin);
        List<String> issues = new ArrayList<>();
        if (wireHazards > 0 && (savesHazards == 0 || worldgenHazards == 0)) {
            issues.add("SV-15/TR-06: 1.2.5 wire PIN declares " + wireHazards
                    + " hazards (ChunkCoordIntPair comparable, snooper noop), while 1.2.5 saves PIN has "
                    + savesHazards + " and worldgen PIN has " + worldgenHazards);
        }
        return new CrossCheckModel.CheckResult("sv15-tr06-125-undeclared-hazards", AXIS,
                "1.2.5 wire PIN vs saves & worldgen PINs",
                "evidence/1.2.5/vanilla/{wire,saves,worldgen}/PIN",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? "all 1.2.5 vanilla PINs declare their JVM rewrite hazards"
                        : String.join("; ", issues));
    }

    private static CrossCheckModel.CheckResult checkB173JdkPinSplit(Map<String, Properties> pins) {
        Map<String, List<String>> byJdk = new LinkedHashMap<>();
        for (Map.Entry<String, Properties> e : pins.entrySet()) {
            if (!"b1.7.3".equals(e.getValue().getProperty("game", "").trim())) {
                continue;
            }
            String jdk = e.getValue().getProperty("jdk", "").trim();
            byJdk.computeIfAbsent(jdk, k -> new ArrayList<>()).add(e.getKey());
        }
        List<String> issues = new ArrayList<>();
        if (byJdk.size() > 1) {
            List<String> parts = new ArrayList<>();
            for (Map.Entry<String, List<String>> e : byJdk.entrySet()) {
                parts.add(e.getKey() + "=" + e.getValue().size());
            }
            issues.add("X-01: b1.7.3 PINs split across multiple JDK builds (" + String.join(", ", parts) + ")");
        }
        return new CrossCheckModel.CheckResult("x01-b173-jdk-patch-split", AXIS,
                "b1.7.3 evidence PINs across domains",
                "evidence/b1.7.3/*/*/PIN",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? "all b1.7.3 PINs declare one uniform JDK build"
                        : String.join("; ", issues));
    }

    private static int[] scanTileTickDiffs(Path diffFile) throws IOException {
        int negEntries = 0;
        int minVal = 0;
        Set<String> chunksWithTileTicks = new LinkedHashSet<>();
        String currentChunk = null;
        for (String line : CrossCheckModel.readLines(diffFile)) {
            String trimmed = line.trim();
            if (trimmed.startsWith("chunk-diff ")) {
                currentChunk = trimmed;
            } else if (trimmed.contains("Level.TileTicks[")) {
                if (currentChunk != null) {
                    chunksWithTileTicks.add(currentChunk);
                }
                Matcher m = TILETICK_T.matcher(trimmed);
                if (m.find()) {
                    int before = Integer.parseInt(m.group(1));
                    int after = Integer.parseInt(m.group(2));
                    if (before < 0) {
                        negEntries++;
                        minVal = Math.min(minVal, before);
                    }
                    if (after < 0) {
                        negEntries++;
                        minVal = Math.min(minVal, after);
                    }
                }
            }
        }
        return new int[] {negEntries, chunksWithTileTicks.size(), minVal};
    }

    private static int countHazards(Properties pin) {
        if (pin == null) {
            return 0;
        }
        int count = 0;
        for (String key : pin.stringPropertyNames()) {
            if (key.startsWith("hazard.") && !key.endsWith(".reason")) {
                count++;
            }
        }
        return count;
    }
}
