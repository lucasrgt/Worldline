import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.Deflater;

/**
 * Self-test proving {@link WireDecoder} frames and decodes all 57 vanilla Beta 1.7.3 packet IDs,
 * opaque {@code 0xE6} (ModLoaderMP) and {@code 0xFE} (ServerListPing), and explicitly flags
 * unknown packet IDs and disallowed directions.
 */
public final class WireCodecSelfTest {
  private WireCodecSelfTest() {
  }

  public static void main(String[] arguments) throws IOException {
    run();
  }

  public static void run() throws IOException {
    verifyCandidateTick();
    Set<Integer> testedIds = new HashSet<>();
    testSimpleIds(testedIds);
    testEntityIds(testedIds);
    testWorldAndWindowIds(testedIds);
    testExtensionsAndUnknown(testedIds);
    if (testedIds.size() != 59) {
      throw new IllegalStateException("expected 59 known packet IDs tested, got " + testedIds.size());
    }
    System.out.println("  wire codec self-test: passed (57 vanilla + 0xE6 + 0xFE + unknown/dir)");
  }

  private static void verifyCandidateTick() {
    if (WireClientTimeout.resolve(null, null, null) != 120
        || WireClientTimeout.resolve(null, null, "180") != 180
        || WireClientTimeout.resolve(null, "240", "180") != 240
        || WireClientTimeout.resolve(45, "240", "180") != 45)
      throw new IllegalStateException("wire client timeout resolution drifted");
    if (!WireServerHandle.externalCommand("candidate", 0).equals(List.of("candidate"))
        || !WireServerHandle.externalCommand("candidate", 12001).equals(List.of("candidate", "--step-port", "12001")))
      throw new IllegalStateException("external server command lost its control port");
    String packet = "S2C 0x00 t=1 raw_sha256=abc\n";
    var frozen = new WireEvidence.Frozen(packet, "", "state\n", "");
    var norm = new WireNormalizer.Result(packet.replace("t=1", "t=2"), "", 1, 0, 0, 0);
    var delayed = new WireRunner.SessionRun(List.of(), norm, frozen.state(), List.of());
    if (WireDiff.candidateReport("stepped", frozen, delayed, true).passed
        || !WireDiff.candidateReport("free", frozen, delayed, false).passed)
      throw new IllegalStateException("candidate clock-axis comparison drifted");
  }

  private static void testSimpleIds(Set<Integer> seen) throws IOException {
    check(seen, WireDecoder.C2S, 0x00, w -> {});
    check(seen, WireDecoder.C2S, 0x01, w -> { w.writeInt(14); str(w, "P"); w.writeLong(1L); w.writeByte(0); });
    check(seen, WireDecoder.S2C, 0x01, w -> { w.writeInt(7); str(w, ""); w.writeLong(9L); w.writeByte(0); });
    check(seen, WireDecoder.C2S, 0x02, w -> str(w, "P"));
    check(seen, WireDecoder.S2C, 0x03, w -> str(w, "hi"));
    check(seen, WireDecoder.S2C, 0x04, w -> w.writeLong(6000L));
    check(seen, WireDecoder.S2C, 0x05, w -> { w.writeInt(7); w.writeShort(0); w.writeShort(1); w.writeShort(0); });
    check(seen, WireDecoder.S2C, 0x06, w -> { w.writeInt(1); w.writeInt(64); w.writeInt(2); });
    check(seen, WireDecoder.C2S, 0x07, w -> { w.writeInt(7); w.writeInt(8); w.writeByte(1); });
    check(seen, WireDecoder.S2C, 0x08, w -> w.writeShort(20));
    check(seen, WireDecoder.S2C, 0x09, w -> w.writeByte(-1));
    check(seen, WireDecoder.C2S, 0x0A, w -> w.writeByte(1));
    check(seen, WireDecoder.C2S, 0x0B, w -> {
      w.writeDouble(1); w.writeDouble(64); w.writeDouble(65.62); w.writeDouble(2); w.writeByte(1);
    });
    check(seen, WireDecoder.C2S, 0x0C, w -> { w.writeFloat(90f); w.writeFloat(0f); w.writeByte(1); });
    check(seen, WireDecoder.S2C, 0x0D, w -> {
      w.writeDouble(1); w.writeDouble(65.62); w.writeDouble(64); w.writeDouble(2);
      w.writeFloat(0f); w.writeFloat(0f); w.writeByte(0);
    });
    check(seen, WireDecoder.C2S, 0x0E, w -> {
      w.writeByte(0); w.writeInt(2); w.writeByte(70); w.writeInt(0); w.writeByte(4);
    });
    check(seen, WireDecoder.C2S, 0x0F, w -> {
      w.writeInt(2); w.writeByte(69); w.writeInt(0); w.writeByte(1);
      w.writeShort(4); w.writeByte(1); w.writeShort(0);
    });
    check(seen, WireDecoder.C2S, 0x10, w -> w.writeShort(2));
    check(seen, WireDecoder.S2C, 0x11, w -> {
      w.writeInt(7); w.writeByte(0); w.writeInt(1); w.writeByte(70); w.writeInt(2);
    });
    check(seen, WireDecoder.C2S, 0x12, w -> { w.writeInt(7); w.writeByte(1); });
    check(seen, WireDecoder.C2S, 0x13, w -> { w.writeInt(7); w.writeByte(1); });
  }

  private static void testEntityIds(Set<Integer> seen) throws IOException {
    check(seen, WireDecoder.S2C, 0x14, w -> {
      w.writeInt(9); str(w, "Peer"); w.writeInt(32); w.writeInt(2240); w.writeInt(32);
      w.writeByte(0); w.writeByte(0); w.writeShort(276);
    });
    check(seen, WireDecoder.S2C, 0x15, w -> {
      w.writeInt(10); w.writeShort(3); w.writeByte(1); w.writeShort(0);
      w.writeInt(64); w.writeInt(2240); w.writeInt(16); w.writeByte(1); w.writeByte(2); w.writeByte(3);
    });
    check(seen, WireDecoder.S2C, 0x16, w -> { w.writeInt(10); w.writeInt(7); });
    check(seen, WireDecoder.S2C, 0x17, w -> {
      w.writeInt(11); w.writeByte(60); w.writeInt(0); w.writeInt(2240); w.writeInt(0);
      w.writeInt(7); w.writeShort(10); w.writeShort(20); w.writeShort(30);
    });
    check(seen, WireDecoder.S2C, 0x18, w -> {
      w.writeInt(12); w.writeByte(90); w.writeInt(0); w.writeInt(2240); w.writeInt(96);
      w.writeByte(0); w.writeByte(0);
      w.writeByte(0); w.writeByte(0); w.writeByte(127);
    });
    check(seen, WireDecoder.S2C, 0x19, w -> {
      w.writeInt(13); str(w, "Kebab"); w.writeInt(1); w.writeInt(70); w.writeInt(2); w.writeInt(1);
    });
    check(seen, WireDecoder.C2S, 0x1B, w -> {
      w.writeFloat(0); w.writeFloat(1); w.writeFloat(0); w.writeFloat(0);
      w.writeBoolean(false); w.writeBoolean(true);
    });
    check(seen, WireDecoder.S2C, 0x1C, w -> { w.writeInt(12); w.writeShort(1); w.writeShort(2); w.writeShort(3); });
    check(seen, WireDecoder.S2C, 0x1D, w -> w.writeInt(12));
    check(seen, WireDecoder.S2C, 0x1E, w -> w.writeInt(12));
    check(seen, WireDecoder.S2C, 0x1F, w -> { w.writeInt(12); w.writeByte(1); w.writeByte(0); w.writeByte(-1); });
    check(seen, WireDecoder.S2C, 0x20, w -> { w.writeInt(12); w.writeByte(10); w.writeByte(20); });
    check(seen, WireDecoder.S2C, 0x21, w -> {
      w.writeInt(12); w.writeByte(1); w.writeByte(0); w.writeByte(1); w.writeByte(10); w.writeByte(20);
    });
    check(seen, WireDecoder.S2C, 0x22, w -> {
      w.writeInt(12); w.writeInt(32); w.writeInt(2240); w.writeInt(96); w.writeByte(0); w.writeByte(0);
    });
    check(seen, WireDecoder.S2C, 0x26, w -> { w.writeInt(12); w.writeByte(2); });
    check(seen, WireDecoder.S2C, 0x27, w -> { w.writeInt(7); w.writeInt(-1); });
    check(seen, WireDecoder.S2C, 0x28, w -> {
      w.writeInt(12); w.writeByte((5 << 5) | 1); w.writeShort(1); w.writeByte(1); w.writeShort(0);
      w.writeByte((6 << 5) | 2); w.writeInt(1); w.writeInt(2); w.writeInt(3); w.writeByte(127);
    });
  }

  private static void testWorldAndWindowIds(Set<Integer> seen) throws IOException {
    check(seen, WireDecoder.S2C, 0x32, w -> { w.writeInt(0); w.writeInt(0); w.writeByte(1); });
    byte[] chunkRaw = new byte[2 * 2 * 2 * 5 / 2];
    chunkRaw[0] = 1;
    byte[] comp = deflate(chunkRaw);
    WirePacket chunkPkt = check(seen, WireDecoder.S2C, 0x33, w -> {
      w.writeInt(0); w.writeShort(0); w.writeInt(0);
      w.writeByte(1); w.writeByte(1); w.writeByte(1);
      w.writeInt(comp.length); w.write(comp);
    });
    if (chunkPkt.chunkDecompLen() != chunkRaw.length || chunkPkt.chunkDecompSha() == null) {
      throw new IllegalStateException("MapChunk decompression metadata missing");
    }
    check(seen, WireDecoder.S2C, 0x34, w -> {
      w.writeInt(0); w.writeInt(0); w.writeShort(1); w.writeShort(0x1246); w.writeByte(4); w.writeByte(0);
    });
    check(seen, WireDecoder.S2C, 0x35, w -> {
      w.writeInt(3); w.writeByte(70); w.writeInt(0); w.writeByte(4); w.writeByte(0);
    });
    check(seen, WireDecoder.S2C, 0x36, w -> {
      w.writeInt(0); w.writeShort(70); w.writeInt(0); w.writeByte(0); w.writeByte(12);
    });
    check(seen, WireDecoder.S2C, 0x3C, w -> {
      w.writeDouble(0); w.writeDouble(70); w.writeDouble(0); w.writeFloat(4f);
      w.writeInt(1); w.writeByte(1); w.writeByte(0); w.writeByte(-1);
    });
    check(seen, WireDecoder.S2C, 0x3D, w -> {
      w.writeInt(1003); w.writeInt(1); w.writeByte(70); w.writeInt(2); w.writeInt(0);
    });
    check(seen, WireDecoder.S2C, 0x46, w -> w.writeByte(1));
    check(seen, WireDecoder.S2C, 0x47, w -> {
      w.writeInt(99); w.writeByte(1); w.writeInt(0); w.writeInt(2240); w.writeInt(0);
    });
    check(seen, WireDecoder.S2C, 0x64, w -> {
      w.writeByte(1); w.writeByte(1); w.writeUTF("Crafting"); w.writeByte(9);
    });
    check(seen, WireDecoder.C2S, 0x65, w -> w.writeByte(1));
    check(seen, WireDecoder.C2S, 0x66, w -> {
      w.writeByte(0); w.writeShort(36); w.writeByte(0); w.writeShort(1); w.writeBoolean(false);
      w.writeShort(-1);
    });
    check(seen, WireDecoder.S2C, 0x67, w -> {
      w.writeByte(0); w.writeShort(0); w.writeShort(5); w.writeByte(4); w.writeShort(0);
    });
    check(seen, WireDecoder.S2C, 0x68, w -> {
      w.writeByte(0); w.writeShort(2); w.writeShort(-1);
      w.writeShort(3); w.writeByte(1); w.writeShort(0);
    });
    check(seen, WireDecoder.S2C, 0x69, w -> { w.writeByte(1); w.writeShort(0); w.writeShort(100); });
    check(seen, WireDecoder.S2C, 0x6A, w -> { w.writeByte(0); w.writeShort(1); w.writeByte(1); });
    check(seen, WireDecoder.C2S, 0x82, w -> {
      w.writeInt(0); w.writeShort(70); w.writeInt(0);
      str(w, "a"); str(w, "b"); str(w, "c"); str(w, "d");
    });
    check(seen, WireDecoder.S2C, 0x83, w -> {
      w.writeShort(358); w.writeShort(0); w.writeByte(2); w.writeByte(1); w.writeByte(2);
    });
    check(seen, WireDecoder.S2C, 0xC8, w -> { w.writeInt(1000); w.writeByte(1); });
    check(seen, WireDecoder.C2S, 0xFF, w -> str(w, "Quitting"));
  }

  private static void testExtensionsAndUnknown(Set<Integer> seen) throws IOException {
    WirePacket mlmp = check(seen, WireDecoder.C2S, 0xE6, w -> {
      w.writeInt(42); w.writeInt(7);
      w.writeInt(1); w.writeInt(99);
      w.writeInt(1); w.writeFloat(1.5f);
      w.writeInt(1); w.writeInt(2); w.writeByte('o'); w.writeByte('k');
    });
    if (!mlmp.rawFields().startsWith("opaque modId=42")) {
      throw new IllegalStateException("unexpected 0xE6 decode: " + mlmp.rawFields());
    }
    WirePacket ping = check(seen, WireDecoder.C2S, 0xFE, w -> {});
    if (!ping.rawFields().startsWith("opaque ")) {
      throw new IllegalStateException("unexpected 0xFE decode: " + ping.rawFields());
    }
    WirePacket unk = decode(WireDecoder.S2C, 0x99, w -> {});
    if (!unk.unknown() || !unk.name().equals("UNKNOWN_0x99")) {
      throw new IllegalStateException("unknown packet not flagged: " + unk);
    }
    WirePacket badDir = decode(WireDecoder.S2C, 0x0E, w -> {});
    if (!badDir.unknown() || !badDir.name().equals("BAD_DIR_0x0E")) {
      throw new IllegalStateException("disallowed direction not flagged: " + badDir);
    }
  }

  private interface Writer {
    void write(DataOutputStream out) throws IOException;
  }

  private static WirePacket check(Set<Integer> seen, String dir, int id, Writer writer)
      throws IOException {
    WirePacket pkt = decode(dir, id, writer);
    if (pkt.unknown()) {
      throw new IllegalStateException("known packet flagged unknown: " + pkt);
    }
    seen.add(id);
    return pkt;
  }

  private static WirePacket decode(String dir, int id, Writer writer) throws IOException {
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    DataOutputStream dos = new DataOutputStream(baos);
    dos.writeByte(id);
    writer.write(dos);
    dos.flush();
    byte[] bytes = baos.toByteArray();
    WireDecoder.RecordingStream rec =
        new WireDecoder.RecordingStream(new ByteArrayInputStream(bytes));
    DataInputStream dis = new DataInputStream(rec);
    WireDecoder.FramedPacket framed = WireDecoder.readNext(rec, dis, dir, 1, 1);
    if (framed == null || framed.rawBytes.length != bytes.length) {
      throw new IllegalStateException("frame length mismatch for " + WirePacket.hexId(id));
    }
    return framed.packet;
  }

  private static void str(DataOutputStream out, String s) throws IOException {
    out.writeShort(s.length());
    out.writeChars(s);
  }

  private static byte[] deflate(byte[] raw) {
    Deflater def = new Deflater();
    def.setInput(raw);
    def.finish();
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buf = new byte[256];
    while (!def.finished()) {
      out.write(buf, 0, def.deflate(buf));
    }
    def.end();
    return out.toByteArray();
  }
}
