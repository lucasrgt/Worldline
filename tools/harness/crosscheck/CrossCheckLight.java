import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.TreeMap;

/**
 * Axis 5: Lighting consistency after block edits. Cryptographically replays clientstep's flat
 * world ({@code basics.trace}) to verify block/meta/skylight/blocklight SHA-256 digests around
 * the tick-96 torch placement, and audits protocol light emission constants.
 */
final class CrossCheckLight {
    private static final String AXIS = "light";

    private CrossCheckLight() {
    }

    static List<CrossCheckModel.CheckResult> run(Path root) throws IOException {
        List<CrossCheckModel.CheckResult> results = new ArrayList<>();
        results.add(checkClientstepBasicsTorchLight(root));
        results.add(checkProtocolLightValues(root));
        results.add(new CrossCheckModel.CheckResult(
                "light.b173.clientstep-vs-lockstep-shared-edit-gap", AXIS,
                "client-simulation vs server-simulation (b1.7.3)",
                "evidence/b1.7.3/vanilla/client-simulation/*.sha256; "
                        + "evidence/b1.7.3/vanilla/server-simulation/*.sha256",
                CrossCheckModel.Status.HASH_ONLY_GAP,
                "34 of 35 clientstep cases and 19 of 20 lockstep cases commit only SHA-256 digests, and "
                        + "server lockstep has no world-flat fixture matching clientstep's basics.script; "
                        + "CL-01 is still proven directly on basics.trace above"));
        return results;
    }

    static CrossCheckModel.CheckResult checkClientstepBasicsTorchLight(Path root) throws IOException {
        Path trace = root.resolve("evidence/b1.7.3/vanilla/client-simulation/basics.trace");
        Path sha = root.resolve("evidence/b1.7.3/vanilla/client-simulation/basics.sha256");
        List<String> issues = new ArrayList<>();
        String shaErr = CrossCheckModel.verifySidecarSha256(trace, sha);
        if (shaErr != null) {
            issues.add(shaErr);
        }
        Map<Long, byte[][]> chunks = new TreeMap<>();
        int[] torchPos = null;
        int torchTick = -1;
        int currentTick = 0;
        int digestsChecked = 0;
        List<Integer> zeroBlocklightAfterTorch = new ArrayList<>();
        String tick100Actual = null;
        String tick100Propagated = null;
        for (String line : CrossCheckModel.readLines(trace)) {
            if (line.startsWith("t ")) {
                currentTick = Integer.parseInt(line.split(" ")[1]);
            } else if (line.startsWith("c+ ")) {
                String[] p = line.split(" ");
                int cx = Integer.parseInt(p[1]);
                int cz = Integer.parseInt(p[2]);
                byte[][] ch = flatChunk(cx, cz);
                chunks.put(chunkKey(cx, cz), ch);
                String actualChunkHash = chunkBlocksMetaHash(ch).substring(0, 16);
                if (!actualChunkHash.equals(p[3])) {
                    issues.add("basics.trace c+ hash mismatch at (" + cx + "," + cz + ")");
                }
            } else if (line.startsWith("c- ")) {
                String[] p = line.split(" ");
                chunks.remove(chunkKey(Integer.parseInt(p[1]), Integer.parseInt(p[2])));
            } else if (line.startsWith("b ")) {
                String[] p = line.split(" ");
                int x = Integer.parseInt(p[1]);
                int y = Integer.parseInt(p[2]);
                int z = Integer.parseInt(p[3]);
                int id = Integer.parseInt(p[4]);
                int meta = Integer.parseInt(p[5]);
                applyBlockEdit(chunks, x, y, z, id, meta);
                if (id == 50) {
                    torchPos = new int[] {x, y, z};
                    torchTick = currentTick;
                }
            } else if (line.startsWith("d ")) {
                String[] p = line.split(" ");
                int tick = Integer.parseInt(p[1]);
                Map<String, String> kv = CrossCheckModel.parseSpaceKv(line);
                String[] zeroDigests = computeDigests(chunks, false);
                digestsChecked++;
                if (!zeroDigests[0].equals(kv.get("blocks"))) {
                    issues.add("basics.trace d " + tick + " blocks digest mismatch");
                }
                if (!zeroDigests[1].equals(kv.get("meta"))) {
                    issues.add("basics.trace d " + tick + " meta digest mismatch");
                }
                boolean matchesZero = zeroDigests[2].equals(kv.get("light"));
                if (torchPos == null) {
                    if (!matchesZero) {
                        issues.add("basics.trace d " + tick + " pre-torch light digest mismatch");
                    }
                } else {
                    String propLight = computeDigests(chunks, true)[2];
                    if (tick == 100) {
                        tick100Actual = kv.get("light");
                        tick100Propagated = propLight;
                    }
                    if (matchesZero) {
                        zeroBlocklightAfterTorch.add(tick);
                    } else if (!propLight.equals(kv.get("light"))) {
                        issues.add("basics.trace d " + tick + " light matches neither zero nor BFS torch light");
                    }
                }
            }
        }
        if (torchPos == null || digestsChecked == 0) {
            issues.add("basics.trace missing torch placement or d-digests");
        }
        if (!zeroBlocklightAfterTorch.isEmpty()) {
            issues.add("CL-01: torch 50:1 placed at (" + torchPos[0] + "," + torchPos[1] + "," + torchPos[2]
                    + ") tick " + torchTick + " emits ZERO blocklight across d ticks " + zeroBlocklightAfterTorch
                    + " (d 100 actual=" + shortHex(tick100Actual)
                    + " == zero-blocklight != vanilla-BFS=" + shortHex(tick100Propagated) + ")");
        }
        return new CrossCheckModel.CheckResult("cl01-clientstep-zero-blocklight", AXIS,
                "client-simulation basics.trace vs vanilla torch lighting (b1.7.3)",
                "evidence/b1.7.3/vanilla/client-simulation/{basics.trace,basics.sha256}",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? digestsChecked + "/" + digestsChecked
                        + " basics.trace digests match flat blocks/meta and BFS-propagated torch light"
                        : String.join("; ", issues));
    }

    static CrossCheckModel.CheckResult checkProtocolLightValues(Path root) throws IOException {
        Path suite = root.resolve("evidence/b1.7.3/vanilla/protocol/suite.tsv");
        Map<String, String> signals = CrossCheckModel.loadSuiteSignals(suite);
        Map<String, String> required = new LinkedHashMap<>();
        required.put("b173-furnace-subsystem-conformance-cycle", "light=0+13");
        required.put("b173-fire-subsystem-conformance-cycle", "light=0:15");
        required.put("b173-redstone-ore-subsystem-conformance-cycle", "light=0+9");
        required.put("b173-redstone-torch-subsystem-conformance-cycle", "light=0+7");
        required.put("b173-portal-block-subsystem-conformance-cycle", "light=11");
        required.put("b173-locked-chest-subsystem-conformance-cycle", "light=255:15");
        required.put("b173-bed-subsystem-conformance-cycle", "light=0:0");
        required.put("b173-farmland-subsystem-conformance-cycle", "light=255:0");
        List<String> issues = new ArrayList<>();
        for (Map.Entry<String, String> entry : required.entrySet()) {
            String signal = signals.get(entry.getKey());
            if (signal == null || !signal.contains(entry.getValue())) {
                issues.add("protocol " + entry.getKey() + " missing " + entry.getValue());
            }
        }
        return new CrossCheckModel.CheckResult("light.b173.protocol-emission-constants", AXIS,
                "protocol smokes light emission constants (b1.7.3)",
                "evidence/b1.7.3/vanilla/protocol/suite.tsv",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? required.size() + "/" + required.size()
                        + " block light emission constants (furnace=13, fire=15, redstoneOre=9, "
                        + "redstoneTorch=7, portal=11, lockedChest=15, bed=0, farmland=0) verified"
                        : String.join("; ", issues));
    }

    /** Reconstructs one flat-world chunk exactly as ClientstepFlatWorld.FlatLoader does. */
    static byte[][] flatChunk(int cx, int cz) {
        byte[] blocks = new byte[32768];
        byte[] meta = new byte[16384];
        byte[] sky = new byte[16384];
        byte[] blk = new byte[16384];
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 0; y <= 63; y++) {
                    int id = y == 0 ? 7 : y < 60 ? 1 : y < 63 ? 3
                            : (cx == 0 && cz == 0 && x == 0 && z == 0) ? 12 : 2;
                    blocks[(x << 11) | (z << 7) | y] = (byte) id;
                }
                for (int y = 64; y < 128; y++) {
                    setNibble(sky, (x << 11) | (z << 7) | y, 15);
                }
            }
        }
        return new byte[][] {blocks, meta, sky, blk};
    }

    static void applyBlockEdit(Map<Long, byte[][]> chunks, int x, int y, int z, int id, int meta) {
        int cx = x >> 4;
        int cz = z >> 4;
        int lx = x & 15;
        int lz = z & 15;
        byte[][] ch = chunks.get(chunkKey(cx, cz));
        if (ch == null) {
            throw new IllegalStateException("edit in unloaded chunk (" + cx + "," + cz + ")");
        }
        int idx = (lx << 11) | (lz << 7) | y;
        ch[0][idx] = (byte) id;
        setNibble(ch[1], idx, meta);
        int top = 127;
        while (top > 0 && isTransparent(ch[0][(lx << 11) | (lz << 7) | (top - 1)] & 255)) {
            top--;
        }
        for (int yy = 0; yy < 128; yy++) {
            setNibble(ch[2], (lx << 11) | (lz << 7) | yy, yy >= top ? 15 : 0);
        }
    }

    static String[] computeDigests(Map<Long, byte[][]> chunks, boolean propagateTorches) {
        Map<Long, byte[]> blockLights = propagateTorches ? computeTorchBlockLight(chunks) : null;
        MessageDigest bd = HexDigest.sha256();
        MessageDigest md = HexDigest.sha256();
        MessageDigest ld = HexDigest.sha256();
        for (Map.Entry<Long, byte[][]> entry : chunks.entrySet()) {
            long key = entry.getKey();
            byte[] head = ByteBuffer.allocate(8).putInt((int) (key >> 32)).putInt((int) key).array();
            byte[][] ch = entry.getValue();
            bd.update(head);
            bd.update(ch[0]);
            md.update(head);
            md.update(ch[1]);
            ld.update(head);
            ld.update(ch[2]);
            ld.update(blockLights != null ? blockLights.get(key) : ch[3]);
        }
        return new String[] {HexDigest.hex(bd.digest()), HexDigest.hex(md.digest()),
                HexDigest.hex(ld.digest())};
    }

    private static Map<Long, byte[]> computeTorchBlockLight(Map<Long, byte[][]> chunks) {
        Map<Long, byte[]> lights = new TreeMap<>();
        Queue<int[]> queue = new ArrayDeque<>();
        for (Map.Entry<Long, byte[][]> entry : chunks.entrySet()) {
            long key = entry.getKey();
            int cx = (int) (key >> 32);
            int cz = (int) key;
            byte[] blocks = entry.getValue()[0];
            byte[] blk = new byte[16384];
            lights.put(key, blk);
            for (int i = 0; i < 32768; i++) {
                if ((blocks[i] & 255) == 50) {
                    setNibble(blk, i, 14);
                    int wx = (cx << 4) + (i >> 11);
                    int wz = (cz << 4) + ((i >> 7) & 15);
                    queue.add(new int[] {wx, i & 127, wz, 14});
                }
            }
        }
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!queue.isEmpty()) {
            int[] cur = queue.poll();
            int nextLevel = cur[3] - 1;
            if (nextLevel <= 0) {
                continue;
            }
            for (int[] d : dirs) {
                int nx = cur[0] + d[0];
                int ny = cur[1] + d[1];
                int nz = cur[2] + d[2];
                if (ny < 0 || ny >= 128) {
                    continue;
                }
                long nKey = chunkKey(nx >> 4, nz >> 4);
                byte[][] nChunk = chunks.get(nKey);
                if (nChunk == null) {
                    continue;
                }
                int nIdx = ((nx & 15) << 11) | ((nz & 15) << 7) | ny;
                if (!isTransparent(nChunk[0][nIdx] & 255)) {
                    continue;
                }
                byte[] nBlk = lights.get(nKey);
                if (getNibble(nBlk, nIdx) < nextLevel) {
                    setNibble(nBlk, nIdx, nextLevel);
                    queue.add(new int[] {nx, ny, nz, nextLevel});
                }
            }
        }
        return lights;
    }

    private static String chunkBlocksMetaHash(byte[][] ch) {
        MessageDigest d = HexDigest.sha256();
        d.update(ch[0]);
        d.update(ch[1]);
        return HexDigest.hex(d.digest());
    }

    private static boolean isTransparent(int id) {
        return id == 0 || id == 50;
    }

    static long chunkKey(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xffffffffL);
    }

    private static int getNibble(byte[] data, int index) {
        int b = data[index >> 1] & 0xff;
        return (index & 1) == 0 ? (b & 15) : ((b >> 4) & 15);
    }

    private static void setNibble(byte[] data, int index, int value) {
        int slot = index >> 1;
        if ((index & 1) == 0) {
            data[slot] = (byte) ((data[slot] & 0xf0) | (value & 15));
        } else {
            data[slot] = (byte) ((data[slot] & 0x0f) | ((value & 15) << 4));
        }
    }

    private static String shortHex(String hex) {
        return hex == null ? "null" : hex.substring(0, Math.min(12, hex.length()));
    }
}
