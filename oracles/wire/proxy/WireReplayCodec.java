import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses a frozen Beta 1.7.3 ({@code wire-trace 2}, Protocol 14) single-client transcript's C2S
 * stream, restores N5-collapsed consecutive {@code 0x0A Flying} packets onto their original server
 * ticks, and encodes each C2S packet back into exact Protocol 14 wire bytes with live entity-ID
 * substitution and SHA-256 verification.
 */
final class WireReplayCodec {
  private static final Pattern C2S_LINE = Pattern.compile(
      "^C2S (\\d+) 0x([0-9A-F]{2}) (\\S+) (.*) t=(\\d+) raw_sha256=(\\S+)$");
  private static final Pattern POS_3 = Pattern.compile("pos=\\((-?\\d+),(-?\\d+),(-?\\d+)\\)");

  record Event(int tick, int id, String name, String fields, String rawSha256) {
  }

  private WireReplayCodec() {
  }

  /** Parses C2S entries and expands N5-collapsed 0x0A Flying runs across intervening ticks. */
  static List<Event> parseC2S(String traceText) {
    List<Event> parsed = new ArrayList<>();
    for (String line : traceText.split("\n")) {
      if (!line.startsWith("C2S ")) continue;
      Matcher m = C2S_LINE.matcher(line);
      if (!m.matches()) throw new IllegalArgumentException("unparseable C2S trace line: " + line);
      parsed.add(new Event(Integer.parseInt(m.group(5)), Integer.parseInt(m.group(2), 16),
          m.group(3), m.group(4), m.group(6)));
    }
    if (parsed.isEmpty()) throw new IllegalArgumentException("trace contains no C2S packets");
    List<Event> schedule = new ArrayList<>(parsed.size() + 256);
    for (int i = 0; i < parsed.size(); i++) {
      Event cur = parsed.get(i);
      schedule.add(cur);
      if (cur.id() == 0x0A && i + 1 < parsed.size()) {
        int nextTick = parsed.get(i + 1).tick();
        for (int t = cur.tick() + 1; t < nextTick; t++) {
          schedule.add(new Event(t, cur.id(), cur.name(), cur.fields(), cur.rawSha256()));
        }
      }
    }
    return schedule;
  }

  /** Encodes one Protocol 14 C2S packet and checks raw_sha256 when not entity-normalized. */
  static byte[] encode(Event event, Map<String, Integer> entityIds) throws IOException {
    ByteArrayOutputStream buf = new ByteArrayOutputStream(64);
    DataOutputStream out = new DataOutputStream(buf);
    out.writeByte(event.id());
    String f = event.fields();
    switch (event.id()) {
      case 0x00:
        break;
      case 0x01:
        out.writeInt(intVal(f, "proto"));
        writeString16(out, quotedVal(f, "user"));
        out.writeLong(longVal(f, "seed"));
        out.writeByte(intVal(f, "dim"));
        break;
      case 0x02:
        writeString16(out, quotedVal(f, "str"));
        break;
      case 0x03:
        writeString16(out, quotedVal(f, "msg"));
        break;
      case 0x07:
        out.writeInt(resolveEntity(strVal(f, "user"), entityIds));
        out.writeInt(resolveEntity(strVal(f, "target"), entityIds));
        out.writeByte(intVal(f, "leftClick"));
        break;
      case 0x09:
        out.writeByte(intVal(f, "dim"));
        break;
      case 0x0A:
        out.writeBoolean(boolVal(f, "onGround"));
        break;
      case 0x0B:
        out.writeDouble(doubleVal(f, "x"));
        out.writeDouble(doubleVal(f, "y"));
        out.writeDouble(doubleVal(f, "stance"));
        out.writeDouble(doubleVal(f, "z"));
        out.writeBoolean(boolVal(f, "onGround"));
        break;
      case 0x0C:
        out.writeFloat(floatVal(f, "yaw"));
        out.writeFloat(floatVal(f, "pitch"));
        out.writeBoolean(boolVal(f, "onGround"));
        break;
      case 0x0D:
        out.writeDouble(doubleVal(f, "x"));
        out.writeDouble(doubleVal(f, "y"));
        out.writeDouble(doubleVal(f, "stance"));
        out.writeDouble(doubleVal(f, "z"));
        out.writeFloat(floatVal(f, "yaw"));
        out.writeFloat(floatVal(f, "pitch"));
        out.writeBoolean(boolVal(f, "onGround"));
        break;
      case 0x0E: {
        int[] pos = pos3(f);
        out.writeByte(intVal(f, "status"));
        out.writeInt(pos[0]);
        out.writeByte(pos[1]);
        out.writeInt(pos[2]);
        out.writeByte(intVal(f, "face"));
        break;
      }
      case 0x0F: {
        int[] pos = pos3(f);
        out.writeInt(pos[0]);
        out.writeByte(pos[1]);
        out.writeInt(pos[2]);
        out.writeByte(intVal(f, "dir"));
        writeOptItem(out, strVal(f, "item"));
        break;
      }
      case 0x10:
        out.writeShort(intVal(f, "slot"));
        break;
      case 0x12:
        out.writeInt(resolveEntity(strVal(f, "entity"), entityIds));
        out.writeByte(intVal(f, "anim"));
        break;
      case 0x13:
        out.writeInt(resolveEntity(strVal(f, "entity"), entityIds));
        out.writeByte(intVal(f, "action"));
        break;
      case 0x65:
        out.writeByte(intVal(f, "win"));
        break;
      case 0x66:
        out.writeByte(intVal(f, "win"));
        out.writeShort(intVal(f, "slot"));
        out.writeByte(intVal(f, "btn"));
        out.writeShort(intVal(f, "action"));
        out.writeBoolean(boolVal(f, "shift"));
        writeOptItem(out, strVal(f, "item"));
        break;
      case 0x6A:
        out.writeByte(intVal(f, "win"));
        out.writeShort(intVal(f, "action"));
        out.writeByte(boolVal(f, "accepted") ? 1 : 0);
        break;
      case 0xFF:
        writeString16(out, quotedVal(f, "reason"));
        break;
      default:
        throw new IOException("unsupported C2S replay packet " + WirePacket.hexId(event.id()));
    }
    out.flush();
    byte[] raw = buf.toByteArray();
    if (!event.rawSha256().startsWith("normalized(")) {
      String actual = WireDecoder.sha256(raw);
      if (!event.rawSha256().equals(actual)) {
        throw new IOException("C2S re-encode SHA-256 mismatch at t=" + event.tick() + " "
            + event.name() + ": expected " + event.rawSha256() + " got " + actual);
      }
    }
    return raw;
  }

  private static void writeString16(DataOutputStream out, String text) throws IOException {
    out.writeShort(text.length());
    out.writeChars(text);
  }

  private static void writeOptItem(DataOutputStream out, String item) throws IOException {
    if ("empty".equals(item)) {
      out.writeShort(-1);
      return;
    }
    String[] parts = item.split(":");
    out.writeShort(Short.parseShort(parts[0]));
    out.writeByte(Byte.parseByte(parts[1]));
    out.writeShort(Short.parseShort(parts[2]));
  }

  private static int resolveEntity(String alias, Map<String, Integer> entityIds) throws IOException {
    Integer raw = entityIds.get(alias);
    if (raw == null) {
      throw new IOException("unresolved entity alias " + alias + " (known: " + entityIds + ")");
    }
    return raw.intValue();
  }

  private static int[] pos3(String fields) {
    Matcher m = POS_3.matcher(fields);
    if (!m.find()) throw new IllegalArgumentException("missing pos=(x,y,z) in " + fields);
    return new int[] {Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
        Integer.parseInt(m.group(3))};
  }

  private static String strVal(String fields, String key) {
    String prefix = key + "=";
    int start = findKey(fields, prefix);
    int end = fields.indexOf(' ', start);
    return end < 0 ? fields.substring(start) : fields.substring(start, end);
  }

  private static String quotedVal(String fields, String key) {
    int start = findKey(fields, key + "=");
    if (fields.charAt(start) != '"') throw new IllegalArgumentException("expected quote: " + fields);
    StringBuilder sb = new StringBuilder();
    for (int i = start + 1; i < fields.length(); i++) {
      char c = fields.charAt(i);
      if (c == '\\' && i + 1 < fields.length()) {
        char n = fields.charAt(++i);
        sb.append(n == 'n' ? '\n' : n == 'r' ? '\r' : n == 't' ? '\t' : n);
      } else if (c == '"') {
        return sb.toString();
      } else {
        sb.append(c);
      }
    }
    throw new IllegalArgumentException("unterminated quote in " + fields);
  }

  private static int findKey(String fields, String prefix) {
    if (fields.startsWith(prefix)) return prefix.length();
    int idx = fields.indexOf(' ' + prefix);
    if (idx < 0) throw new IllegalArgumentException("missing " + prefix + " in " + fields);
    return idx + 1 + prefix.length();
  }

  private static int intVal(String f, String k) { return Integer.parseInt(strVal(f, k)); }
  private static long longVal(String f, String k) { return Long.parseLong(strVal(f, k)); }
  private static double doubleVal(String f, String k) { return Double.parseDouble(strVal(f, k)); }
  private static float floatVal(String f, String k) { return Float.parseFloat(strVal(f, k)); }
  private static boolean boolVal(String f, String k) { return Boolean.parseBoolean(strVal(f, k)); }
}
