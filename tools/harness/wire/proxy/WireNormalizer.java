import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Normalizes a raw captured Protocol 14 stream into canonical {@code wire-trace 1} format.
 *
 * <p>Normalization rules (each documented and justified in {@code docs/WIRE_ORACLE.md}):
 * <ul>
 *   <li>N1: Directional stream separation: preserves exact FIFO order within {@code C2S} and
 *       within {@code S2C}, removing full-duplex TCP cross-thread interleaving races.</li>
 *   <li>N2: Entity IDs remapped deterministically by first server appearance ({@code E1, E2, ...})
 *       and applied identically to both streams.</li>
 *   <li>N3: {@code 0x00 KeepAlive} and periodic {@code 0x04 UpdateTime} verified monotonic and
 *       collapsed to one canonical time marker per dimension phase.</li>
 *   <li>N4: {@code NetworkManager} dual-queue decoupling: {@code isChunkDataPacket} packets
 *       ({@code 0x33 MapChunk} sorted by coordinates with decompressed SHA-256, plus
 *       {@code 0x34/0x35/0x82/0x83} in FIFO order) are flushed per dimension phase so writer-thread
 *       interleaving against {@code dataPackets} cannot cause spurious diffs.</li>
 *   <li>N5: Consecutive identical idle {@code C2S 0x0A Flying(onGround=...)} heartbeats coalesced
 *       to eliminate TCP wait-loop count jitter.</li>
 *   <li>N6: Asynchronous server-tick autonomous entity motion/look updates ({@code 0x1E..0x22}),
 *       random sub-block item drop scatter/velocity ({@code 0x15}), mob initial yaw ({@code 0x18}),
 *       and knockback velocity magnitude ({@code 0x1C}) normalized.</li>
 * </ul>
 */
public final class WireNormalizer {
  private static final Pattern ENTITY_REF = Pattern.compile("@E\\((-?\\d+)\\)");
  private static final Pattern PICKUP_POS = Pattern.compile(
      "pos=\\((-?\\d+),(-?\\d+),(-?\\d+)\\) vel=\\(-?\\d+,-?\\d+,-?\\d+\\)");
  private static final Pattern VEL_FIELD = Pattern.compile(
      "vel=\\((-?\\d+),(-?\\d+),(-?\\d+)\\)");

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
    String rawDump = formatRaw(rawPackets);
    Map<Integer, String> entityMap = new LinkedHashMap<>();
    List<NormalizedEntry> s2cOut = new ArrayList<>();
    List<NormalizedEntry> c2sOut = new ArrayList<>();
    Stats stats = new Stats();

    normalizeS2C(rawPackets, entityMap, s2cOut, stats);
    normalizeC2S(rawPackets, entityMap, c2sOut, stats);

    int total = c2sOut.size() + s2cOut.size();
    StringBuilder sb = new StringBuilder();
    sb.append("wire-trace 1\n");
    sb.append("protocol 14\n");
    sb.append("version b1.7.3\n");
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
    appendStream(sb, c2sOut);
    appendStream(sb, s2cOut);
    sb.append("end ").append(total + 10).append('\n');
    return new Result(sb.toString(), rawDump, total, entityMap.size(),
        stats.chunks, stats.unknowns);
  }

  private static void normalizeS2C(List<WirePacket> rawPackets, Map<Integer, String> entityMap,
      List<NormalizedEntry> out, Stats stats) {
    long lastTime = Long.MIN_VALUE;
    int dimPhase = 0;
    boolean timeEmitted = false;
    List<WirePacket> phaseChunks = new ArrayList<>();
    List<WirePacket> phaseChunkQueue = new ArrayList<>();
    Set<String> velSeenInPhase = new HashSet<>();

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
      if (id == 0x34 || id == 0x35 || id == 0x82 || id == 0x83) {
        phaseChunkQueue.add(pkt);
        continue;
      }
      if (id >= 0x1E && id <= 0x22) {
        continue;
      }
      if (id == 0x09) {
        flushChunkQueue(phaseChunks, phaseChunkQueue, entityMap, out);
        dimPhase++;
        timeEmitted = false;
        lastTime = Long.MIN_VALUE;
        velSeenInPhase.clear();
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
        fields = fields.replaceAll("rot=\\(-?\\d+,-?\\d+\\)", "rot=(NORM)");
        rawHash = "normalized(mob-yaw)";
      }
      out.add(new NormalizedEntry(WireDecoder.S2C, id, pkt.name(), fields, rawHash));
    }
    flushChunkQueue(phaseChunks, phaseChunkQueue, entityMap, out);
  }

  private static void normalizeC2S(List<WirePacket> rawPackets, Map<Integer, String> entityMap,
      List<NormalizedEntry> out, Stats stats) {
    Boolean lastFlying = null;
    for (WirePacket pkt : rawPackets) {
      if (!WireDecoder.C2S.equals(pkt.direction())) {
        continue;
      }
      if (pkt.unknown()) {
        stats.unknowns++;
        lastFlying = null;
        out.add(new NormalizedEntry(WireDecoder.C2S, pkt.packetId(), pkt.name(),
            pkt.rawFields(), pkt.rawSha256()));
        continue;
      }
      int id = pkt.packetId();
      if (id == 0x00) {
        stats.kaC2s++;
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
      out.add(new NormalizedEntry(WireDecoder.C2S, id, pkt.name(), fields, rawHash));
    }
  }

  private static void flushChunkQueue(List<WirePacket> chunks, List<WirePacket> updates,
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

  private static void appendStream(StringBuilder sb, List<NormalizedEntry> list) {
    int seq = 0;
    for (NormalizedEntry e : list) {
      seq++;
      sb.append(e.dir).append(' ').append(seq).append(' ')
          .append(WirePacket.hexId(e.id)).append(' ').append(e.name).append(' ')
          .append(e.fields).append(" raw_sha256=").append(e.rawSha256).append('\n');
    }
  }

  private static String remapEntities(String rawFields, Map<Integer, String> map) {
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

  private static String formatRaw(List<WirePacket> packets) {
    StringBuilder sb = new StringBuilder();
    for (WirePacket p : packets) {
      sb.append(p.globalSeq()).append('\t').append(p.direction()).append('\t')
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

  private record NormalizedEntry(String dir, int id, String name, String fields, String rawSha256) {
  }
}
