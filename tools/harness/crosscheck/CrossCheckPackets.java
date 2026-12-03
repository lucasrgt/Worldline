import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Axis 3: Wire transcripts vs protocol smokes vs server-lockstep packet contracts (inflated
 * Packet51 sizes, packet ID/field agreement, WR-14 stack copy, WR-15 swing order, WR-22..24).
 */
final class CrossCheckPackets {
    private static final String AXIS = "packets";
    private static final Pattern B173_SIZE = Pattern.compile(
            "0x33 MapChunk .*size=\\((\\d+),(\\d+),(\\d+)\\) decomp_len=(\\d+)");
    private static final Pattern V125_SIZE = Pattern.compile(
            "0x33 MapChunk .*init=(true|false) pmask=0x([0-9A-Fa-f]+) amask=0x([0-9A-Fa-f]+)"
                    + " .*decomp_len=(\\d+)");
    private static final Pattern TRACE_LINE = Pattern.compile(
            "^((?:C\\d:)?(?:C2S|S2C)) \\d+ 0x[0-9A-F]{2} .* t=(\\d+) raw_sha256=");
    private static final Pattern UPDATE_TIME = Pattern.compile("0x04 UpdateTime time=(\\d+)");
    private static final Pattern PLACE_ITEM = Pattern.compile(
            "0x0F Place pos=\\(([^)]+)\\) dir=(\\d+) item=([^ ]+)");

    private CrossCheckPackets() {
    }

    static List<CrossCheckModel.CheckResult> run(Path root) throws IOException {
        List<CrossCheckModel.CheckResult> results = new ArrayList<>();
        results.add(checkWireProtocolIdsAndInflatedSizes(root));
        results.add(checkWirePlaceStackCopy(root));
        results.add(checkWireSwingBeforePlace(root));
        results.add(checkWireNormalizationArtifacts(root));
        results.add(new CrossCheckModel.CheckResult(
                "packets.wire-vs-lockstep-pk-gap", AXIS,
                "wire vs server-simulation (b1.7.3 & 1.2.5)",
                "tools/harness/wire/evidence/*/session.trace; "
                        + "tools/harness/lockstep/evidence/{m1-world.trace,players-actions.sha256}",
                CrossCheckModel.Status.HASH_ONLY_GAP,
                "both oracles send on NetworkWriterSchedule and packets.wire-replay-b173 verifies 4/4 "
                        + "lockstep replay of the b1.7.3 single-client Protocol 14 session, but server-"
                        + "simulation v2/v4 traces commit only SHA-256 digests, pk= lines carry a count "
                        + "and a hash rather than packet ids, and m1-world.trace is v1 (no network)"));
        return results;
    }

    static CrossCheckModel.CheckResult checkWireProtocolIdsAndInflatedSizes(Path root) throws IOException {
        List<String> issues = new ArrayList<>();
        List<String[]> sidecars = List.of(
                new String[] {"tools/harness/wire/evidence/session.trace",
                        "tools/harness/wire/evidence/session.sha256"},
                new String[] {"tools/harness/wire/evidence/client-state.txt",
                        "tools/harness/wire/evidence/client-state.sha256"},
                new String[] {"tools/harness/wire/evidence/b1.7.3-multi/session.trace",
                        "tools/harness/wire/evidence/b1.7.3-multi/session.sha256"},
                new String[] {"tools/harness/wire/evidence/b1.7.3-multi/client-state.txt",
                        "tools/harness/wire/evidence/b1.7.3-multi/client-state.sha256"},
                new String[] {"tools/harness/wire/evidence/1.2.5/session.trace",
                        "tools/harness/wire/evidence/1.2.5/session.sha256"},
                new String[] {"tools/harness/wire/evidence/1.2.5/client-state.txt",
                        "tools/harness/wire/evidence/1.2.5/client-state.sha256"},
                new String[] {"tools/harness/wire/evidence/1.2.5-multi/session.trace",
                        "tools/harness/wire/evidence/1.2.5-multi/session.sha256"},
                new String[] {"tools/harness/wire/evidence/1.2.5-multi/client-state.txt",
                        "tools/harness/wire/evidence/1.2.5-multi/client-state.sha256"});
        for (String[] pair : sidecars) {
            String err = CrossCheckModel.verifySidecarSha256(root.resolve(pair[0]), root.resolve(pair[1]));
            if (err != null) {
                issues.add(err);
            }
        }
        int totalChunks = 0;
        totalChunks += checkInflatedSizes(root.resolve("tools/harness/wire/evidence/session.trace"), true, issues);
        totalChunks += checkInflatedSizes(
                root.resolve("tools/harness/wire/evidence/b1.7.3-multi/session.trace"), true, issues);
        totalChunks += checkInflatedSizes(root.resolve("tools/harness/wire/evidence/1.2.5/session.trace"),
                false, issues);
        totalChunks += checkInflatedSizes(
                root.resolve("tools/harness/wire/evidence/1.2.5-multi/session.trace"), false, issues);
        String bWire = String.join("\n",
                CrossCheckModel.readLines(root.resolve("tools/harness/wire/evidence/session.trace")));
        Map<String, String> signals = CrossCheckModel.loadSuiteSignals(
                root.resolve("evidence/b1.7.3/vanilla/protocol/suite.tsv"));
        String m149 = signals.getOrDefault("m149-pig-death", "");
        String m585 = signals.getOrDefault("m585-armor-durability-hit-set", "");
        if (!bWire.contains("0x18 MobSpawn entity=E2 type=90") || !m149.contains("mob=type90")) {
            issues.add("Pig MobSpawn type=90 disagrees between wire 0x18 and protocol m149");
        }
        if (!bWire.contains("0x07 UseEntity") || !bWire.contains("0x08 UpdateHealth")
                || !bWire.contains("0x15 PickupSpawn") || !bWire.contains("0x1D DestroyEntity")
                || !bWire.contains("0x26 EntityStatus") || !bWire.contains("0x67 SetSlot")
                || !m149.contains("packet7") || !m149.contains("packet38-status3+packet29")
                || !m585.contains("packet8+packet103")) {
            issues.add("packet ID overlap mismatch between wire session.trace and protocol suite.tsv");
        }
        return new CrossCheckModel.CheckResult("packets.wire.protocol-ids-and-inflated-sizes", AXIS,
                "wire vs protocol smokes (b1.7.3 & 1.2.5)",
                "wire/evidence/*/{session.trace,client-state.txt,*.sha256}; protocol/suite.tsv",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? "8/8 wire sidecar SHA-256 verified; " + totalChunks + "/" + totalChunks
                        + " MapChunk inflated sizes exact; packet IDs & Pig type=90 match protocol suite"
                        : String.join("; ", issues));
    }

    static CrossCheckModel.CheckResult checkWirePlaceStackCopy(Path root) throws IOException {
        Path b173 = root.resolve("tools/harness/wire/evidence/session.trace");
        Path v125 = root.resolve("tools/harness/wire/evidence/1.2.5/session.trace");
        Path bMulti = root.resolve("tools/harness/wire/evidence/b1.7.3-multi/session.trace");
        Path vMulti = root.resolve("tools/harness/wire/evidence/1.2.5-multi/session.trace");
        List<String> issues = new ArrayList<>();
        comparePlaceItem(b173, v125, "12,69,8", "single cobble", issues);
        comparePlaceItem(b173, v125, "4,69,8", "single flint-and-steel", issues);
        comparePlaceItem(bMulti, vMulti, "8,69,6", "multi cobble", issues);
        boolean b173Corrective = hasLineContaining(b173, "0x67 SetSlot win=0 slot=37 item=4:7:0");
        boolean v125Corrective = hasLineContaining(v125, "0x67 SetSlot win=0 slot=37 item=4:7:0");
        if (!b173Corrective && v125Corrective) {
            issues.add("WR-14: 1.2.5 server emits corrective SetSlot win=0 slot=37 item=4:7:0 absent in b1.7.3");
        }
        return new CrossCheckModel.CheckResult("wr14-wire-125-place-stack", AXIS,
                "wire b1.7.3 vs wire 1.2.5",
                "wire/evidence/{session,b1.7.3-multi/session,1.2.5/session,1.2.5-multi/session}.trace",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? "b1.7.3 and 1.2.5 wire Place stacks agree with no corrective SetSlot"
                        : String.join("; ", issues));
    }

    static CrossCheckModel.CheckResult checkWireSwingBeforePlace(Path root) throws IOException {
        List<String> traces = List.of(
                "tools/harness/wire/evidence/session.trace",
                "tools/harness/wire/evidence/b1.7.3-multi/session.trace",
                "tools/harness/wire/evidence/1.2.5/session.trace",
                "tools/harness/wire/evidence/1.2.5-multi/session.trace");
        List<String> hits = new ArrayList<>();
        for (String rel : traces) {
            List<String> lines = CrossCheckModel.readLines(root.resolve(rel));
            for (int i = 1; i < lines.size(); i++) {
                String cur = lines.get(i);
                String prev = lines.get(i - 1);
                if (cur.contains("0x0F Place") && !cur.contains("dir=255")
                        && prev.contains("0x12 Animation") && prev.contains("anim=1")) {
                    hits.add(rel + ":" + (i + 1));
                }
            }
        }
        return new CrossCheckModel.CheckResult("wr15-wire-swing-before-place", AXIS,
                "wire C2S traces vs vanilla Minecraft.clickMouse order (b1.7.3 & 1.2.5)",
                "wire/evidence/{session,b1.7.3-multi/session,1.2.5/session,1.2.5-multi/session}.trace",
                hits.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                hits.isEmpty() ? "no wire trace sends 0x12 Animation before 0x0F Place"
                        : "WR-15: C2S 0x12 Animation sent before 0x0F Place at " + String.join(", ", hits));
    }

    /**
     * WR-22/23/24: the traces keep the tick-paced packets and the wire order. 1.2.5 S2C KeepAlive
     * comes every 21 server ticks (NetServerHandler), UpdateTime values advance with the server
     * ticks (within the one tick a 5120-byte buffer overflow can deliver a packet early), and every
     * stream is in the order its writer sent it, so its t= ticks never go back.
     */
    static CrossCheckModel.CheckResult checkWireNormalizationArtifacts(Path root) throws IOException {
        List<String> traces = List.of(
                "tools/harness/wire/evidence/session.trace",
                "tools/harness/wire/evidence/b1.7.3-multi/session.trace",
                "tools/harness/wire/evidence/1.2.5/session.trace",
                "tools/harness/wire/evidence/1.2.5-multi/session.trace");
        List<String> issues = new ArrayList<>();
        for (String rel : traces) {
            boolean is125 = rel.contains("1.2.5");
            Map<String, Integer> lastTick = new LinkedHashMap<>();
            Map<String, Integer> lastKeepAlive = new LinkedHashMap<>();
            Map<String, long[]> lastTime = new LinkedHashMap<>();
            int keepAlives = 0;
            for (String line : CrossCheckModel.readLines(root.resolve(rel))) {
                Matcher m = TRACE_LINE.matcher(line);
                if (!m.find()) {
                    continue;
                }
                String stream = m.group(1);
                int tick = Integer.parseInt(m.group(2));
                // N6 in --multi coalesces peer movement and holds its head rotation: those lines
                // keep their own ticks but not the wire position
                boolean coalesced = line.contains("normalized(peer-move)")
                        || line.contains("0x23 EntityHeadRotation");
                Integer prev = coalesced ? lastTick.get(stream) : lastTick.put(stream, tick);
                if (!coalesced && prev != null && tick < prev) {
                    issues.add("WR-24: " + rel + " " + stream + " goes back from t=" + prev + " to t=" + tick);
                }
                if (line.contains("time=NORM")) {
                    issues.add("WR-23: " + rel + " collapses UpdateTime to time=NORM");
                }
                if (stream.endsWith("S2C") && line.contains("0x00 KeepAlive")) {
                    keepAlives++;
                    Integer ka = lastKeepAlive.put(stream, tick);
                    if (ka != null && tick - ka != 21) {
                        issues.add("WR-22: " + rel + " " + stream + " KeepAlive at t=" + ka + " then t=" + tick);
                    }
                }
                Matcher time = UPDATE_TIME.matcher(line);
                if (stream.endsWith("S2C") && time.find()) {
                    long value = Long.parseLong(time.group(1));
                    long[] prevTime = lastTime.put(stream, new long[] {value, tick});
                    if (prevTime != null
                            && Math.abs((value - prevTime[0]) - (tick - prevTime[1])) > 1) {
                        issues.add("WR-23: " + rel + " " + stream + " UpdateTime " + prevTime[0]
                                + "@t=" + prevTime[1] + " then " + value + "@t=" + tick);
                    }
                }
            }
            if (lastTick.isEmpty()) {
                issues.add("WR-24: " + rel + " has no t= tick axis");
            }
            if (is125 && keepAlives == 0) {
                issues.add("WR-22: " + rel + " has no S2C 0x00 KeepAlive");
            }
        }
        return new CrossCheckModel.CheckResult("wr22-wr24-wire-normalization", AXIS,
                "wire traces vs the tick-paced Protocol 14/29 streams",
                "wire/evidence/{session,b1.7.3-multi/session,1.2.5/session,1.2.5-multi/session}.trace",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? "wire traces keep 21-tick KeepAlive, tick-paced UpdateTime values and wire order"
                        : String.join("; ", issues.subList(0, Math.min(6, issues.size()))));
    }

    private static int checkInflatedSizes(Path trace, boolean b173, List<String> issues) throws IOException {
        int count = 0;
        for (String line : CrossCheckModel.readLines(trace)) {
            if (!line.contains("0x33 MapChunk")) {
                continue;
            }
            count++;
            if (b173) {
                Matcher m = B173_SIZE.matcher(line);
                if (!m.find()) {
                    issues.add("unparseable b1.7.3 MapChunk in " + trace.getFileName());
                    continue;
                }
                int expected = Integer.parseInt(m.group(1)) * Integer.parseInt(m.group(2))
                        * Integer.parseInt(m.group(3)) * 5 / 2;
                int actual = Integer.parseInt(m.group(4));
                if (actual != expected) {
                    issues.add(trace.getFileName() + " MapChunk decomp_len " + actual + " != " + expected);
                }
            } else {
                Matcher m = V125_SIZE.matcher(line);
                if (!m.find()) {
                    issues.add("unparseable 1.2.5 MapChunk in " + trace.getFileName());
                    continue;
                }
                int pm = Integer.parseInt(m.group(2), 16);
                int am = Integer.parseInt(m.group(3), 16);
                int expected = Integer.bitCount(pm) * 10240 + Integer.bitCount(am) * 2048
                        + ("true".equals(m.group(1)) ? 256 : 0);
                int actual = Integer.parseInt(m.group(4));
                if (actual != expected) {
                    issues.add(trace.getFileName() + " Anvil MapChunk decomp_len " + actual + " != " + expected);
                }
            }
        }
        return count;
    }

    private static void comparePlaceItem(Path b173, Path v125, String pos, String label,
            List<String> issues) throws IOException {
        String itemB = findPlaceItem(b173, pos);
        String item125 = findPlaceItem(v125, pos);
        if (itemB == null || item125 == null) {
            issues.add("missing 0x0F Place at (" + pos + ") for " + label);
        } else if (!itemB.equals(item125)) {
            issues.add("WR-14: " + label + " (" + pos + ") b1.7.3 item=" + itemB
                    + " vs 1.2.5 item=" + item125);
        }
    }

    private static String findPlaceItem(Path trace, String pos) throws IOException {
        for (String line : CrossCheckModel.readLines(trace)) {
            Matcher m = PLACE_ITEM.matcher(line);
            if (m.find() && pos.equals(m.group(1))) {
                return m.group(3);
            }
        }
        return null;
    }

    private static boolean hasLineContaining(Path file, String needle) throws IOException {
        for (String line : CrossCheckModel.readLines(file)) {
            if (line.contains(needle)) {
                return true;
            }
        }
        return false;
    }
}
