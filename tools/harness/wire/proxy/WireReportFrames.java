import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;

/**
 * Lossless Protocol 14 frame and lifecycle schedule codecs for Lazuli playtest reports and frozen
 * Worldline regression cases ({@code frames.tsv}, {@code events.bin}, {@code events.tsv}), plus
 * recorded S2C entity-ID alias extraction and live entity-ID patching on C2S entity packets.
 */
final class WireReportFrames {
  private static final byte[] EVENTS_MAGIC = "lazuli-events 1\n".getBytes(StandardCharsets.UTF_8);
  private static final int KIND_ACCEPT = 0x01;
  private static final int KIND_CLOSED = 0x06;
  private static final int KIND_ENDED = 0x07;
  private static final int KIND_COMMAND = 0x08;
  private static final int KIND_TICK_END = 0x0A;

  record Frame(String tag, String dir, int tick, byte[] raw) {
  }

  record Lifecycle(String kind, int tick, int conn, String text) {
  }

  record ParsedEvents(List<Lifecycle> lifecycle, int maxTick) {
  }

  private WireReportFrames() {
  }

  static List<Frame> readFramesTsv(Path path) throws IOException {
    List<Frame> out = new ArrayList<>();
    HexFormat hex = HexFormat.of();
    for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
      if (line.isEmpty()) {
        continue;
      }
      String[] parts = line.split("\t", -1);
      if (parts.length != 4) {
        throw new IllegalArgumentException("bad frames.tsv line: " + line);
      }
      out.add(new Frame(parts[0], parts[1], Integer.parseInt(parts[2]), hex.parseHex(parts[3])));
    }
    return out;
  }

  static void writeFramesTsv(Path path, List<Frame> frames, int endTick) throws IOException {
    HexFormat hex = HexFormat.of();
    StringBuilder sb = new StringBuilder();
    for (Frame f : frames) {
      if (f.tick() > endTick) {
        continue;
      }
      sb.append(f.tag()).append('\t').append(f.dir()).append('\t').append(f.tick()).append('\t')
          .append(hex.formatHex(f.raw())).append('\n');
    }
    Files.writeString(path, sb.toString(), StandardCharsets.UTF_8);
  }

  static ParsedEvents readEventsBin(Path path) throws IOException {
    byte[] bytes = Files.readAllBytes(path);
    if (bytes.length < EVENTS_MAGIC.length
        || !Arrays.equals(bytes, 0, EVENTS_MAGIC.length, EVENTS_MAGIC, 0, EVENTS_MAGIC.length)) {
      throw new IOException("not a lazuli-events 1 stream: " + path);
    }
    DataInputStream in = new DataInputStream(
        new ByteArrayInputStream(bytes, EVENTS_MAGIC.length, bytes.length - EVENTS_MAGIC.length));
    List<Lifecycle> raw = new ArrayList<>();
    Map<Integer, Integer> channelToConn = new TreeMap<>();
    int maxTick = 0;
    while (true) {
      int kind;
      try {
        kind = in.readUnsignedByte();
      } catch (EOFException eof) {
        break;
      }
      int tick = in.readInt();
      int channel = in.readInt();
      int len = in.readInt();
      if (len < 0 || len > (8 << 20)) {
        throw new IOException("bad lazuli-events payload length: " + len);
      }
      byte[] payload = new byte[len];
      in.readFully(payload);
      if (tick > maxTick) {
        maxTick = tick;
      }
      if (kind == KIND_ACCEPT) {
        channelToConn.putIfAbsent(channel, 0);
        raw.add(new Lifecycle("ACCEPT", tick, channel, ""));
      } else if (kind == KIND_COMMAND) {
        String text = new String(payload, StandardCharsets.UTF_8);
        raw.add(new Lifecycle("COMMAND", tick, 0, text));
      } else if (kind == KIND_ENDED) {
        raw.add(new Lifecycle("ENDED", tick, channel, ""));
      } else if (kind == KIND_CLOSED) {
        raw.add(new Lifecycle("CLOSED", tick, channel, ""));
      } else if (kind == KIND_TICK_END && tick > maxTick) {
        maxTick = tick;
      }
    }
    int idx = 0;
    for (Integer ch : new ArrayList<>(channelToConn.keySet())) {
      channelToConn.put(ch, idx++);
    }
    List<Lifecycle> mapped = new ArrayList<>(raw.size());
    for (Lifecycle ev : raw) {
      int conn = "COMMAND".equals(ev.kind()) ? 0 : channelToConn.getOrDefault(ev.conn(), 0);
      mapped.add(new Lifecycle(ev.kind(), ev.tick(), conn, ev.text()));
    }
    return new ParsedEvents(mapped, maxTick);
  }

  static List<Lifecycle> readEventsTsv(Path path) throws IOException {
    List<Lifecycle> out = new ArrayList<>();
    for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
      if (line.isEmpty() || line.startsWith("#")) {
        continue;
      }
      String[] parts = line.split("\t", 4);
      if (parts.length < 3) {
        throw new IllegalArgumentException("bad events.tsv line: " + line);
      }
      String text = parts.length == 4 ? parts[3] : "";
      out.add(new Lifecycle(parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
          text));
    }
    return out;
  }

  static void writeEventsTsv(Path path, List<Lifecycle> events) throws IOException {
    StringBuilder sb = new StringBuilder();
    sb.append("# KIND\tTICK\tCONN\tTEXT\n");
    for (Lifecycle ev : events) {
      sb.append(ev.kind()).append('\t').append(ev.tick()).append('\t').append(ev.conn())
          .append('\t').append(ev.text()).append('\n');
    }
    Files.writeString(path, sb.toString(), StandardCharsets.UTF_8);
  }

  static List<Lifecycle> deriveLifecycle(List<Frame> frames, boolean multi) {
    List<Lifecycle> out = new ArrayList<>();
    if (multi) {
      Map<String, Integer> firstByTag = new LinkedHashMap<>();
      for (Frame f : frames) {
        if (WireDecoder.C2S.equals(f.dir())) {
          firstByTag.merge(f.tag(), f.tick(), Math::min);
        }
      }
      List<Map.Entry<String, Integer>> sorted = new ArrayList<>(firstByTag.entrySet());
      sorted.sort(Comparator.comparingInt(Map.Entry::getValue));
      for (Map.Entry<String, Integer> e : sorted) {
        int conn = "C2".equals(e.getKey()) ? 1 : 0;
        out.add(new Lifecycle("ACCEPT", Math.max(0, e.getValue() - 1), conn, ""));
      }
      return out;
    }
    int conn = 0;
    boolean inC2s = false;
    for (Frame f : frames) {
      if (WireDecoder.C2S.equals(f.dir())) {
        if (!inC2s) {
          out.add(new Lifecycle("ACCEPT", Math.max(0, f.tick() - 1), conn, ""));
          conn++;
          inC2s = true;
        }
      } else {
        inC2s = false;
      }
    }
    return out;
  }

  /** Normalizes lossless frames up to endTick with Worldline's exact WireNormalizer. */
  static WireNormalizer.Result normalizeFrames(List<Frame> frames, boolean multi, int endTick)
      throws IOException {
    List<WirePacket> packets = new ArrayList<>();
    Map<String, Integer> dirSeqs = new LinkedHashMap<>();
    int global = 0;
    for (Frame f : frames) {
      if (f.tick() > endTick) {
        continue;
      }
      int dirSeq = dirSeqs.merge(f.tag() + ":" + f.dir(), 1, Integer::sum);
      global++;
      WireDecoder.RecordingStream rec = new WireDecoder.RecordingStream(
          new BufferedInputStream(new ByteArrayInputStream(f.raw())));
      WireDecoder.FramedPacket framed = WireDecoder.readNext(
          rec, new DataInputStream(rec), f.dir(), dirSeq, global);
      if (framed == null || framed.rawBytes.length != f.raw().length) {
        throw new IOException("frame " + global + " does not decode as one Protocol 14 packet");
      }
      packets.add(framed.packet.withMeta(f.tag(), dirSeq, global).withTick(f.tick()));
    }
    return multi ? WireMultiNormalizer.normalize(packets, 14, "b1.7.3")
        : WireNormalizer.normalize(packets, 14, "b1.7.3");
  }

  /** Extracts recorded raw S2C entity ID -> canonical E1/E2/... aliases in WireNormalizer order. */
  static Map<Integer, String> recordedEntityAliases(List<Frame> frames, boolean multi,
      int endTick) throws IOException {
    Map<Integer, String> rawToAlias = new LinkedHashMap<>();
    List<String> tags = multi ? List.of("C1", "C2") : List.of("");
    int seq = 0;
    for (String tag : tags) {
      for (Frame f : frames) {
        if (f.tick() > endTick || !WireDecoder.S2C.equals(f.dir()) || !tag.equals(f.tag())) {
          continue;
        }
        WireDecoder.RecordingStream rec = new WireDecoder.RecordingStream(
            new BufferedInputStream(new ByteArrayInputStream(f.raw())));
        WireDecoder.FramedPacket framed = WireDecoder.readNext(
            rec, new DataInputStream(rec), WireDecoder.S2C, ++seq, seq);
        if (framed == null) {
          continue;
        }
        int id = framed.packet.packetId();
        if (!multi && id >= 0x1E && id <= 0x22) {
          continue;
        }
        Matcher m = WireNormalizer.ENTITY_REF.matcher(framed.packet.rawFields());
        while (m.find()) {
          int rawId = Integer.parseInt(m.group(1));
          if (!rawToAlias.containsKey(rawId)) {
            rawToAlias.put(rawId, "E" + (rawToAlias.size() + 1));
          }
        }
      }
    }
    return rawToAlias;
  }

  /** Patches entity IDs in C2S 0x07/0x12/0x13 only when the live server assigned a different ID. */
  static byte[] patchEntityIds(byte[] raw, Map<Integer, String> recToAlias,
      Map<String, Integer> liveAliasToRaw) {
    if (raw.length < 5 || recToAlias.isEmpty()) {
      return raw;
    }
    int id = raw[0] & 0xFF;
    if (id != 0x07 && id != 0x12 && id != 0x13) {
      return raw;
    }
    byte[] copy = null;
    copy = patchIntField(raw, copy, 1, recToAlias, liveAliasToRaw);
    if (id == 0x07 && raw.length >= 9) {
      copy = patchIntField(raw, copy, 5, recToAlias, liveAliasToRaw);
    }
    return copy != null ? copy : raw;
  }

  private static byte[] patchIntField(byte[] orig, byte[] copy, int off,
      Map<Integer, String> recToAlias, Map<String, Integer> liveAliasToRaw) {
    int recorded = ((orig[off] & 0xFF) << 24) | ((orig[off + 1] & 0xFF) << 16)
        | ((orig[off + 2] & 0xFF) << 8) | (orig[off + 3] & 0xFF);
    String alias = recToAlias.get(recorded);
    if (alias == null) {
      return copy;
    }
    Integer live = liveAliasToRaw.get(alias);
    if (live == null || live.intValue() == recorded) {
      return copy;
    }
    byte[] out = copy != null ? copy : orig.clone();
    int v = live.intValue();
    out[off] = (byte) (v >>> 24);
    out[off + 1] = (byte) (v >>> 16);
    out[off + 2] = (byte) (v >>> 8);
    out[off + 3] = (byte) v;
    return out;
  }
}
