import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Axis 3 (packets): Beta 1.7.3 single-client Protocol 14 wire-to-lockstep replay proof. Verifies
 * that the frozen {@code replay-world-state.txt} matches its sidecar SHA-256, agrees with
 * {@code session.trace} and {@code client-state.txt} on seed, spawn, final time, Nether dimension,
 * health, and position, and is backed by a committed 4/4 official+mapped replay receipt.
 */
final class CrossCheckWireReplay {
    static final String TRACE = "evidence/b1.7.3/vanilla/wire/session.trace";
    static final String TRACE_SHA = "evidence/b1.7.3/vanilla/wire/session.sha256";
    static final String CLIENT_STATE = "evidence/b1.7.3/vanilla/wire/client-state.txt";
    static final String WORLD_STATE = "evidence/b1.7.3/vanilla/wire/replay-world-state.txt";
    static final String WORLD_SHA = "evidence/b1.7.3/vanilla/wire/replay-world-state.sha256";
    static final String RECEIPTS_DIR = "evidence/b1.7.3/vanilla/wire/receipts";
    private static final Pattern LEVEL = Pattern.compile(
            "^level seed=(-?\\d+) time=(\\d+) spawn=([^ ]+) .* nbt_sha256=[0-9a-f]{64}$");
    private static final Pattern PLAYER = Pattern.compile(
            "^player WirePlayer dim=(-?\\d+) health=(-?\\d+) pos=([^ ]+) inv=\\d+ nbt_sha256=[0-9a-f]{64}$");
    private static final Pattern DIM = Pattern.compile(
            "^dimension (overworld|nether) chunks=(\\d+) entities=\\d+ tiles=\\d+ chunks_sha256=[0-9a-f]{64}$");
    private static final Pattern LOGIN = Pattern.compile("S2C \\d+ 0x01 Login .* seed=(-?\\d+)\\b");
    private static final Pattern SPAWN = Pattern.compile(
            "S2C \\d+ 0x06 SpawnPosition x=(-?\\d+) y=(-?\\d+) z=(-?\\d+)\\b");
    private static final Pattern RESPAWN = Pattern.compile("S2C \\d+ 0x09 Respawn dim=(-?\\d+)\\b");
    private static final Pattern TIME = Pattern.compile("S2C \\d+ 0x04 UpdateTime time=(\\d+)\\b");
    private static final Pattern CLIENT_NETHER = Pattern.compile(
            "^stage\\.13_nether dim=(-?\\d+) health=(-?\\d+) pos=\\(([^)]+)\\)");

    private CrossCheckWireReplay() { }

    static CrossCheckModel.CheckResult run(Path root) throws IOException {
        List<String> issues = new ArrayList<>();
        String traceErr = CrossCheckModel.verifySidecarSha256(root.resolve(TRACE), root.resolve(TRACE_SHA));
        if (traceErr != null) issues.add(traceErr);
        String worldErr = CrossCheckModel.verifySidecarSha256(
                root.resolve(WORLD_STATE), root.resolve(WORLD_SHA));
        if (worldErr != null) issues.add(worldErr);
        List<String> worldLines = readIfExists(root.resolve(WORLD_STATE), issues);
        List<String> traceLines = readIfExists(root.resolve(TRACE), issues);
        List<String> clientLines = readIfExists(root.resolve(CLIENT_STATE), issues);
        if (worldLines.isEmpty() || !worldLines.get(0).equals("wire-replay-world-state 1")) {
            issues.add(WORLD_STATE + " missing wire-replay-world-state 1 header");
        }
        String wSeed = null, wSpawn = null, wDim = null, wHealth = null, wPos = null;
        long wTime = -1;
        int owChunks = 0, neChunks = 0;
        for (String line : worldLines) {
            Matcher m = LEVEL.matcher(line);
            if (m.matches()) {
                wSeed = m.group(1); wTime = Long.parseLong(m.group(2)); wSpawn = m.group(3);
            } else if ((m = PLAYER.matcher(line)).matches()) {
                wDim = m.group(1); wHealth = m.group(2); wPos = m.group(3);
            } else if ((m = DIM.matcher(line)).matches()) {
                int c = Integer.parseInt(m.group(2));
                if ("overworld".equals(m.group(1))) owChunks = c; else neChunks = c;
            }
        }
        if (wSeed == null || wDim == null || owChunks == 0 || neChunks == 0) {
            issues.add(WORLD_STATE + " missing level, WirePlayer, or dimension digests");
        }
        String tSeed = null, tSpawn = null, tDim = null;
        long lastTime = -1;
        for (String line : traceLines) {
            Matcher m = LOGIN.matcher(line);
            if (m.find()) tSeed = m.group(1);
            if ((m = SPAWN.matcher(line)).find()) tSpawn = m.group(1) + "," + m.group(2) + "," + m.group(3);
            if ((m = RESPAWN.matcher(line)).find()) tDim = m.group(1);
            if ((m = TIME.matcher(line)).find()) lastTime = Long.parseLong(m.group(1));
        }
        if (wSeed != null && !wSeed.equals(tSeed)) issues.add("level seed " + wSeed + " != trace " + tSeed);
        if (wSpawn != null && !wSpawn.equals(tSpawn)) issues.add("spawn " + wSpawn + " != trace " + tSpawn);
        if (wDim != null && !wDim.equals(tDim)) issues.add("player dim " + wDim + " != trace " + tDim);
        if (wTime >= 0 && lastTime >= 0 && (wTime < lastTime || wTime - lastTime > 60)) {
            issues.add("level time " + wTime + " out of range for trace UpdateTime " + lastTime);
        }
        checkClientAgreement(clientLines, wDim, wHealth, wPos, issues);
        String receiptName = checkReceipt(root, issues);
        return new CrossCheckModel.CheckResult("packets.wire-replay-b173", "packets",
                "wire single-client trace vs 4/4 lockstep replay world state (b1.7.3)",
                TRACE + "; " + CLIENT_STATE + "; " + WORLD_STATE + "; " + RECEIPTS_DIR,
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? "4/4 official+mapped replay (" + receiptName + ") matches frozen session.trace, "
                        + "client-state.txt (dim=" + wDim + " health=" + wHealth + "), and saved world ("
                        + owChunks + " overworld + " + neChunks + " nether chunks, time=" + wTime + ")"
                        : String.join("; ", issues));
    }

    private static void checkClientAgreement(List<String> clientLines, String wDim, String wHealth,
            String wPos, List<String> issues) {
        for (String line : clientLines) {
            Matcher m = CLIENT_NETHER.matcher(line);
            if (!m.find()) continue;
            if (wDim != null && !wDim.equals(m.group(1))) {
                issues.add("player dim " + wDim + " != client-state " + m.group(1));
            }
            if (wHealth != null && !wHealth.equals(m.group(2))) {
                issues.add("player health " + wHealth + " != client-state " + m.group(2));
            }
            if (wPos != null && !sameVec3(wPos, m.group(3))) {
                issues.add("player pos " + wPos + " != client-state " + m.group(3));
            }
            return;
        }
        issues.add(CLIENT_STATE + " missing stage.13_nether checkpoint");
    }

    private static String checkReceipt(Path root, List<String> issues) throws IOException {
        Path tShaPath = root.resolve(TRACE_SHA), wShaPath = root.resolve(WORLD_SHA);
        if (!Files.isRegularFile(tShaPath) || !Files.isRegularFile(wShaPath)) return "missing";
        String tSha = Files.readString(tShaPath, StandardCharsets.UTF_8).trim();
        String wSha = Files.readString(wShaPath, StandardCharsets.UTF_8).trim();
        Path dir = root.resolve(RECEIPTS_DIR);
        for (String name : List.of("replay-verify.properties", "replay-freeze.properties")) {
            Path f = dir.resolve(name);
            if (!Files.isRegularFile(f)) continue;
            Properties p = StrictProperties.load(f);
            if ("full".equals(p.getProperty("mode"))
                    && "4/4 MATCH".equals(p.getProperty("result"))
                    && tSha.equals(p.getProperty("case.session.trace"))
                    && wSha.equals(p.getProperty("case.replay-world-state.txt"))) {
                return name;
            }
        }
        issues.add("no full 4/4 MATCH wire replay receipt matching session.sha256 and replay-world-state.sha256");
        return "none";
    }

    private static boolean sameVec3(String a, String b) {
        String[] pa = a.split(","), pb = b.split(",");
        if (pa.length != 3 || pb.length != 3) return false;
        for (int i = 0; i < 3; i++) {
            if (Math.abs(Double.parseDouble(pa[i]) - Double.parseDouble(pb[i])) > 1e-3) return false;
        }
        return true;
    }

    private static List<String> readIfExists(Path p, List<String> issues) throws IOException {
        if (!Files.isRegularFile(p)) {
            issues.add("missing " + p.getFileName());
            return List.of();
        }
        return CrossCheckModel.readLines(p);
    }

    static void test(Path root) throws Exception {
        Path tmp = Files.createTempDirectory("worldline-xc-replay-");
        try {
            for (String rel : List.of(TRACE, TRACE_SHA, CLIENT_STATE, WORLD_STATE, WORLD_SHA)) {
                Path dst = tmp.resolve(rel);
                Files.createDirectories(dst.getParent());
                Files.copy(root.resolve(rel), dst);
            }
            Path receipts = root.resolve(RECEIPTS_DIR);
            Path dstReceipts = Files.createDirectories(tmp.resolve(RECEIPTS_DIR));
            for (String name : List.of("replay-verify.properties", "replay-freeze.properties")) {
                if (Files.isRegularFile(receipts.resolve(name))) {
                    Files.copy(receipts.resolve(name), dstReceipts.resolve(name));
                }
            }
            if (run(tmp).status() != CrossCheckModel.Status.AGREE) {
                throw new IllegalStateException("baseline wire replay check failed: " + run(tmp).detail());
            }
            Path ws = tmp.resolve(WORLD_STATE);
            String orig = Files.readString(ws, StandardCharsets.UTF_8);
            Files.writeString(ws, orig.replace("dim=-1", "dim=0"), StandardCharsets.UTF_8);
            String mutSha = CrossCheckModel.sha256File(ws);
            Files.writeString(tmp.resolve(WORLD_SHA), mutSha + "\n", StandardCharsets.UTF_8);
            if (run(tmp).status() != CrossCheckModel.Status.FINDING) {
                throw new IllegalStateException("mutated wire replay world state was not caught");
            }
        } finally {
            SafeTreeDelete.delete(tmp);
        }
    }
}
