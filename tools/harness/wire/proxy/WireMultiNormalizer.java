import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Normalizes a 2-client multi-client capture ({@code C1} and {@code C2} on the same server) into
 * canonical {@code wire-trace 1} multi-client format with shared global entity ID remapping and
 * peer-player movement coalescing (preserving cumulative displacement and head rotation).
 */
public final class WireMultiNormalizer {
  private static final Pattern REL_DELTA = Pattern.compile("d=\\((-?\\d+),(-?\\d+),(-?\\d+)\\)");
  private static final Pattern ROT_PAIR = Pattern.compile("rot=\\((-?\\d+),(-?\\d+)\\)");
  private static final Pattern TELEPORT_POS = Pattern.compile("pos=\\((-?\\d+),(-?\\d+),(-?\\d+)\\)");

  private WireMultiNormalizer() {
  }

  public static WireNormalizer.Result normalize(List<WirePacket> rawPackets, int protocol,
      String version) {
    String rawDump = WireNormalizer.formatRaw(rawPackets);
    Map<Integer, String> entityMap = new LinkedHashMap<>();
    List<WireNormalizer.NormalizedEntry> c1S2c = new ArrayList<>();
    List<WireNormalizer.NormalizedEntry> c2S2c = new ArrayList<>();
    List<WireNormalizer.NormalizedEntry> c1C2s = new ArrayList<>();
    List<WireNormalizer.NormalizedEntry> c2C2s = new ArrayList<>();
    int[] st = new int[7]; // 0=chunks,1=unk,2=c1KaC2s,3=c1KaS2c,4=c2KaC2s,5=c2KaS2c,6=time

    normalizeClientS2C("C1", rawPackets, protocol, entityMap, c1S2c, st, 3);
    normalizeClientS2C("C2", rawPackets, protocol, entityMap, c2S2c, st, 5);
    int[] c1c = new int[2];
    WireNormalizer.normalizeC2SFiltered(rawPackets, "C1", protocol, entityMap, c1C2s, c1c);
    st[2] = c1c[0];
    st[1] += c1c[1];
    int[] c2c = new int[2];
    WireNormalizer.normalizeC2SFiltered(rawPackets, "C2", protocol, entityMap, c2C2s, c2c);
    st[4] = c2c[0];
    st[1] += c2c[1];

    int total = c1C2s.size() + c1S2c.size() + c2C2s.size() + c2S2c.size();
    StringBuilder sb = new StringBuilder();
    sb.append("wire-trace 1\nprotocol ").append(protocol).append("\nversion ").append(version)
        .append("\nmode multi-client clients=2\nseed 17320110707\npackets ").append(total)
        .append(" c1_c2s=").append(c1C2s.size()).append(" c1_s2c=").append(c1S2c.size())
        .append(" c2_c2s=").append(c2C2s.size()).append(" c2_s2c=").append(c2S2c.size())
        .append("\nentities ").append(entityMap.size())
        .append("\nchunks ").append(st[0]).append("\nunknown ").append(st[1])
        .append("\nheartbeats c1_ka_c2s=").append(flag(st[2]))
        .append(" c1_ka_s2c=").append(flag(st[3]))
        .append(" c2_ka_c2s=").append(flag(st[4]))
        .append(" c2_ka_s2c=").append(flag(st[5]))
        .append(" time_updates=").append(st[6] > 0 ? "monotonic" : "none").append('\n');
    WireNormalizer.appendStream(sb, "C1:C2S", c1C2s);
    WireNormalizer.appendStream(sb, "C1:S2C", c1S2c);
    WireNormalizer.appendStream(sb, "C2:C2S", c2C2s);
    WireNormalizer.appendStream(sb, "C2:S2C", c2S2c);
    sb.append("end ").append(total + 11).append('\n');
    return new WireNormalizer.Result(sb.toString(), rawDump, total, entityMap.size(), st[0], st[1]);
  }

  private static void normalizeClientS2C(String tag, List<WirePacket> rawPackets, int protocol,
      Map<Integer, String> entityMap, List<WireNormalizer.NormalizedEntry> out,
      int[] st, int kaIdx) {
    long lastTime = Long.MIN_VALUE;
    int dimPhase = 0;
    boolean timeEmitted = false;
    List<WirePacket> chunks = new ArrayList<>();
    List<WirePacket> chunkQueue = new ArrayList<>();
    Set<String> velSeen = new HashSet<>();
    Set<String> players = new HashSet<>();
    Map<String, String> playerInfo = new HashMap<>();
    MoveBurst burst = null;
    WireNormalizer.NormalizedEntry head = null;

    for (WirePacket pkt : rawPackets) {
      if (!tag.equals(pkt.clientTag()) || !WireDecoder.S2C.equals(pkt.direction())) {
        continue;
      }
      if (pkt.unknown()) {
        st[1]++;
        burst = flushMove(burst, protocol, out);
        head = flushHead(head, out);
        WireNormalizer.flushChunkQueue(chunks, chunkQueue, entityMap, out);
        out.add(entry(pkt.packetId(), pkt.name(), pkt.rawFields(), pkt.rawSha256()));
        continue;
      }
      int id = pkt.packetId();
      if (id == 0x00) {
        st[kaIdx]++;
        continue;
      }
      if (id == 0x04) {
        if (pkt.timeValue() < 0 || (timeEmitted && pkt.timeValue() < lastTime)) {
          throw new IllegalStateException("invalid UpdateTime in " + tag + ": " + pkt.timeValue());
        }
        lastTime = pkt.timeValue();
        st[6]++;
        if (!timeEmitted) {
          timeEmitted = true;
          burst = flushMove(burst, protocol, out);
          head = flushHead(head, out);
          out.add(entry(id, pkt.name(), "phase=" + dimPhase + " time=NORM", "normalized(time)"));
        }
        continue;
      }
      if (id == 0x33) {
        st[0]++;
        chunks.add(pkt);
        continue;
      }
      if (WireNormalizer.isChunkQueuePacket(id, protocol)) {
        chunkQueue.add(pkt);
        continue;
      }
      if (id == 0xC9) {
        String fields = WireNormalizer.PING_FIELD.matcher(pkt.rawFields()).replaceFirst("ping=NORM");
        if (fields.equals(playerInfo.put(WireNormalizer.playerInfoKey(fields), fields))) {
          continue;
        }
        burst = flushMove(burst, protocol, out);
        head = flushHead(head, out);
        out.add(entry(id, pkt.name(), fields, "normalized(player-ping)"));
        continue;
      }
      String fields = WireNormalizer.remapEntities(pkt.rawFields(), entityMap);
      if (id == 0x01 || id == 0x14) {
        players.add(entityPrefix(fields));
      }
      if (id >= 0x1E && id <= 0x22) {
        String ent = entityPrefix(fields);
        if (!players.contains(ent)) {
          continue;
        }
        if (burst != null && !burst.entity.equals(ent)) {
          burst = flushMove(burst, protocol, out);
        }
        if (head != null && !entityPrefix(head.fields()).equals(ent)) {
          head = flushHead(head, out);
        }
        if (burst == null) {
          burst = new MoveBurst(ent);
        }
        burst.absorb(id, fields);
        continue;
      }
      if (id == 0x23) {
        String ent = entityPrefix(fields);
        if (!players.contains(ent)) {
          continue;
        }
        if (burst != null && !burst.entity.equals(ent)) {
          burst = flushMove(burst, protocol, out);
        }
        if (head != null && !entityPrefix(head.fields()).equals(ent)) {
          head = flushHead(head, out);
        }
        head = entry(id, pkt.name(), fields, "normalized(entity-id)");
        continue;
      }
      boolean nonPlayerEvent = (id == 0x15 || id == 0x16 || id == 0x1C || id == 0x1D)
          && !players.contains(entityPrefix(fields));
      if (!nonPlayerEvent) {
        burst = flushMove(burst, protocol, out);
        head = flushHead(head, out);
      }
      if (id == 0x09) {
        WireNormalizer.flushChunkQueue(chunks, chunkQueue, entityMap, out);
        dimPhase++;
        timeEmitted = false;
        lastTime = Long.MIN_VALUE;
        velSeen.clear();
      }
      String rawHash = pkt.rawFields().contains("@E(") ? "normalized(entity-id)" : pkt.rawSha256();
      if (id == 0x15) {
        fields = WireNormalizer.PICKUP_POS.matcher(fields).replaceFirst("pos=(NORM) vel=(NORM)");
        rawHash = "normalized(pickup-scatter)";
      } else if (id == 0x1C) {
        fields = WireNormalizer.VEL_FIELD.matcher(fields).replaceFirst("vel=(NORM)");
        if (!velSeen.add(fields)) {
          continue;
        }
        rawHash = "normalized(entity-vel)";
      } else if (id == 0x18) {
        fields = WireNormalizer.MOB_ROT.matcher(fields).replaceAll("rot=(NORM)");
        rawHash = "normalized(mob-yaw)";
      }
      out.add(entry(id, pkt.name(), fields, rawHash));
    }
    flushMove(burst, protocol, out);
    flushHead(head, out);
    WireNormalizer.flushChunkQueue(chunks, chunkQueue, entityMap, out);
  }

  private static MoveBurst flushMove(MoveBurst b, int protocol,
      List<WireNormalizer.NormalizedEntry> out) {
    if (b != null) {
      WireNormalizer.NormalizedEntry e = b.toEntry(protocol);
      if (e != null) {
        out.add(e);
      }
    }
    return null;
  }

  private static WireNormalizer.NormalizedEntry flushHead(WireNormalizer.NormalizedEntry h,
      List<WireNormalizer.NormalizedEntry> out) {
    if (h != null) {
      out.add(h);
    }
    return null;
  }

  private static WireNormalizer.NormalizedEntry entry(int id, String name, String f, String h) {
    return new WireNormalizer.NormalizedEntry(WireDecoder.S2C, id, name, f, h);
  }

  private static String entityPrefix(String fields) {
    int sp = fields.indexOf(' ');
    return sp > 0 ? fields.substring(0, sp) : fields;
  }

  private static String flag(int count) {
    return count > 0 ? "observed" : "none";
  }

  private static final class MoveBurst {
    final String entity;
    boolean hasTeleport, hasDelta;
    String teleportPos, lastRot;
    int dx, dy, dz;

    MoveBurst(String entity) {
      this.entity = entity;
    }

    void absorb(int id, String fields) {
      if (id == 0x22) {
        hasTeleport = true;
        hasDelta = false;
        dx = dy = dz = 0;
        Matcher pm = TELEPORT_POS.matcher(fields);
        if (pm.find()) {
          teleportPos = pm.group(0);
        }
      } else if (id == 0x1F || id == 0x21) {
        Matcher dm = REL_DELTA.matcher(fields);
        if (dm.find()) {
          hasDelta = true;
          dx += Integer.parseInt(dm.group(1));
          dy += Integer.parseInt(dm.group(2));
          dz += Integer.parseInt(dm.group(3));
        }
      }
      Matcher rm = ROT_PAIR.matcher(fields);
      if (rm.find()) {
        lastRot = rm.group(0);
      }
    }

    WireNormalizer.NormalizedEntry toEntry(int protocol) {
      boolean p29 = protocol == 29;
      boolean moved = hasDelta && (p29
          ? (Math.abs(dx) >= 4 || Math.abs(dy) >= 4 || Math.abs(dz) >= 4)
          : (dx != 0 || dy != 0 || dz != 0));
      String disp = p29
          ? "dir=(" + sign4(dx) + "," + sign4(dy) + "," + sign4(dz) + ")"
          : "d=(" + dx + "," + dy + "," + dz + ")";
      String moveHash = p29 ? "normalized(peer-move-deadband)" : "normalized(peer-move)";
      if (hasTeleport) {
        String f = entity + " " + teleportPos
            + (moved ? " " + disp : "")
            + (lastRot != null ? " " + lastRot : "");
        return entry(0x22, "EntityTeleport", f, moveHash);
      }
      if (moved && lastRot != null) {
        return entry(0x21, "RelEntityMoveLook", entity + " " + disp + " " + lastRot, moveHash);
      }
      if (moved) {
        return entry(0x1F, "RelEntityMove", entity + " " + disp, moveHash);
      }
      if (lastRot != null) {
        return entry(0x20, "EntityLook", entity + " " + lastRot, "normalized(peer-move)");
      }
      return null;
    }

    private static String sign4(int delta) {
      return delta >= 4 ? "+" : (delta <= -4 ? "-" : "0");
    }
  }
}
