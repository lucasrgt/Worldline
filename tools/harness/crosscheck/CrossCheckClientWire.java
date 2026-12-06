import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Axis 3 (packets): the packet sequence the client lockstep's connect-mode client saw against the
 * wire oracle's b1.7.3 single-client transcript, over the start both sessions share (the wire
 * fixture, the wire seeds, the player WirePlayer, and the wire client's inputs through its walk,
 * dig, place and 2x2 craft clicks). The client side is the published {@code mp-wire-login.net};
 * both runs use the wire barrier and click at the vanilla input point, so the ticks must agree
 * too.
 *
 * <p>Tick axes: the wire's {@code t=} is the server tick whose STEP (client to server) or reply
 * (server to client) covers the packet. A server-to-client packet of wire tick T is handled in
 * client tick T + 1; a client-to-server packet the writer takes in client tick K reaches the
 * socket at the next wake and is covered by STEP K + 1. The wire normalizer drops non-player
 * tracker motion (0x1E-0x23, rule N6) and collapses consecutive Flying packets (N5); the client
 * side is normalized the same way before the comparison.
 */
final class CrossCheckClientWire {
    static final String NET = "evidence/b1.7.3/vanilla/client-simulation/connect/mp-wire-login.net";
    static final String WIRE = "evidence/b1.7.3/vanilla/wire/session.trace";
    private static final Pattern WIRE_LINE =
            Pattern.compile("^(C2S|S2C) \\d+ (0x[0-9A-F]{2}) .* t=(\\d+) raw_sha256=");

    private CrossCheckClientWire() {
    }

    static CrossCheckModel.CheckResult run(Path root) throws IOException {
        return compare(CrossCheckModel.readLines(root.resolve(NET)), CrossCheckModel.readLines(root.resolve(WIRE)));
    }

    static CrossCheckModel.CheckResult compare(List<String> net, List<String> wire) {
        List<String> clientS2c = new ArrayList<>(), clientC2s = new ArrayList<>();
        int last = 0;
        for (String line : net) {
            String[] part = line.split(" ");
            if (part.length != 4)
                continue;
            int tick = Integer.parseInt(part[0]), id = Integer.parseInt(part[2].substring(2), 16);
            last = Math.max(last, tick);
            if (part[1].equals("<") && (id < 0x1E || id > 0x23))
                clientS2c.add((tick - 1) + " " + part[2]);
            else if (part[1].equals(">") && !(id == 0x0A && !clientC2s.isEmpty()
                    && clientC2s.get(clientC2s.size() - 1).endsWith(" 0x0A")))
                clientC2s.add((tick + 1) + " " + part[2]);
        }
        List<String> wireS2c = new ArrayList<>(), wireC2s = new ArrayList<>();
        for (String line : wire) {
            Matcher m = WIRE_LINE.matcher(line);
            if (!m.find())
                continue;
            int t = Integer.parseInt(m.group(3));
            if (m.group(1).equals("S2C") && t <= last - 1)
                wireS2c.add(t + " " + m.group(2));
            else if (m.group(1).equals("C2S") && t <= last + 1)
                wireC2s.add(t + " " + m.group(2));
        }
        List<String> issues = new ArrayList<>();
        if (last == 0)
            issues.add(NET + " holds no packets");
        difference("server to client", clientS2c, wireS2c, issues);
        difference("client to server", clientC2s, wireC2s, issues);
        return new CrossCheckModel.CheckResult("packets.client-connect-vs-wire-login", "packets",
                "client-simulation connect mode vs wire (b1.7.3 single)", NET + "; " + WIRE,
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? clientS2c.size() + " server-to-client and " + clientC2s.size()
                        + " client-to-server packets agree in id and tick over client ticks 1-" + last
                        : String.join("; ", issues));
    }

    private static void difference(String direction, List<String> client, List<String> wire, List<String> issues) {
        for (int i = 0; i < Math.max(client.size(), wire.size()); i++) {
            String a = i < client.size() ? client.get(i) : "-", b = i < wire.size() ? wire.get(i) : "-";
            if (!a.equals(b)) {
                issues.add(direction + " packet " + (i + 1) + ": client " + a + ", wire " + b);
                return;
            }
        }
    }
}
