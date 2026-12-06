import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Verifies frozen wire-transcript packet-direction coverage against the official Beta 1.7.3 and
 * Minecraft 1.2.5 {@code Packet.<clinit>} bytecode tables, the domain PINs, and the grow-only
 * {@code gate/architecture/ratchets.properties} floors.
 */
public final class WireCensusCheck {
    private static final Pattern TRACE_LINE =
            Pattern.compile("^(?:C\\d+:)?(C2S|S2C)\\s+\\d+\\s+0x([0-9A-Fa-f]{2})\\b");
    private static final String REGISTER_DESC = "(IZZLjava/lang/Class;)V";
    private static final GameSpec B173 = new GameSpec(
            "b1.7.3", "evidence/b1.7.3/vanilla/wire/PIN", "vanilla/wire",
            "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties",
                    "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties",
            "gt", "ki", 71,
            List.of("evidence/b1.7.3/vanilla/wire/session.trace",
                    "evidence/b1.7.3/vanilla/wire/multi/session.trace",
                    "evidence/b1.7.3/vanilla/wire/rare/session.trace",
                    "evidence/b1.7.3/vanilla/wire/rare-multi/session.trace"),
            Set.of("C2S:00", "S2C:00", "S2C:0A", "S2C:0B", "S2C:0C", "C2S:1B", "S2C:1E"));
    private static final GameSpec MC125 = new GameSpec(
            "1.2.5", "evidence/1.2.5/vanilla/wire/PIN", "1.2.5/vanilla/wire",
            "games/1.2.5/artifacts/minecraft-1.2.5-server.properties",
                    "games/1.2.5/artifacts/minecraft-1.2.5-client.properties",
            "lx", "abs", 85,
            List.of("evidence/1.2.5/vanilla/wire/session.trace",
                    "evidence/1.2.5/vanilla/wire/multi/session.trace",
                    "evidence/1.2.5/vanilla/wire/rare/session.trace",
                    "evidence/1.2.5/vanilla/wire/rare-multi/session.trace"),
            Set.of("S2C:0A", "S2C:0B", "S2C:0C", "S2C:1E", "S2C:6B", "C2S:FA", "S2C:FA"));

    private WireCensusCheck() { }

    public static void main(String[] arguments) {
        try {
            if (arguments.length > 0) {
                throw new IllegalArgumentException("usage: WireCensusCheck");
            }
            String summary = execute(Path.of("").toAbsolutePath().normalize());
            System.out.println("  wire census: " + summary);
        } catch (Exception error) {
            System.err.println("wire census check failed: " + error.getMessage());
            System.exit(1);
        }
    }

    static String execute(Path root) throws IOException {
        Properties policy = StrictProperties.load(root.resolve(RatchetCheck.POLICY));
        List<String> problems = new ArrayList<>();
        List<String> parts = new ArrayList<>();
        for (GameSpec spec : List.of(B173, MC125)) {
            parts.add(checkGame(root, policy, spec, problems));
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException(String.join("; ", problems));
        }
        return String.join(", ", parts);
    }

    private static String checkGame(Path root, Properties policy, GameSpec spec,
            List<String> problems) throws IOException {
        Set<String> registered = readRegistered(root, spec, problems);
        Set<String> seen = readTraces(root, spec.traces(), problems);
        Set<String> vanillaSeen = new TreeSet<>(seen);
        if (registered != null) {
            vanillaSeen.retainAll(registered);
            Set<String> missing = new TreeSet<>(registered);
            missing.removeAll(vanillaSeen);
            if (!spec.unreachable().containsAll(missing)) {
                missing.removeAll(spec.unreachable());
                problems.add(spec.game() + " missing reachable packet-dirs: " + missing);
            }
        }
        int total = registered != null ? registered.size() : spec.expectedTotal();
        int covered = vanillaSeen.size();
        int reachableTotal = total - spec.unreachable().size();
        int reachableCovered = (int) vanillaSeen.stream()
                .filter(pair -> !spec.unreachable().contains(pair)).count();

        Properties pin = StrictProperties.load(root.resolve(spec.pinRel()));
        checkMetric(pin, policy, spec, "packet-dirs", covered, total, problems);
        checkMetric(pin, policy, spec, "reachable-packet-dirs", reachableCovered, reachableTotal, problems);
        return spec.game() + " " + covered + "/" + total
                + " (" + reachableCovered + "/" + reachableTotal + " reachable)";
    }

    private static void checkMetric(Properties pin, Properties policy, GameSpec spec, String metric,
            int covered, int total, List<String> problems) {
        String measured = pin.getProperty("coverage." + metric, "").trim();
        String expected = covered + "/" + total;
        if (!expected.equals(measured)) {
            problems.add(spec.pinRel() + " coverage." + metric + "=" + measured
                    + ", observed " + expected);
        }
        String pinFloorRaw = pin.getProperty("coverage.floor." + metric, "").trim();
        String ratchetRaw = policy.getProperty("coverage.floor." + spec.ratchetKey() + "@" + metric, "").trim();
        if (pinFloorRaw.isEmpty() || ratchetRaw.isEmpty()) {
            problems.add("missing floor for " + spec.ratchetKey() + "@" + metric);
            return;
        }
        double pinFloor = Double.parseDouble(pinFloorRaw);
        double ratchetFloor = Double.parseDouble(ratchetRaw);
        double pct = 100.0 * covered / Math.max(1, total);
        if (pinFloor < ratchetFloor) {
            problems.add(spec.pinRel() + " coverage.floor." + metric + " (" + pinFloor
                    + ") below ratchet " + ratchetFloor);
        }
        if (pct < pinFloor || pct < ratchetFloor) {
            problems.add(spec.game() + " " + metric + " (" + pct + "%) below floor "
                    + Math.max(pinFloor, ratchetFloor));
        }
    }

    private static Set<String> readTraces(Path root, List<String> relPaths,
            List<String> problems) throws IOException {
        Set<String> seen = new TreeSet<>();
        for (String rel : relPaths) {
            Path path = root.resolve(rel);
            if (!Files.isRegularFile(path)) {
                problems.add("missing frozen wire trace: " + rel);
                continue;
            }
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                Matcher m = TRACE_LINE.matcher(line);
                if (m.find()) {
                    seen.add(m.group(1) + ":" + m.group(2).toUpperCase());
                }
            }
        }
        return seen;
    }

    private static Set<String> readRegistered(Path root, GameSpec spec,
            List<String> problems) throws IOException {
        Path serverJar = resolveJar(root, spec.serverProp());
        Path clientJar = resolveJar(root, spec.clientProp());
        if (serverJar == null || clientJar == null) {
            return null;
        }
        Set<String> serverSet = extractPackets(serverJar, spec.serverPacket(), spec.game(), problems);
        Set<String> clientSet = extractPackets(clientJar, spec.clientPacket(), spec.game(), problems);
        if (!serverSet.equals(clientSet)) {
            problems.add(spec.game() + " server/client Packet tables differ");
        }
        if (serverSet.size() != spec.expectedTotal()) {
            problems.add(spec.game() + " Packet table size " + serverSet.size()
                    + ", expected " + spec.expectedTotal());
        }
        if (!serverSet.containsAll(spec.unreachable())) {
            problems.add(spec.game() + " Packet table missing expected unreachable entries");
        }
        return serverSet;
    }

    private static Path resolveJar(Path root, String propRel) throws IOException {
        Path propPath = root.resolve(propRel);
        if (!Files.isRegularFile(propPath)) {
            return null;
        }
        String localPath = StrictProperties.load(propPath).getProperty("local.path", "").trim();
        if (localPath.isEmpty()) {
            return null;
        }
        Path jar = root.resolve(localPath);
        return Files.isRegularFile(jar) ? jar : null;
    }

    private static Set<String> extractPackets(Path jar, String packetClass, String game,
            List<String> problems) throws IOException {
        Set<String> pairs = new LinkedHashSet<>();
        SubsystemClassFile.ClassInfo info = SubsystemClassFile.readJar(jar).get(packetClass);
        if (info == null) {
            problems.add(game + " missing Packet class " + packetClass + " in " + jar.getFileName());
            return pairs;
        }
        SubsystemClassFile.MethodInfo clinit = info.methods().stream()
                .filter(m -> "<clinit>".equals(m.name())).findFirst().orElse(null);
        if (clinit == null) {
            problems.add(game + " Packet class " + packetClass + " lacks <clinit>");
            return pairs;
        }
        List<SubsystemClassFile.Insn> insns = clinit.insns();
        for (int i = 3; i < insns.size(); i++) {
            SubsystemClassFile.Insn call = insns.get(i);
            if (!call.isInvoke() || !packetClass.equals(call.owner())
                    || !REGISTER_DESC.equals(call.desc())) {
                continue;
            }
            SubsystemClassFile.Insn idInsn = insns.get(i - 3);
            SubsystemClassFile.Insn s2cInsn = insns.get(i - 2);
            SubsystemClassFile.Insn c2sInsn = insns.get(i - 1);
            if (!idInsn.isIntConst() || !s2cInsn.isIntConst() || !c2sInsn.isIntConst()) {
                problems.add(game + " non-constant Packet registration at pc " + call.pc());
                continue;
            }
            String hex = String.format("%02X", idInsn.intVal() & 0xFF);
            if (s2cInsn.intVal() != 0) {
                pairs.add("S2C:" + hex);
            }
            if (c2sInsn.intVal() != 0) {
                pairs.add("C2S:" + hex);
            }
        }
        return pairs;
    }

    private record GameSpec(String game, String pinRel, String ratchetKey, String serverProp,
            String clientProp, String serverPacket, String clientPacket, int expectedTotal,
            List<String> traces, Set<String> unreachable) { }
}
