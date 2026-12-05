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
 * Normalizes a multi-client capture ({@code C1}..{@code Cn} on the same server) into
 * canonical {@code wire-trace 2} multi-client format with shared global entity ID remapping and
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
    return normalize(rawPackets, protocol, version, 2);
  }

  /** {@code clients} capture tags {@code C1..Cn}; each client's streams in tag order. */
  public static WireNormalizer.Result normalize(List<WirePacket> rawPackets, int protocol,
      String version, int clients) {
    String rawDump = WireNormalizer.formatRaw(rawPackets);
    Map<Integer, String> entityMap = new LinkedHashMap<>();
    List<List<WireNormalizer.NormalizedEntry>> s2c = new ArrayList<>(), c2s = new ArrayList<>();
    int[] st = new int[2]; // 0=chunks,1=unknown
    for (int i = 1; i <= clients; i++) {
      s2c.add(new ArrayList<>());
      normalizeClientS2C("C" + i, rawPackets, protocol, entityMap, s2c.get(i - 1), st);
    }
    for (int i = 1; i <= clients; i++) {
      c2s.add(new ArrayList<>());
      int[] counts = new int[2];
      WireNormalizer.normalizeC2SFiltered(rawPackets, "C" + i, protocol, entityMap, c2s.get(i - 1), counts);
      st[1] += counts[1];
    }
    int total = 0;
    StringBuilder sizes = new StringBuilder();
    for (int i = 1; i <= clients; i++) {
      total += c2s.get(i - 1).size() + s2c.get(i - 1).size();
      sizes.append(" c").append(i).append("_c2s=").append(c2s.get(i - 1).size())
          .append(" c").append(i).append("_s2c=").append(s2c.get(i - 1).size());
    }
    StringBuilder sb = new StringBuilder();
    sb.append("wire-trace 2\nprotocol ").append(protocol).append("\nversion ").append(version)
        .append("\nmode multi-client clients=").append(clients).append("\nseed ").append(WireServerHandle.SEED)
        .append("\npackets ").append(total).append(sizes)
        .append("\nentities ").append(entityMap.size())
        .append("\nchunks ").append(st[0]).append("\nunknown ").append(st[1]).append('\n');
    for (int i = 1; i <= clients; i++) {
      WireNormalizer.appendStream(sb, "C" + i + ":C2S", c2s.get(i - 1));
      WireNormalizer.appendStream(sb, "C" + i + ":S2C", s2c.get(i - 1));
    }
    sb.append("end ").append(total + 10).append('\n');
    return new WireNormalizer.Result(sb.toString(), rawDump, total, entityMap.size(), st[0], st[1]);
  }

  private static void normalizeClientS2C(String tag, List<WirePacket> rawPackets, int protocol,
      Map<Integer, String> entityMap, List<WireNormalizer.NormalizedEntry> out, int[] st) {
    long lastTime = Long.MIN_VALUE;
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
        burst = flushMove(burst, out);
        head = flushHead(head, out);
        out.add(entry(pkt, pkt.rawFields(), pkt.rawSha256()));
        continue;
      }
      int id = pkt.packetId();
      if (id == 0x04) {
        lastTime = WireNormalizer.checkTime(pkt, lastTime);
      } else if (id == 0x33) {
        st[0]++;
      }
      if (id == 0xC9) {
        String fields = WireNormalizer.PING_FIELD.matcher(pkt.rawFields()).replaceFirst("ping=NORM");
        if (fields.equals(playerInfo.put(WireNormalizer.playerInfoKey(fields), fields))) {
          continue;
        }
        burst = flushMove(burst, out);
        head = flushHead(head, out);
        out.add(entry(pkt, fields, "normalized(player-ping)"));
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
          burst = flushMove(burst, out);
        }
        if (head != null && !entityPrefix(head.fields()).equals(ent)) {
          head = flushHead(head, out);
        }
        if (burst == null) {
          burst = new MoveBurst(ent);
        }
        burst.absorb(id, fields, pkt.tick());
        continue;
      }
      if (id == 0x23) {
        String ent = entityPrefix(fields);
        if (!players.contains(ent)) {
          continue;
        }
        if (burst != null && !burst.entity.equals(ent)) {
          burst = flushMove(burst, out);
        }
        if (head != null && !entityPrefix(head.fields()).equals(ent)) {
          head = flushHead(head, out);
        }
        head = entry(pkt, fields, "normalized(entity-id)");
        continue;
      }
      boolean nonPlayerEvent = (id == 0x15 || id == 0x16 || id == 0x1C || id == 0x1D)
          && !players.contains(entityPrefix(fields));
      if (!nonPlayerEvent) {
        burst = flushMove(burst, out);
        head = flushHead(head, out);
      }
      if (id == 0x09) {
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
      out.add(entry(pkt, fields, rawHash));
    }
    flushMove(burst, out);
    flushHead(head, out);
  }

  private static MoveBurst flushMove(MoveBurst b, List<WireNormalizer.NormalizedEntry> out) {
    if (b != null) {
      WireNormalizer.NormalizedEntry e = b.toEntry();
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

  private static WireNormalizer.NormalizedEntry entry(WirePacket pkt, String f, String h) {
    return entry(pkt.packetId(), pkt.name(), f, h, pkt.tick());
  }

  private static WireNormalizer.NormalizedEntry entry(int id, String name, String f, String h,
      int tick) {
    return new WireNormalizer.NormalizedEntry(WireDecoder.S2C, id, name, f, h, tick);
  }

  private static String entityPrefix(String fields) {
    int sp = fields.indexOf(' ');
    return sp > 0 ? fields.substring(0, sp) : fields;
  }

  private static final class MoveBurst {
    final String entity;
    boolean hasTeleport, hasDelta;
    String teleportPos, lastRot;
    int dx, dy, dz, tick;

    MoveBurst(String entity) {
      this.entity = entity;
    }

    /** A coalesced burst carries the tick of its last packet. */
    void absorb(int id, String fields, int packetTick) {
      tick = packetTick;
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

    WireNormalizer.NormalizedEntry toEntry() {
      boolean moved = hasDelta && (dx != 0 || dy != 0 || dz != 0);
      String disp = "d=(" + dx + "," + dy + "," + dz + ")";
      String moveHash = "normalized(peer-move)";
      if (hasTeleport) {
        String f = entity + " " + teleportPos
            + (moved ? " " + disp : "")
            + (lastRot != null ? " " + lastRot : "");
        return entry(0x22, "EntityTeleport", f, moveHash, tick);
      }
      if (moved && lastRot != null) {
        return entry(0x21, "RelEntityMoveLook", entity + " " + disp + " " + lastRot, moveHash,
            tick);
      }
      if (moved) {
        return entry(0x1F, "RelEntityMove", entity + " " + disp, moveHash, tick);
      }
      if (lastRot != null) {
        return entry(0x20, "EntityLook", entity + " " + lastRot, moveHash, tick);
      }
      return null;
    }
  }
}
