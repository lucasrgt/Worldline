import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Axis 1 (part 2): Wire MapChunk inflated payload agreement across single/multi sessions and
 * loader-neutral lockstep trace hash comparisons (Ornithe, ModLoaderMP, StationAPI vs vanilla).
 */
final class CrossCheckVariants {
    private static final Pattern B173_MAPCHUNK = Pattern.compile(
            "0x33 MapChunk pos=\\((-?\\d+),(\\d+),(-?\\d+)\\) size=\\((\\d+),(\\d+),(\\d+)\\)"
                    + " decomp_len=(\\d+) decomp_sha256=([0-9a-f]+)");
    private static final Pattern V125_MAPCHUNK = Pattern.compile(
            "0x33 MapChunk cx=(-?\\d+) cz=(-?\\d+) init=(true|false).*?decomp_sha256=([0-9a-f]+)");

    private CrossCheckVariants() {
    }

    static List<CrossCheckModel.CheckResult> run(Path root) throws IOException {
        List<CrossCheckModel.CheckResult> results = new ArrayList<>();
        results.add(checkWireMapChunkConsistency(root));
        results.addAll(checkLoaderNeutralVariants(root));
        return results;
    }

    static CrossCheckModel.CheckResult checkWireMapChunkConsistency(Path root) throws IOException {
        List<String> issues = new ArrayList<>();
        Path bSinglePath = root.resolve("evidence/b1.7.3/vanilla/wire/session.trace");
        Path bMultiPath = root.resolve("evidence/b1.7.3/vanilla/wire/multi/session.trace");
        Map<String, String> bSingle = parseWireChunks(bSinglePath, "", true);
        Map<String, String> bC1 = parseWireChunks(bMultiPath, "C1:S2C", true);
        Map<String, String> bC2 = parseWireChunks(bMultiPath, "C2:S2C", true);
        if (bC1.size() != 49 || !bC1.equals(bC2)) {
            issues.add("b1.7.3-multi C1 vs C2 MapChunk mismatch (" + bC1.size() + " vs " + bC2.size() + ")");
        }
        int bOuter = compareOuterChunks(bSingle, bC1, "b1.7.3", issues);
        Path vSinglePath = root.resolve("evidence/1.2.5/vanilla/wire/session.trace");
        Path vMultiPath = root.resolve("evidence/1.2.5/vanilla/wire/multi/session.trace");
        Map<String, String> vSingle = parseWireChunks(vSinglePath, "", false);
        Map<String, String> vC1 = parseWireChunks(vMultiPath, "C1:S2C", false);
        Map<String, String> vC2 = parseWireChunks(vMultiPath, "C2:S2C", false);
        int vMultiSame = 0;
        for (String key : vC1.keySet()) {
            if ("0,0".equals(key)) {
                continue;
            }
            if (vC1.get(key).equals(vC2.get(key))) {
                vMultiSame++;
            } else {
                issues.add("1.2.5-multi C1 vs C2 MapChunk differs at " + key);
            }
        }
        int vOuter = compareOuterChunks(vSingle, vC1, "1.2.5", issues);
        return CrossCheckSpawn.result("spawn.wire.mapchunk-inflated-consistency",
                "wire single vs wire multi (b1.7.3 & 1.2.5)",
                "wire/evidence/{session,b1.7.3-multi/session,1.2.5/session,1.2.5-multi/session}.trace",
                issues, "b1.7.3 C1==C2 49/49, outer=" + bOuter + "/40; 1.2.5 C1==C2 non-origin="
                        + vMultiSame + "/48, outer=" + vOuter + "/40");
    }

    static List<CrossCheckModel.CheckResult> checkLoaderNeutralVariants(Path root) throws IOException {
        Map<String, String> vanilla = new LinkedHashMap<>();
        Path lockDir = root.resolve("evidence/b1.7.3/vanilla/server-simulation");
        for (String name : CrossCheckModel.listSortedNames(lockDir, ".sha256")) {
            String stem = name.substring(0, name.length() - ".sha256".length());
            String key = "m1-world".equals(stem) ? "world-only"
                    : "m2-inputs".equals(stem) ? "generated-inputs" : stem;
            vanilla.put(key, CrossCheckModel.readLines(lockDir.resolve(name)).get(0).trim());
        }
        List<CrossCheckModel.CheckResult> out = new ArrayList<>();
        out.add(checkVariantExact(root, "spawn.b173.ornithe-vs-vanilla", "ornithe",
                "evidence/b1.7.3/ornithe/server-simulation/traces.sha256", vanilla, null));
        Map<String, String> vanillaClient = vanillaClient(root, "ornithe");
        out.add(checkClientVariantExact(root, "spawn.b173.ornithe-client-vs-vanilla", "ornithe",
                "evidence/b1.7.3/ornithe/client-simulation/traces.sha256", vanillaClient));
        Set<String> mlmpPure = Set.of("arrow-explosion", "block-physics", "generated-inputs",
                "mushroom-spread", "world-only");
        out.add(checkVariantExact(root, "spawn.b173.modloadermp-nonplayer-vs-vanilla", "modloadermp",
                "evidence/b1.7.3/modloadermp/server-simulation/traces.sha256", vanilla, mlmpPure));
        Map<String, String> sapi = parseTraceHashes(
                root.resolve("evidence/b1.7.3/stationapi/server-simulation/traces.sha256"));
        List<String> sapiIssues = new ArrayList<>();
        for (String pure : List.of("arrow-explosion", "generated-inputs", "mushroom-spread", "world-only")) {
            if (!vanilla.get(pure).equals(sapi.get(pure))) {
                sapiIssues.add("stationapi " + pure + " differs from vanilla");
            }
        }
        if (!vanilla.get("block-physics").equals(sapi.get("block-physics"))) {
            sapiIssues.add("stationapi block-physics (" + sapi.get("block-physics").substring(0, 12)
                    + ") != vanilla (" + vanilla.get("block-physics").substring(0, 12) + ")");
        }
        out.add(CrossCheckSpawn.result("stationapi-block-physics-divergence",
                "server-simulation vanilla vs stationapi (b1.7.3)",
                "lockstep/evidence/block-physics.sha256; stationapi/server-simulation/traces.sha256",
                sapiIssues, "4/4 pure cases and block-physics match vanilla"));
        return out;
    }

    /**
     * The frozen client hashes on the game JDK of the variant: a client trace names the threads of its JVM, so
     * hashes of two Java lines never agree. A variant on JDK 21 is compared with the official client on JDK 21.
     */
    private static Map<String, String> vanillaClient(Path root, String variant) throws IOException {
        Path vanilla = root.resolve("evidence/b1.7.3/vanilla/client-simulation");
        String own = gameJdk(root.resolve("evidence/b1.7.3/" + variant + "/client-simulation/PIN"));
        if (!own.equals(gameJdk(vanilla.resolve("PIN")))) {
            if (!own.equals("21")) throw new IOException("no frozen client hashes on game JDK " + own);
            return parseTraceHashes(vanilla.resolve("jdk21-hashes.txt"));
        }
        Map<String, String> hashes = new LinkedHashMap<>();
        for (String name : CrossCheckModel.listSortedNames(vanilla, ".sha256")) {
            String stem = name.substring(0, name.length() - ".sha256".length());
            hashes.put(stem, CrossCheckModel.readLines(vanilla.resolve(name)).get(0).trim());
        }
        return hashes;
    }

    /** The major version in a PIN's {@code jdk=temurin-VERSION}. */
    private static String gameJdk(Path pin) throws IOException {
        for (String line : CrossCheckModel.readLines(pin)) {
            if (line.startsWith("jdk=temurin-")) {
                return line.substring("jdk=temurin-".length()).split("[.+]")[0];
            }
        }
        throw new IOException("no game JDK in " + pin);
    }

    private static CrossCheckModel.CheckResult checkVariantExact(Path root, String id, String variant,
            String relPath, Map<String, String> vanilla, Set<String> subset) throws IOException {
        Map<String, String> hashes = parseTraceHashes(root.resolve(relPath));
        List<String> issues = new ArrayList<>();
        int checked = 0;
        for (Map.Entry<String, String> entry : hashes.entrySet()) {
            if (subset != null && !subset.contains(entry.getKey())) {
                continue;
            }
            checked++;
            String expected = vanilla.get(entry.getKey());
            if (!entry.getValue().equals(expected)) {
                issues.add(variant + " " + entry.getKey() + " differs from vanilla");
            }
        }
        if (checked == 0) {
            issues.add(variant + " checked zero cases");
        }
        return CrossCheckSpawn.result(id, "server-simulation vanilla vs " + variant + " (b1.7.3)",
                "lockstep/evidence/*.sha256; " + relPath, issues,
                checked + "/" + checked + " frozen trace SHA-256 hashes equal vanilla");
    }

    private static CrossCheckModel.CheckResult checkClientVariantExact(Path root, String id,
            String variant, String relPath, Map<String, String> vanilla) throws IOException {
        Map<String, String> hashes = parseTraceHashes(root.resolve(relPath));
        List<String> issues = new ArrayList<>();
        int checked = 0;
        for (Map.Entry<String, String> entry : hashes.entrySet()) {
            checked++;
            if (!entry.getValue().equals(vanilla.get(entry.getKey()))) {
                issues.add(variant + " client " + entry.getKey() + " differs from vanilla");
            }
        }
        if (checked == 0) {
            issues.add(variant + " client lists no cases in " + relPath);
        }
        // the variant pins its own case list (manifest); vanilla may hold cases added after it
        return CrossCheckSpawn.result(id, "client-simulation vanilla vs " + variant + " (b1.7.3)",
                "clientstep/evidence/*.sha256; " + relPath, issues,
                checked + "/" + checked + " frozen trace SHA-256 hashes equal vanilla");
    }

    private static Map<String, String> parseTraceHashes(Path path) throws IOException {
        Map<String, String> map = new LinkedHashMap<>();
        for (String line : CrossCheckModel.readLines(path)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] p = line.trim().split("\\s+");
            if (p.length >= 2) {
                map.put(p[0], p[1]);
            }
        }
        return map;
    }

    private static Map<String, String> parseWireChunks(Path trace, String prefix, boolean b173)
            throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        for (String line : CrossCheckModel.readLines(trace)) {
            if (!line.contains("0x33 MapChunk") || (!prefix.isEmpty() && !line.startsWith(prefix))) {
                continue;
            }
            if (b173) {
                Matcher m = B173_MAPCHUNK.matcher(line);
                if (m.find() && "16".equals(m.group(4)) && "128".equals(m.group(5))
                        && "16".equals(m.group(6)) && "0".equals(m.group(2))) {
                    int cx = Integer.parseInt(m.group(1)) >> 4;
                    int cz = Integer.parseInt(m.group(3)) >> 4;
                    out.putIfAbsent(cx + "," + cz, m.group(8));
                }
            } else {
                Matcher m = V125_MAPCHUNK.matcher(line);
                if (m.find() && "true".equals(m.group(3))) {
                    out.putIfAbsent(m.group(1) + "," + m.group(2), m.group(4));
                }
            }
        }
        return out;
    }

    private static int compareOuterChunks(Map<String, String> single, Map<String, String> multi,
            String game, List<String> issues) {
        int matched = 0;
        for (Map.Entry<String, String> e : multi.entrySet()) {
            String[] xy = e.getKey().split(",");
            if (Math.max(Math.abs(Integer.parseInt(xy[0])), Math.abs(Integer.parseInt(xy[1]))) < 2) {
                continue;
            }
            if (e.getValue().equals(single.get(e.getKey()))) {
                matched++;
            } else {
                issues.add(game + " single vs multi MapChunk differs at outer chunk " + e.getKey());
            }
        }
        if (matched != 40) {
            issues.add(game + " expected 40 outer chunks, matched " + matched);
        }
        return matched;
    }
}
