import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Normalizes a raw captured Protocol 14 or Protocol 29 single-client stream into canonical
 * {@code wire-trace 1} format. Rules N1-N6 apply to Protocol 14; Protocol 29 extends N4/N6 and
 * adds N7 ({@code 0xC9 PlayerInfo}), N8 ({@code 0x02 Handshake} port), N9 ({@code 0x69} progress
 * dedup), and N10 (post-{@code 0x26 status=9} {@code 0x28}/{@code 0x67} tracker-parity order).
 */
public final class WireNormalizer {
  static final Pattern ENTITY_REF = Pattern.compile("@E\\((-?\\d+)\\)");
  static final Pattern PICKUP_POS = Pattern.compile(
      "pos=\\((-?\\d+),(-?\\d+),(-?\\d+)\\) vel=\\(-?\\d+,-?\\d+,-?\\d+\\)");
  static final Pattern VEL_FIELD = Pattern.compile("vel=\\((-?\\d+),(-?\\d+),(-?\\d+)\\)");
  static final Pattern MOB_ROT = Pattern.compile("rot=\\(-?\\d+,-?\\d+(?:,-?\\d+)?\\)");
  static final Pattern PING_FIELD = Pattern.compile("ping=-?\\d+");
  static final Pattern HOST_PORT = Pattern.compile(";127\\.0\\.0\\.1:\\d+");

  private WireNormalizer() {
  }

  public static final class Result {
    public final String traceText;
    public final String rawDumpText;
    public final int normalizedCount;
    public final int entityCount;
    public final int chunkCount;
    public final int unknownCount;

    Result(String traceText, String rawDumpText, int normalizedCount, int entityCount,
        int chunkCount, int unknownCount) {
      this.traceText = traceText;
      this.rawDumpText = rawDumpText;
      this.normalizedCount = normalizedCount;
      this.entityCount = entityCount;
      this.chunkCount = chunkCount;
      this.unknownCount = unknownCount;
    }
  }

  public static Result normalize(List<WirePacket> rawPackets) {
    return normalize(rawPackets, 14, "b1.7.3");
  }

  public static Result normalize(List<WirePacket> rawPackets, int protocol, String version) {
    String rawDump = formatRaw(rawPackets);
    Map<Integer, String> entityMap = new LinkedHashMap<>();
    List<NormalizedEntry> s2cOut = new ArrayList<>();
    List<NormalizedEntry> c2sOut = new ArrayList<>();
    Stats stats = new Stats();

    normalizeS2C(rawPackets, protocol, entityMap, s2cOut, stats);
    normalizeC2S(rawPackets, protocol, entityMap, c2sOut, stats);

    int total = c2sOut.size() + s2cOut.size();
    StringBuilder sb = new StringBuilder();
    sb.append("wire-trace 1\n");
    sb.append("protocol ").append(protocol).append('\n');
    sb.append("version ").append(version).append('\n');
    sb.append("seed 17320110707\n");
    sb.append("packets ").append(total).append(" c2s=").append(c2sOut.size())
        .append(" s2c=").append(s2cOut.size()).append('\n');
    sb.append("entities ").append(entityMap.size()).append('\n');
    sb.append("chunks ").append(stats.chunks).append('\n');
    sb.append("unknown ").append(stats.unknowns).append('\n');
    sb.append("heartbeats keepalive_c2s=").append(stats.kaC2s > 0 ? "observed" : "none")
        .append(" keepalive_s2c=").append(stats.kaS2c > 0 ? "observed" : "none")
        .append(" time_updates=").append(stats.timeUpdates > 0 ? "monotonic" : "none")
        .append('\n');
    appendStream(sb, null, c2sOut);
    appendStream(sb, null, s2cOut);
    sb.append("end ").append(total + 10).append('\n');
    return new Result(sb.toString(), rawDump, total, entityMap.size(),
        stats.chunks, stats.unknowns);
  }

  private static void normalizeS2C(List<WirePacket> rawPackets, int protocol,
      Map<Integer, String> entityMap, List<NormalizedEntry> out, Stats stats) {
    long lastTime = Long.MIN_VALUE;
    int dimPhase = 0;
    boolean timeEmitted = false;
    List<WirePacket> phaseChunks = new ArrayList<>();
    List<WirePacket> phaseChunkQueue = new ArrayList<>();
    Set<String> velSeenInPhase = new HashSet<>();
    Map<String, String> playerInfoState = new HashMap<>();
    Map<String, String> progressState = new HashMap<>();

    for (WirePacket pkt : rawPackets) {
      if (!WireDecoder.S2C.equals(pkt.direction())) {
        continue;
      }
      if (pkt.unknown()) {
        stats.unknowns++;
        flushChunkQueue(phaseChunks, phaseChunkQueue, entityMap, out);
        out.add(new NormalizedEntry(WireDecoder.S2C, pkt.packetId(), pkt.name(),
            pkt.rawFields(), pkt.rawSha256()));
        continue;
      }
      int id = pkt.packetId();
      if (id == 0x00) {
        stats.kaS2c++;
        continue;
      }
      if (id == 0x04) {
        if (pkt.timeValue() < 0 || (timeEmitted && pkt.timeValue() < lastTime)) {
          throw new IllegalStateException("invalid UpdateTime sequence: " + pkt.timeValue());
        }
        lastTime = pkt.timeValue();
        stats.timeUpdates++;
        if (!timeEmitted) {
          timeEmitted = true;
          out.add(new NormalizedEntry(WireDecoder.S2C, id, pkt.name(),
              "phase=" + dimPhase + " time=NORM", "normalized(time)"));
        }
        continue;
      }
      if (id == 0x33) {
        stats.chunks++;
        phaseChunks.add(pkt);
        continue;
      }
      if (isChunkQueuePacket(id, protocol)) {
        phaseChunkQueue.add(pkt);
        continue;
      }
      if (id >= 0x1E && id <= (protocol == 29 ? 0x23 : 0x22)) {
        continue;
      }
      if (id == 0x09) {
        flushChunkQueue(phaseChunks, phaseChunkQueue, entityMap, out);
        dimPhase++;
        timeEmitted = false;
        lastTime = Long.MIN_VALUE;
        velSeenInPhase.clear();
        progressState.clear();
      } else if (protocol == 29 && (id == 0x64 || id == 0x65)) {
        progressState.clear();
      }
      boolean hasEntity = pkt.rawFields().contains("@E(");
      String fields = remapEntities(pkt.rawFields(), entityMap);
      String rawHash = hasEntity ? "normalized(entity-id)" : pkt.rawSha256();
      if (id == 0x15) {
        fields = PICKUP_POS.matcher(fields).replaceFirst("pos=(NORM) vel=(NORM)");
        rawHash = "normalized(pickup-scatter)";
      } else if (id == 0x1C) {
        fields = VEL_FIELD.matcher(fields).replaceFirst("vel=(NORM)");
        if (!velSeenInPhase.add(fields)) {
          continue;
        }
        rawHash = "normalized(entity-vel)";
      } else if (id == 0x18) {
        fields = MOB_ROT.matcher(fields).replaceAll("rot=(NORM)");
        rawHash = "normalized(mob-yaw)";
      } else if (id == 0xC9) {
        fields = PING_FIELD.matcher(fields).replaceFirst("ping=NORM");
        String prev = playerInfoState.put(playerInfoKey(fields), fields);
        if (fields.equals(prev)) {
          continue;
        }
        rawHash = "normalized(player-ping)";
      } else if (protocol == 29 && id == 0x69) {
        int valIdx = fields.indexOf(" val=");
        String barKey = valIdx > 0 ? fields.substring(0, valIdx) : fields;
        if (fields.equals(progressState.put(barKey, fields))) {
          continue;
        }
      }
      out.add(new NormalizedEntry(WireDecoder.S2C, id, pkt.name(), fields, rawHash));
    }
    flushChunkQueue(phaseChunks, phaseChunkQueue, entityMap, out);
    if (protocol == 29) {
      canonicalizeItemUseOrder(out);
    }
  }

  private static void canonicalizeItemUseOrder(List<NormalizedEntry> out) {
    for (int i = 2; i + 1 < out.size(); i++) {
      NormalizedEntry prev = out.get(i - 2);
      if (prev.id == 0x26 && prev.fields.endsWith("status=9")
          && out.get(i).id == 0x67 && out.get(i + 1).id == 0x28) {
        NormalizedEntry slot = out.get(i);
        out.set(i, out.get(i + 1));
        out.set(i + 1, slot);
      }
    }
  }

  static void normalizeC2SFiltered(List<WirePacket> rawPackets, String tagFilter, int protocol,
      Map<Integer, String> entityMap, List<NormalizedEntry> out, int[] kaAndUnknown) {
    Boolean lastFlying = null;
    for (WirePacket pkt : rawPackets) {
      if ((tagFilter != null && !tagFilter.equals(pkt.clientTag()))
          || !WireDecoder.C2S.equals(pkt.direction())) {
        continue;
      }
      if (pkt.unknown()) {
        kaAndUnknown[1]++;
        lastFlying = null;
        out.add(new NormalizedEntry(WireDecoder.C2S, pkt.packetId(), pkt.name(),
            pkt.rawFields(), pkt.rawSha256()));
        continue;
      }
      int id = pkt.packetId();
      if (id == 0x00) {
        kaAndUnknown[0]++;
        continue;
      }
      if (id == 0x0A) {
        if (lastFlying != null && lastFlying.booleanValue() == pkt.onGround()) {
          continue;
        }
        lastFlying = Boolean.valueOf(pkt.onGround());
      } else {
        lastFlying = null;
      }
      boolean hasEntity = pkt.rawFields().contains("@E(");
      String fields = remapEntities(pkt.rawFields(), entityMap);
      String rawHash = hasEntity ? "normalized(entity-id)" : pkt.rawSha256();
      if (protocol == 29 && id == 0x02 && HOST_PORT.matcher(fields).find()) {
        fields = HOST_PORT.matcher(fields).replaceFirst(";127.0.0.1:PORT");
        rawHash = "normalized(ephemeral-port)";
      }
      out.add(new NormalizedEntry(WireDecoder.C2S, id, pkt.name(), fields, rawHash));
    }
  }

  private static void normalizeC2S(List<WirePacket> rawPackets, int protocol,
      Map<Integer, String> entityMap, List<NormalizedEntry> out, Stats stats) {
    int[] counts = new int[2];
    normalizeC2SFiltered(rawPackets, null, protocol, entityMap, out, counts);
    stats.kaC2s += counts[0];
    stats.unknowns += counts[1];
  }

  static boolean isChunkQueuePacket(int id, int protocol) {
    return id == 0x34 || id == 0x35 || id == 0x82 || id == 0x83
        || (protocol == 29 && id == 0x84);
  }

  static String playerInfoKey(String fields) {
    int idx = fields.indexOf(" online=");
    return idx > 0 ? fields.substring(0, idx) : fields;
  }

  static void flushChunkQueue(List<WirePacket> chunks, List<WirePacket> updates,
      Map<Integer, String> entityMap, List<NormalizedEntry> out) {
    if (!chunks.isEmpty()) {
      chunks.sort(Comparator.comparing(WirePacket::chunkKey));
      for (WirePacket c : chunks) {
        out.add(new NormalizedEntry(WireDecoder.S2C, c.packetId(), c.name(),
            remapEntities(c.rawFields(), entityMap), c.rawSha256()));
      }
      chunks.clear();
    }
    for (WirePacket u : updates) {
      out.add(new NormalizedEntry(WireDecoder.S2C, u.packetId(), u.name(),
          remapEntities(u.rawFields(), entityMap), u.rawSha256()));
    }
    updates.clear();
  }

  static void appendStream(StringBuilder sb, String dirOverride, List<NormalizedEntry> list) {
    int seq = 0;
    for (NormalizedEntry e : list) {
      seq++;
      sb.append(dirOverride == null ? e.dir : dirOverride).append(' ').append(seq).append(' ')
          .append(WirePacket.hexId(e.id)).append(' ').append(e.name).append(' ')
          .append(e.fields).append(" raw_sha256=").append(e.rawSha256).append('\n');
    }
  }

  static String remapEntities(String rawFields, Map<Integer, String> map) {
    Matcher m = ENTITY_REF.matcher(rawFields);
    StringBuilder sb = new StringBuilder();
    while (m.find()) {
      int rawId = Integer.parseInt(m.group(1));
      String mapped = map.computeIfAbsent(rawId, k -> "E" + (map.size() + 1));
      m.appendReplacement(sb, mapped);
    }
    m.appendTail(sb);
    return sb.toString();
  }

  static String formatRaw(List<WirePacket> packets) {
    StringBuilder sb = new StringBuilder();
    for (WirePacket p : packets) {
      String dirCol = p.clientTag().isEmpty() ? p.direction() : p.clientTag() + ":" + p.direction();
      sb.append(p.globalSeq()).append('\t').append(dirCol).append('\t')
          .append(p.dirSeq()).append('\t').append(WirePacket.hexId(p.packetId())).append('\t')
          .append(p.name()).append('\t').append(p.rawFields())
          .append("\traw_len=").append(p.rawLength())
          .append("\traw_sha256=").append(p.rawSha256()).append('\n');
    }
    return sb.toString();
  }

  private static final class Stats {
    int chunks;
    int unknowns;
    int kaC2s;
    int kaS2c;
    int timeUpdates;
  }

  record NormalizedEntry(String dir, int id, String name, String fields, String rawSha256) {
  }
}
