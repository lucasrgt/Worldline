import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Pillar 4 scenarios: {@code Packet132TileEntityData (0x84)} (live {@code TileEntityMobSpawner}
 * {@code action=1, c1=90} emission verified on placement and fresh-client chunk load) and
 * {@code Packet130UpdateSign (0x82)} (C2S edit with 15-char length sanitization, S2C broadcast,
 * and fresh-client chunk sync).
 */
final class ScenariosTileEntities {
  private ScenariosTileEntities() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Arrays.asList(
        new Protocol29Scenario.Spec("p29-tile-entity-mob-spawner", "tile-entities",
            ScenariosTileEntities::mobSpawnerTileEntityData),
        new Protocol29Scenario.Spec("p29-tile-entity-update-sign", "tile-entities",
            ScenariosTileEntities::updateSignSync));
  }

  private static Protocol29Scenario.Outcome mobSpawnerTileEntityData(Path workDir, Path jar)
      throws Exception {
    try (Protocol29Server srv = Protocol29Server.start(workDir, "te-spwn", jar, "FLAT", 1,
        new String[] {"ProtoTE1", "ProtoTE2"})) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-tile-entity-mob-spawner\n");
      try (Protocol29Client cli1 = Protocol29Client.connect(srv.port(), 5000)) {
        cli1.loginAndSync("ProtoTE1", srv.port(), 0, false);
        int fx = cli1.floorX(), fz = cli1.floorZ();
        int sx = fx + 2, sy = 4, sz = fz; // FLAT world grass surface is y=3; block rests at y=4

        Protocol29Packet.ItemSlot spawner = Protocol29WireWrite.plainItem(52, 1, 0);
        Protocol29WireWrite.sendCreativeSetSlot(cli1.out(), 36, spawner);
        cli1.chatFence("SPAWNER_READY");

        Protocol29WireWrite.sendHeldItem(cli1.out(), 0);
        Protocol29WireWrite.sendPlace(cli1.out(), sx, sy - 1, sz, 1, spawner);
        Protocol29Packet te1 = cli1.readUntil(
            p -> p.id == 0x84 && p.intAt(0) == sx && p.intAt(1) == sy && p.intAt(2) == sz,
            5000, "MobSpawner TileEntityData 0x84 on placement");
        Protocol29Scenario.require(te1.intAt(3) == 1 && te1.intAt(4) == 90
            && te1.intAt(5) == 0 && te1.intAt(6) == 0,
            "unexpected 0x84 fields: action=" + te1.intAt(3) + " c1=" + te1.intAt(4));
        trace.append("place_0x84=rel_pos:(+2,0,0) action:1 c1:90 c2:0 c3:0\n");

        // Fresh second client joins and receives 0x84 from TileEntityMobSpawner.getDescriptionPacket
        try (Protocol29Client cli2 = Protocol29Client.connect(srv.port(), 5000)) {
          cli2.loginAndSync("ProtoTE2", srv.port(), 0, false);
          Protocol29Packet te2 = cli2.findOrRead(
              p -> p.id == 0x84 && p.intAt(0) == sx && p.intAt(1) == sy && p.intAt(2) == sz,
              5000, "MobSpawner TileEntityData 0x84 on chunk sync");
          Protocol29Scenario.require(te2.intAt(3) == 1 && te2.intAt(4) == 90
              && te2.intAt(5) == 0 && te2.intAt(6) == 0,
              "chunk-sync 0x84 fields drifted");
          trace.append("chunk_sync_0x84=rel_pos:(+2,0,0) action:1 c1:90 c2:0 c3:0\n");
          cli2.disconnect("Quitting");
        }
        cli1.disconnect("Quitting");
      }
      String sig = "block=52,place0x84=action1:c1=90:c2=0:c3=0,chunkSync0x84=action1:c1=90:c2=0:c3=0";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Scenario.Outcome updateSignSync(Path workDir, Path jar)
      throws Exception {
    try (Protocol29Server srv = Protocol29Server.start(workDir, "te-sign", jar, "FLAT", 1,
        new String[] {"ProtoSign1", "ProtoSign2", "ProtoSignBad"})) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-tile-entity-update-sign\n");
      // Line 3 tests exact 15-char max; line 4 has disallowed U+00A7 so mm.a(vq) sanitizes to "!?"
      String[] sent = new String[] {"Proto29", "LineTwo", "123456789012345", "bad\u00A7char"};
      String[] expected = new String[] {"Proto29", "LineTwo", "123456789012345", "!?"};
      int sx, sy, sz;
      try (Protocol29Client cli1 = Protocol29Client.connect(srv.port(), 5000)) {
        cli1.loginAndSync("ProtoSign1", srv.port(), 0, false);
        int fx = cli1.floorX(), fz = cli1.floorZ();
        sx = fx + 2;
        sy = 4; // FLAT world grass surface is y=3; sign rests at y=4
        sz = fz;

        Protocol29Packet.ItemSlot sign = Protocol29WireWrite.plainItem(323, 1, 0);
        Protocol29WireWrite.sendCreativeSetSlot(cli1.out(), 36, sign);
        cli1.chatFence("SIGN_READY");

        Protocol29WireWrite.sendHeldItem(cli1.out(), 0);
        Protocol29WireWrite.sendPlace(cli1.out(), sx, sy - 1, sz, 1, sign);
        cli1.readUntil(p -> p.id == 0x35 && p.intAt(0) == sx && p.intAt(1) == sy
            && p.intAt(2) == sz && p.intAt(3) == 63, 5000, "StandingSign BlockChange 0x35");

        Protocol29WireWrite.sendUpdateSign(cli1.out(), sx, sy, sz, sent);
        Protocol29Packet sync1 = cli1.readUntil(
            p -> p.id == 0x82 && p.intAt(0) == sx && p.intAt(1) == sy && p.intAt(2) == sz
                && expected[0].equals(p.strAt(0)),
            5000, "UpdateSign 0x82 broadcast");
        verifyLines(sync1, expected);
        trace.append("c2s_0x82=lines:[").append(joinEscaped(sent)).append("]\n")
            .append("s2c_broadcast_0x82=lines:[").append(joinEscaped(sync1.strings)).append("]\n");

        // Fresh second client joins and receives 0x82 from TileEntitySign.getDescriptionPacket
        try (Protocol29Client cli2 = Protocol29Client.connect(srv.port(), 5000)) {
          cli2.loginAndSync("ProtoSign2", srv.port(), 0, false);
          Protocol29Packet sync2 = cli2.findOrRead(
              p -> p.id == 0x82 && p.intAt(0) == sx && p.intAt(1) == sy && p.intAt(2) == sz,
              5000, "UpdateSign 0x82 on chunk sync");
          verifyLines(sync2, expected);
          trace.append("chunk_sync_0x82=lines:[").append(joinEscaped(sync2.strings)).append("]\n");
          cli2.disconnect("Quitting");
        }
        cli1.disconnect("Quitting");
      }
      // Wire bound: 16-char line (> 15 in Packet130UpdateSign.readPacketData) disconnects client
      int mark = srv.logCount();
      try (Protocol29Client bad = Protocol29Client.connect(srv.port(), 5000)) {
        bad.loginAndSync("ProtoSignBad", srv.port(), 0, false);
        Protocol29WireWrite.sendUpdateSign(bad.out(), sx, sy, sz,
            new String[] {"0123456789ABCDEF", "", "", ""});
        Protocol29Scenario.require(bad.awaitEof(5000), "expected disconnect on 16-char sign line");
      }
      srv.awaitLogSince(mark, "Received string length longer than maximum allowed (16 > 15)", 5);
      trace.append("wire_bound_0x82=len_16 rejected=StringTooLong(16>15) eof=true\n");
      String sig = "sign0x82=Proto29|LineTwo|15char|badChar->!?,broadcast=ok,chunkSync=ok,len16=rejected";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static void verifyLines(Protocol29Packet pkt, String[] expected) {
    for (int i = 0; i < 4; i++) {
      Protocol29Scenario.require(expected[i].equals(pkt.strAt(i)),
          "sign line " + i + " expected " + expected[i] + ", got " + pkt.strAt(i));
    }
  }

  private static String joinEscaped(String[] lines) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < lines.length; i++) {
      if (i > 0) {
        sb.append(',');
      }
      sb.append(Protocol29Digest.escape(lines[i]));
    }
    return sb.toString();
  }
}
