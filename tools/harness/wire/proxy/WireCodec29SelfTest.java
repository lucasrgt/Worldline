import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

/**
 * Self-test proving {@link WireDecoder29} frames and decodes all 68 vanilla Minecraft 1.2.5
 * Protocol 29 packet IDs (including Anvil {@code 0x33}, 4-byte {@code 0x34}, conditional GZIP
 * NBT item stacks, {@code 0xFA} CustomPayload, and {@code 0xFE} ServerListPing), and explicitly
 * flags removed/unknown packet IDs and disallowed directions.
 */
public final class WireCodec29SelfTest {
  private WireCodec29SelfTest() {
  }

  public static void run() throws IOException {
    Set<Integer> tested = new HashSet<>();
    testCoreIds(tested);
    testEntityIds(tested);
    testWorldAndWindowIds(tested);
    testExtensionsAndFaults(tested);
    if (tested.size() != 68) {
      throw new IllegalStateException("expected 68 Protocol 29 IDs tested, got " + tested.size());
    }
    int dmgCount = 0;
    for (int id = 0; id < 4096; id++) {
      if (WireDecoder29.isDamageableItem(id)) {
        dmgCount++;
      }
    }
    if (dmgCount != 49) {
      throw new IllegalStateException("expected 49 damageable item IDs, got " + dmgCount);
    }
    System.out.println("  wire codec 29 self-test: passed (68 vanilla + 0xFA + 0xFE + NBT + faults)");
  }

  private static void testCoreIds(Set<Integer> seen) throws IOException {
    check(seen, WireDecoder.C2S, 0x00, w -> w.writeInt(12345));
    check(seen, WireDecoder.C2S, 0x01, w -> {
      w.writeInt(29); str(w, "WirePlayer"); str(w, "default");
      w.writeInt(0); w.writeInt(0); w.writeByte(1); w.writeByte(0); w.writeByte(20);
    });
    check(seen, WireDecoder.S2C, 0x01, w -> {
      w.writeInt(7); str(w, ""); str(w, "default");
      w.writeInt(0); w.writeInt(0); w.writeByte(1); w.writeByte(0); w.writeByte(20);
    });
    check(seen, WireDecoder.C2S, 0x02, w -> str(w, "WirePlayer;127.0.0.1:25565"));
    check(seen, WireDecoder.C2S, 0x03, w -> str(w, "hello 1.2.5"));
    check(seen, WireDecoder.S2C, 0x03, w -> str(w, "x".repeat(200)));
    check(seen, WireDecoder.S2C, 0x04, w -> w.writeLong(6000L));
    check(seen, WireDecoder.S2C, 0x05, w -> {
      w.writeInt(7); w.writeShort(0); w.writeShort(272); w.writeShort(0);
    });
    check(seen, WireDecoder.S2C, 0x06, w -> { w.writeInt(8); w.writeInt(70); w.writeInt(8); });
    check(seen, WireDecoder.C2S, 0x07, w -> { w.writeInt(7); w.writeInt(8); w.writeByte(1); });
    check(seen, WireDecoder.S2C, 0x08, w -> { w.writeShort(20); w.writeShort(18); w.writeFloat(5f); });
    check(seen, WireDecoder.S2C, 0x09, w -> {
      w.writeInt(-1); w.writeByte(1); w.writeByte(0); w.writeShort(256); str(w, "default");
    });
    check(seen, WireDecoder.C2S, 0x0A, w -> w.writeByte(1));
    check(seen, WireDecoder.C2S, 0x0B, w -> {
      w.writeDouble(8.5); w.writeDouble(70); w.writeDouble(71.62); w.writeDouble(8.5);
      w.writeByte(1);
    });
    check(seen, WireDecoder.C2S, 0x0C, w -> { w.writeFloat(90f); w.writeFloat(0f); w.writeByte(1); });
    check(seen, WireDecoder.S2C, 0x0D, w -> {
      w.writeDouble(8.5); w.writeDouble(71.62); w.writeDouble(70); w.writeDouble(8.5);
      w.writeFloat(0f); w.writeFloat(0f); w.writeByte(0);
    });
    check(seen, WireDecoder.C2S, 0x0E, w -> {
      w.writeByte(0); w.writeInt(10); w.writeByte(70); w.writeInt(8); w.writeByte(4);
    });
    byte[] gzNbt = gzip(new byte[] { 10, 0, 0, 0 });
    WirePacket place = check(seen, WireDecoder.C2S, 0x0F, w -> {
      w.writeInt(10); w.writeByte(69); w.writeInt(8); w.writeByte(1);
      w.writeShort(276); w.writeByte(1); w.writeShort(0);
      w.writeShort(gzNbt.length); w.write(gzNbt);
    });
    if (!place.rawFields().contains("276:1:0:nbt(len=4,sha256=")) {
      throw new IllegalStateException("expected GZIP NBT decode in 0x0F: " + place.rawFields());
    }
    check(seen, WireDecoder.C2S, 0x10, w -> w.writeShort(1));
    check(seen, WireDecoder.S2C, 0x11, w -> {
      w.writeInt(7); w.writeByte(0); w.writeInt(7); w.writeByte(70); w.writeInt(4);
    });
    check(seen, WireDecoder.C2S, 0x12, w -> { w.writeInt(7); w.writeByte(1); });
    check(seen, WireDecoder.C2S, 0x13, w -> { w.writeInt(7); w.writeByte(4); });
  }

  private static void testEntityIds(Set<Integer> seen) throws IOException {
    check(seen, WireDecoder.S2C, 0x14, w -> {
      w.writeInt(9); str(w, "Peer"); w.writeInt(32); w.writeInt(2240); w.writeInt(32);
      w.writeByte(0); w.writeByte(0); w.writeShort(272);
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
    WirePacket potion = check(seen, WireDecoder.S2C, 0x17, w -> {
      w.writeInt(15); w.writeByte(73); w.writeInt(0); w.writeInt(2240); w.writeInt(0);
      w.writeInt(16386); w.writeShort(1); w.writeShort(2); w.writeShort(3);
    });
    if (!potion.rawFields().contains("thrower=16386 vel=(1,2,3)")) {
      throw new IllegalStateException("potion thrower should stay numeric damage: " + potion);
    }
    check(seen, WireDecoder.S2C, 0x18, w -> {
      w.writeInt(12); w.writeByte(120); w.writeInt(0); w.writeInt(2240); w.writeInt(96);
      w.writeByte(0); w.writeByte(0); w.writeByte(16);
      w.writeByte((2 << 5) | 16); w.writeInt(0); w.writeByte(127);
    });
    check(seen, WireDecoder.S2C, 0x19, w -> {
      w.writeInt(13); str(w, "Kebab"); w.writeInt(1); w.writeInt(70); w.writeInt(2); w.writeInt(1);
    });
    check(seen, WireDecoder.S2C, 0x1A, w -> {
      w.writeInt(14); w.writeInt(64); w.writeInt(2240); w.writeInt(64); w.writeShort(50);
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
    check(seen, WireDecoder.S2C, 0x23, w -> { w.writeInt(12); w.writeByte(-64); });
    check(seen, WireDecoder.S2C, 0x26, w -> { w.writeInt(12); w.writeByte(2); });
    check(seen, WireDecoder.S2C, 0x27, w -> { w.writeInt(7); w.writeInt(-1); });
    check(seen, WireDecoder.S2C, 0x28, w -> {
      w.writeInt(12); w.writeByte(0); w.writeByte(16); w.writeByte(127);
    });
    check(seen, WireDecoder.S2C, 0x29, w -> {
      w.writeInt(7); w.writeByte(1); w.writeByte(0); w.writeShort(3600);
    });
    check(seen, WireDecoder.S2C, 0x2A, w -> { w.writeInt(7); w.writeByte(1); });
    check(seen, WireDecoder.S2C, 0x2B, w -> { w.writeFloat(0.5f); w.writeShort(5); w.writeShort(55); });
  }

  private static void testWorldAndWindowIds(Set<Integer> seen) throws IOException {
    check(seen, WireDecoder.S2C, 0x32, w -> { w.writeInt(0); w.writeInt(0); w.writeByte(1); });
    byte[] rawAnvil = new byte[2048 * (5 * 2 + 1) + 256];
    rawAnvil[0] = 7;
    byte[] comp = deflate(rawAnvil);
    WirePacket chunk = check(seen, WireDecoder.S2C, 0x33, w -> {
      w.writeInt(0); w.writeInt(0); w.writeBoolean(true);
      w.writeShort(0x0003); w.writeShort(0x0001);
      w.writeInt(comp.length); w.writeInt(0); w.write(comp);
    });
    if (chunk.chunkDecompLen() != rawAnvil.length || chunk.chunkDecompSha() == null) {
      throw new IllegalStateException("Anvil 0x33 decomp metadata missing");
    }
    WirePacket multi = check(seen, WireDecoder.S2C, 0x34, w -> {
      w.writeInt(0); w.writeInt(0); w.writeShort(1); w.writeInt(4);
      w.writeShort(0x4846); w.writeShort((90 << 4) | 0);
    });
    if (!multi.rawFields().contains("4:70:8=90:0")) {
      throw new IllegalStateException("unexpected 0x34 decode: " + multi.rawFields());
    }
    check(seen, WireDecoder.S2C, 0x35, w -> {
      w.writeInt(4); w.writeByte(70); w.writeInt(8); w.writeByte(90); w.writeByte(0);
    });
    check(seen, WireDecoder.S2C, 0x36, w -> {
      w.writeInt(0); w.writeShort(70); w.writeInt(0); w.writeByte(0); w.writeByte(12);
    });
    check(seen, WireDecoder.S2C, 0x3C, w -> {
      w.writeDouble(0); w.writeDouble(70); w.writeDouble(0); w.writeFloat(4f);
      w.writeInt(1); w.writeByte(1); w.writeByte(0); w.writeByte(-1);
    });
    check(seen, WireDecoder.S2C, 0x3D, w -> {
      w.writeInt(2002); w.writeInt(8); w.writeByte(200); w.writeInt(8); w.writeInt(1);
    });
    check(seen, WireDecoder.S2C, 0x46, w -> { w.writeByte(3); w.writeByte(0); });
    check(seen, WireDecoder.S2C, 0x47, w -> {
      w.writeInt(99); w.writeByte(1); w.writeInt(0); w.writeInt(2240); w.writeInt(0);
    });
    check(seen, WireDecoder.S2C, 0x64, w -> {
      w.writeByte(1); w.writeByte(4); str(w, "Enchant"); w.writeByte(1);
    });
    check(seen, WireDecoder.C2S, 0x65, w -> w.writeByte(1));
    check(seen, WireDecoder.C2S, 0x66, w -> {
      w.writeByte(1); w.writeShort(0); w.writeByte(0); w.writeShort(1); w.writeBoolean(false);
      w.writeShort(272); w.writeByte(1); w.writeShort(0); w.writeShort(-1);
    });
    check(seen, WireDecoder.S2C, 0x67, w -> {
      w.writeByte(1); w.writeShort(0); w.writeShort(4); w.writeByte(8); w.writeShort(0);
    });
    check(seen, WireDecoder.S2C, 0x68, w -> {
      w.writeByte(0); w.writeShort(2);
      w.writeShort(-1);
      w.writeShort(284); w.writeByte(1); w.writeShort(1); w.writeShort(-1);
    });
    check(seen, WireDecoder.S2C, 0x69, w -> { w.writeByte(1); w.writeShort(0); w.writeShort(3); });
    check(seen, WireDecoder.S2C, 0x6A, w -> { w.writeByte(1); w.writeShort(1); w.writeByte(1); });
    check(seen, WireDecoder.C2S, 0x6B, w -> {
      w.writeShort(36); w.writeShort(3); w.writeByte(1); w.writeShort(0);
    });
    check(seen, WireDecoder.C2S, 0x6C, w -> { w.writeByte(1); w.writeByte(0); });
    check(seen, WireDecoder.C2S, 0x82, w -> {
      w.writeInt(0); w.writeShort(70); w.writeInt(0);
      str(w, "a"); str(w, "b"); str(w, "c"); str(w, "d");
    });
    check(seen, WireDecoder.S2C, 0x83, w -> {
      w.writeShort(358); w.writeShort(0); w.writeByte(2); w.writeByte(1); w.writeByte(2);
    });
    check(seen, WireDecoder.S2C, 0x84, w -> {
      w.writeInt(0); w.writeShort(70); w.writeInt(0); w.writeByte(1);
      w.writeInt(50); w.writeInt(0); w.writeInt(0);
    });
    check(seen, WireDecoder.S2C, 0xC8, w -> { w.writeInt(1000); w.writeByte(1); });
    check(seen, WireDecoder.S2C, 0xC9, w -> { str(w, "WirePlayer"); w.writeByte(1); w.writeShort(5); });
    check(seen, WireDecoder.S2C, 0xCA, w -> {
      w.writeBoolean(false); w.writeBoolean(false); w.writeBoolean(false); w.writeBoolean(false);
    });
    check(seen, WireDecoder.C2S, 0xFF, w -> str(w, "Quitting"));
  }

  private static void testExtensionsAndFaults(Set<Integer> seen) throws IOException {
    WirePacket cp = check(seen, WireDecoder.C2S, 0xFA, w -> {
      str(w, "FML"); w.writeShort(3); w.write(new byte[] { 1, 2, 3 });
    });
    if (!cp.rawFields().startsWith("channel=\"FML\" len=3 payload_sha256=")) {
      throw new IllegalStateException("unexpected 0xFA decode: " + cp.rawFields());
    }
    check(seen, WireDecoder.S2C, 0xFA, w -> { str(w, "MC|Brand"); w.writeShort(0); });
    check(seen, WireDecoder.C2S, 0xFE, w -> {});
    WirePacket removed = decode(WireDecoder.C2S, 0x1B, w -> {});
    if (!removed.unknown() || !"UNKNOWN_0x1B".equals(removed.name())) {
      throw new IllegalStateException("removed 0x1B not flagged unknown: " + removed);
    }
    WirePacket unk = decode(WireDecoder.S2C, 0x99, w -> {});
    if (!unk.unknown() || !"UNKNOWN_0x99".equals(unk.name())) {
      throw new IllegalStateException("unknown 0x99 not flagged: " + unk);
    }
    WirePacket bad1 = decode(WireDecoder.S2C, 0x6C, w -> {});
    WirePacket bad2 = decode(WireDecoder.C2S, 0x33, w -> {});
    WirePacket bad3 = decode(WireDecoder.S2C, 0xFE, w -> {});
    if (!bad1.unknown() || !"BAD_DIR_0x6C".equals(bad1.name())
        || !bad2.unknown() || !"BAD_DIR_0x33".equals(bad2.name())
        || !bad3.unknown() || !"BAD_DIR_0xFE".equals(bad3.name())) {
      throw new IllegalStateException("disallowed directions not flagged");
    }
  }

  private interface Writer {
    void write(DataOutputStream out) throws IOException;
  }

  private static WirePacket check(Set<Integer> seen, String dir, int id, Writer writer)
      throws IOException {
    WirePacket pkt = decode(dir, id, writer);
    if (pkt.unknown()) {
      throw new IllegalStateException("known Protocol 29 packet flagged unknown: " + pkt);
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
    WireDecoder.FramedPacket framed = WireDecoder29.readNext(rec, dis, dir, 1, 1);
    if (framed == null || framed.rawBytes.length != bytes.length) {
      throw new IllegalStateException("Protocol 29 frame length mismatch for "
          + WirePacket.hexId(id));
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

  private static byte[] gzip(byte[] raw) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
      gz.write(raw);
    }
    return out.toByteArray();
  }
}
