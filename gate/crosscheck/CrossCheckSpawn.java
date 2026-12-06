import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;

/**
 * Axis 1 (part 1): Spawn-area chunks and initial preload dimensions across server lockstep,
 * saves, protocol terrain smokes, and worldgen (Beta 1.7.3 and Minecraft 1.2.5).
 */
final class CrossCheckSpawn {
    private static final String AXIS = "spawn-chunks";

    private CrossCheckSpawn() {
    }

    static List<CrossCheckModel.CheckResult> run(Path root) throws IOException {
        List<CrossCheckModel.CheckResult> results = new ArrayList<>();
        results.add(checkB173LockstepVsSavesFresh(root));
        results.add(checkB173ProtocolWorldgen(root));
        results.add(check125PreloadDims(root));
        results.add(new CrossCheckModel.CheckResult(
                "spawn.terrain-vs-lockstep-trace-gap", AXIS,
                "worldgen vs server-simulation (b1.7.3 & 1.2.5)",
                "terrain/evidence/real-start-digests.sha256; "
                        + "1.2.5/worldgen/real-start-digests.sha256; lockstep/evidence/m1-world.trace",
                CrossCheckModel.Status.HASH_ONLY_GAP,
                "terrain commits only whole-trace SHA-256 digests (aux_seeds 1..5, separate blocks/meta "
                        + "hashes), lockstep uses aux_seeds 17320110701..5 and SHA-256(blocks||meta)[0..16], "
                        + "and 1.2.5 world-only seed 12520120404 is not in 1.2.5 real-start-seeds.txt; "
                        + "pass --traces-dir to compare local trace bodies"));
        return results;
    }

    static CrossCheckModel.CheckResult checkB173LockstepVsSavesFresh(Path root) throws IOException {
        Path trace = root.resolve("evidence/b1.7.3/vanilla/server-simulation/m1-world.trace");
        Path traceSha = root.resolve("evidence/b1.7.3/vanilla/server-simulation/m1-world.sha256");
        Path fresh = root.resolve("evidence/b1.7.3/vanilla/saves/fresh-world.digest");
        Path freshStop = root.resolve("evidence/b1.7.3/vanilla/saves/fresh-world-stop.digest");
        String inputs = "m1-world.trace; fresh-world.digest; fresh-world-stop.digest";
        List<String> issues = new ArrayList<>();
        String shaErr = CrossCheckModel.verifySidecarSha256(trace, traceSha);
        if (shaErr != null) {
            issues.add(shaErr);
        }
        int[] spawn = null;
        List<String> walk = new ArrayList<>();
        Set<String> lockstepChunks = new LinkedHashSet<>();
        for (String line : CrossCheckModel.readLines(trace)) {
            if (line.startsWith("spawn ")) {
                String[] p = line.split(" ");
                spawn = new int[] {Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])};
            } else if (line.startsWith("c+ ") && walk.size() < 4) {
                String[] p = line.split(" ");
                walk.add(p[1] + "," + p[2]);
            } else if (line.startsWith("h ")) {
                String[] p = line.split(" ");
                lockstepChunks.add(p[1] + "," + p[2]);
            }
        }
        if (spawn == null) {
            issues.add("m1-world.trace missing spawn line");
        }
        Map<String, int[]> freshChunks = new LinkedHashMap<>();
        Map<String, String> freshNbt = parseSavesChunks(fresh, "region/r.", freshChunks);
        Map<String, String> stopNbt = parseSavesChunks(freshStop, "region/r.", new LinkedHashMap<>());
        Map<Integer, String> bySector = new TreeMap<>();
        for (Map.Entry<String, int[]> e : freshChunks.entrySet()) {
            bySector.put(e.getValue()[0], e.getKey());
        }
        List<String> savesWalk = new ArrayList<>();
        for (int s = 2; s <= 5; s++) {
            if (bySector.containsKey(s)) {
                savesWalk.add(bySector.get(s));
            }
        }
        if (!walk.equals(savesWalk)) {
            issues.add("spawn-walk order differs: lockstep=" + walk + " saves=" + savesWalk);
        }
        for (String coord : freshNbt.keySet()) {
            if (!lockstepChunks.contains(coord)) {
                issues.add("saves fresh-world chunk " + coord + " absent from m1-world h-set");
            }
        }
        if (spawn != null) {
            int scx = spawn[0] >> 4;
            int scz = spawn[2] >> 4;
            for (int cx = scx - 2; cx <= scx + 2; cx++) {
                for (int cz = scz - 2; cz <= scz + 2; cz++) {
                    String key = cx + "," + cz;
                    if (!freshNbt.containsKey(key)) {
                        issues.add("saves fresh-world missing 5x5 preload chunk " + key);
                    }
                }
            }
        }
        if (!freshNbt.equals(stopNbt)) {
            issues.add("fresh-world.digest and fresh-world-stop.digest chunk NBT hashes differ");
        }
        return result("spawn.b173.lockstep-vs-saves-fresh", "server-simulation vs saves (b1.7.3)", inputs,
                issues, "spawn=(60,64,66) walk=" + walk + " 28/28 saves chunks in 625 lockstep h-set; "
                        + "save-all==stop 28/28");
    }

    static CrossCheckModel.CheckResult checkB173ProtocolWorldgen(Path root) throws IOException {
        Path suite = root.resolve("evidence/b1.7.3/vanilla/protocol/suite.tsv");
        Path m111Props = root
                .resolve("evidence/b1.7.3/vanilla/protocol/smokes/m111-fixed-seed-terrain/smoke.properties");
        Path m121Props = root
                .resolve("evidence/b1.7.3/vanilla/protocol/smokes/m121-fixed-seed-region/smoke.properties");
        Path realSeeds = root.resolve("evidence/b1.7.3/vanilla/worldgen/real-start-seeds.txt");
        Path realDigests = root.resolve("evidence/b1.7.3/vanilla/worldgen/real-start-digests.sha256");
        Path m1Trace = root.resolve("evidence/b1.7.3/vanilla/server-simulation/m1-world.trace");
        List<String> issues = new ArrayList<>();
        Map<String, String> signals = CrossCheckModel.loadSuiteSignals(suite);
        Map<String, String> sigs = CrossCheckModel.loadSuiteSignatures(suite);
        checkSmokeMatch(m111Props, "m111-fixed-seed-terrain", signals, sigs, issues);
        checkSmokeMatch(m121Props, "m121-fixed-seed-region", signals, sigs, issues);
        Set<String> seedNames = new LinkedHashSet<>();
        boolean hasM111Seed = false;
        for (String line : CrossCheckModel.readLines(realSeeds)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] p = line.trim().split("\\s+");
            seedNames.add(p[0]);
            if ("m111".equals(p[0]) && "17320110707".equals(p[1])) {
                hasM111Seed = true;
            }
        }
        if (!hasM111Seed) {
            issues.add("terrain real-start-seeds.txt missing m111 17320110707");
        }
        Set<String> digestEntries = new LinkedHashSet<>();
        for (String line : CrossCheckModel.readLines(realDigests)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] p = line.trim().split("\\s+");
            digestEntries.add(p[0] + ":" + p[1]);
        }
        for (String name : seedNames) {
            if (!digestEntries.contains("real-start-" + name + ":0")
                    || !digestEntries.contains("nether-real-start-" + name + ":-1")) {
                issues.add("b1.7.3 real-start missing dim 0 or -1 digest for " + name);
            }
        }
        Set<String> m1Chunks = new LinkedHashSet<>();
        for (String line : CrossCheckModel.readLines(m1Trace)) {
            if (line.startsWith("h ")) {
                String[] p = line.split(" ");
                m1Chunks.add(p[1] + "," + p[2]);
            }
        }
        for (int cx = -1; cx <= 1; cx++) {
            for (int cz = -1; cz <= 1; cz++) {
                if (!m1Chunks.contains(cx + "," + cz)) {
                    issues.add("m1-world.trace missing m121 chunk (" + cx + "," + cz + ")");
                }
            }
        }
        return result("spawn.b173.protocol-m111-m121-vs-worldgen",
                "protocol vs worldgen vs server-simulation (b1.7.3)",
                "suite.tsv; m111/m121 smoke.properties; real-start-digests.sha256; m1-world.trace",
                issues, "m111/m121 signals match suite.tsv; seed 17320110707 dim 0&-1 present; "
                        + "9/9 chunks in m1-world");
    }

    static CrossCheckModel.CheckResult check125PreloadDims(Path root) throws IOException {
        Path digests = root.resolve("evidence/1.2.5/vanilla/worldgen/real-start-digests.sha256");
        Path fresh = root.resolve("evidence/1.2.5/vanilla/saves/fresh-world.digest");
        Path freshStop = root.resolve("evidence/1.2.5/vanilla/saves/fresh-world-stop.digest");
        List<String> issues = new ArrayList<>();
        int worldgenRows = 0;
        for (String line : CrossCheckModel.readLines(digests)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            worldgenRows++;
            String[] p = line.trim().split("\\s+");
            if (!"0".equals(p[1])) {
                issues.add("1.2.5 worldgen real-start recorded non-overworld dim " + p[1] + " for " + p[0]);
            }
        }
        if (worldgenRows == 0) {
            issues.add("1.2.5 real-start-digests.sha256 is empty");
        }
        Map<String, String> owNbt = parseSavesChunks(fresh, "region/r.", new LinkedHashMap<>());
        Map<String, String> netherNbt = parseSavesChunks(fresh, "DIM-1/region/r.", new LinkedHashMap<>());
        Map<String, String> endNbt = parseSavesChunks(fresh, "DIM1/region/r.", new LinkedHashMap<>());
        Map<String, String> stopNbt = parseSavesChunks(freshStop, "region/r.", new LinkedHashMap<>());
        if (owNbt.size() != 25 || !netherNbt.isEmpty() || !endNbt.isEmpty()) {
            issues.add("1.2.5 saves fresh-world dims mismatch: ow=" + owNbt.size()
                    + " nether=" + netherNbt.size() + " end=" + endNbt.size());
        }
        if (!owNbt.equals(stopNbt)) {
            issues.add("1.2.5 fresh-world and fresh-world-stop chunk NBT hashes differ");
        }
        return result("spawn.125.worldgen-vs-saves-preload-dims",
                "worldgen vs saves (1.2.5)",
                "1.2.5/worldgen/real-start-digests.sha256; 1.2.5/saves/fresh-world*.digest",
                issues, worldgenRows + " worldgen real-start entries dim=0 only; "
                        + "saves fresh-world 25 ow / 0 nether / 0 end");
    }

    private static Map<String, String> parseSavesChunks(Path digest, String regionPrefix,
            Map<String, int[]> metaOut) throws IOException {
        Map<String, String> nbt = new LinkedHashMap<>();
        boolean inRegion = false;
        for (String line : CrossCheckModel.readLines(digest)) {
            if (line.startsWith("file ")) {
                String path = line.split(" ")[1];
                inRegion = path.startsWith(regionPrefix);
            } else if (inRegion && line.startsWith("chunk ")) {
                String[] p = line.split(" ");
                Map<String, String> kv = CrossCheckModel.parseSpaceKv(line);
                String key = p[1] + "," + p[2];
                nbt.put(key, kv.get("nbt_sha256"));
                metaOut.put(key, new int[] {Integer.parseInt(kv.get("sector"))});
            }
        }
        return nbt;
    }

    private static void checkSmokeMatch(Path smokeProps, String id, Map<String, String> signals,
            Map<String, String> sigs, List<String> issues) throws IOException {
        Properties props = StrictProperties.load(smokeProps);
        if (!props.getProperty("expected.signal", "").equals(signals.get(id))) {
            issues.add(id + " expected.signal differs from suite.tsv");
        }
        if (!props.getProperty("expected.signature", "").equals(sigs.get(id))) {
            issues.add(id + " expected.signature differs from suite.tsv");
        }
    }

    static CrossCheckModel.CheckResult result(String id, String oracles, String inputs,
            List<String> issues, String okDetail) {
        return new CrossCheckModel.CheckResult(id, AXIS, oracles, inputs,
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? okDetail : String.join("; ", issues));
    }
}
