/**
 * One framed Protocol 14 packet captured by {@link WireRecorder}.
 *
 * <p>Entity-ID fields inside {@code rawFields} are tagged as {@code @E(<rawId>)} so
 * {@code WireNormalizer} can remap entity IDs deterministically by first appearance without
 * re-parsing wire bytes.
 */
public record WirePacket(
    String clientTag,
    String direction,
    int dirSeq,
    int globalSeq,
    int packetId,
    String name,
    String rawFields,
    String rawSha256,
    int rawLength,
    boolean unknown,
    String chunkKey,
    String chunkDecompSha,
    int chunkDecompLen,
    long timeValue,
    boolean onGround,
    int tick) {

  WirePacket withMeta(String tag, int newDirSeq, int newGlobalSeq) {
    return new WirePacket(tag, direction, newDirSeq, newGlobalSeq, packetId, name, rawFields,
        rawSha256, rawLength, unknown, chunkKey, chunkDecompSha, chunkDecompLen, timeValue,
        onGround, tick);
  }

  /** The server tick that first sees the packet; 0 when the session has no tick axis. */
  WirePacket withTick(int serverTick) {
    return new WirePacket(clientTag, direction, dirSeq, globalSeq, packetId, name, rawFields,
        rawSha256, rawLength, unknown, chunkKey, chunkDecompSha, chunkDecompLen, timeValue,
        onGround, serverTick);
  }

  static String hexId(int id) {
    return String.format("0x%02X", id & 0xFF);
  }

  static String escapeString(String value) {
    StringBuilder out = new StringBuilder(value.length() + 2);
    out.append('"');
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      if (c == '\\') {
        out.append("\\\\");
      } else if (c == '"') {
        out.append("\\\"");
      } else if (c == '\n') {
        out.append("\\n");
      } else if (c == '\r') {
        out.append("\\r");
      } else if (c == '\t') {
        out.append("\\t");
      } else if (c < 0x20 || c > 0x7E) {
        out.append(String.format("\\u%04x", (int) c));
      } else {
        out.append(c);
      }
    }
    out.append('"');
    return out.toString();
  }
}
