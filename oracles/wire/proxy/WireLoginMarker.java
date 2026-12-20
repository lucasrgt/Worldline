import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Isolated wire experiment: the Beta hostname, world, client and server stay the same. */
final class WireLoginMarker {
  interface Capture { WireRunner.SessionRun run(String tag) throws Exception; }

  private WireLoginMarker() {}

  static WireDecoder.FramedPacket mark(WireDecoder.FramedPacket frame, int seq) throws IOException {
    byte[] raw = frame.rawBytes.clone();
    // id, version, u16 username length, UTF-16BE username, i64 mapSeed, i8 dimension.
    if (raw.length < 16 || raw[0] != 1 || ByteBuffer.wrap(raw).getInt(1) != 14
        || raw.length != 16 + 2 * Short.toUnsignedInt(ByteBuffer.wrap(raw).getShort(5)))
      throw new IOException("unexpected Protocol 14 login layout");
    int offset = raw.length - 9;
    if (ByteBuffer.wrap(raw).getLong(offset) != 0 || raw[raw.length - 1] != 0)
      throw new IOException("the control client already uses the login seed or dimension");
    System.arraycopy("LAZULI01".getBytes(StandardCharsets.US_ASCII), 0, raw, offset, 8);
    var rec = new WireDecoder.RecordingStream(new ByteArrayInputStream(raw));
    WireDecoder.FramedPacket sent = WireDecoder.readNext(rec, new DataInputStream(rec), WireDecoder.C2S, seq, 0);
    if (sent == null || !Arrays.equals(sent.rawBytes, raw)) throw new IOException("modified login did not reframe");
    return sent;
  }

  static void prove(Path out, WireEvidence.Frozen frozen, Capture capture) throws Exception {
    Files.createDirectories(out);
    var first = capture.run("login-control");
    var repeat = capture.run("login-repeat");
    var marked = capture.run("login-marked");
    var diagnostics = new ArrayList<String>();
    for (var session : List.of(first, repeat, marked)) {
      if (!session.proxyErrors().isEmpty()) diagnostics.add("proxy: " + session.proxyErrors());
      if (!frozen.state().equals(session.clientState())) diagnostics.add("client state differs from frozen");
    }
    if (!frozen.trace().equals(first.norm().traceText) || !frozen.trace().equals(repeat.norm().traceText))
      diagnostics.add("unmarked control trace differs from frozen");
    for (String direction : List.of(WireDecoder.C2S, WireDecoder.S2C)) {
      var base = stream(first, direction);
      var control = stream(repeat, direction);
      var changed = stream(marked, direction);
      report(out, "control", direction, base);
      report(out, "repeat", direction, control);
      report(out, "marked", direction, changed);
      compare(direction, base, control, false, diagnostics);
      compare(direction, base, changed, true, diagnostics);
    }
    String verdict = diagnostics.isEmpty() ? "PASS" : "DIFFERENT";
    Files.writeString(out.resolve("verdict.txt"), verdict + "\n" + String.join("\n", diagnostics));
    if (!diagnostics.isEmpty()) throw new IllegalStateException("login marker: " + diagnostics);
    System.out.println("WIRE_LOGIN_MARKER=PASS packets=" + marked.rawPackets().size());
  }

  private static List<WirePacket> stream(WireRunner.SessionRun run, String dir) {
    return run.rawPackets().stream().filter(p -> dir.equals(p.direction()))
        .sorted(java.util.Comparator.comparingInt(WirePacket::dirSeq)).toList();
  }

  private static void compare(String dir, List<WirePacket> base, List<WirePacket> test,
      boolean marked, List<String> diagnostics) {
    int changedLogins = 0;
    String label = (marked ? "marked " : "repeat ") + dir;
    if (base.size() != test.size()) diagnostics.add(label + " frames " + base.size() + " -> " + test.size());
    for (int i = 0; i < Math.min(base.size(), test.size()); i++) {
      WirePacket a = base.get(i), b = test.get(i);
      if (a.rawSha256().equals(b.rawSha256())) continue;
      if (marked && WireDecoder.C2S.equals(dir) && a.packetId() == 1 && b.packetId() == 1) {
        changedLogins++;
      } else {
        diagnostics.add(label + " first raw difference at frame " + (i + 1) + " " + a.name() + "/" + b.name());
        break;
      }
    }
    if (marked && WireDecoder.C2S.equals(dir) && changedLogins != 1)
      diagnostics.add("expected one modified C2S login, found " + changedLogins);
  }

  private static void report(Path out, String name, String direction, List<WirePacket> stream) throws IOException {
    var rows = new ArrayList<String>();
    for (var p : stream) rows.add(p.dirSeq() + "\t" + p.name() + "\t" + p.rawLength() + "\t" + p.rawSha256());
    Files.writeString(out.resolve(name + "-" + direction + ".tsv"),
        rows.isEmpty() ? "" : String.join("\n", rows) + "\n", StandardCharsets.UTF_8);
  }
}
