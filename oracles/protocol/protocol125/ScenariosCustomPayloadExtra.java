import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

/**
 * Extended custom-payload ({@code 0xFA}) scenario: pre-login custom channel, two concurrent
 * clients interleaving {@code REGISTER}/{@code UNREGISTER} and variable-length mod frames with
 * chat, movement, block placement, and creative inventory traffic.
 */
final class ScenariosCustomPayloadExtra {
  private ScenariosCustomPayloadExtra() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Collections.singletonList(
        new Protocol29Scenario.Spec("p29-custom-payload-interleaved", "custom-payload",
            ScenariosCustomPayloadExtra::interleavedTraffic));
  }

  private static Protocol29Scenario.Outcome interleavedTraffic(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.ops = new String[] {"InterA", "InterB"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "cp-inter", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-custom-payload-interleaved\n");
      try (Protocol29Client a = Protocol29Client.connect(srv.port(), 5000);
          Protocol29Client b = Protocol29Client.connect(srv.port(), 5000)) {
        // Pre-login custom non-REGISTER channel on client A (NetLoginHandler inherits no-op)
        Protocol29WireWrite.sendHandshake(a.out(), "InterA;127.0.0.1:" + srv.port());
        Protocol29Packet hs = a.readUntil(p -> p.id == 0x02, 5000, "Handshake InterA");
        Protocol29Scenario.require("-".equals(hs.strAt(0)), "expected '-' handshake");
        byte[] preData = new byte[] {0x11, 0x22, 0x33, 0x44};
        Protocol29WireWrite.sendCustomPayload(a.out(), "WL:PRELOGIN", preData.length, preData);
        Protocol29WireWrite.sendLogin(a.out(), 29, "InterA", "", 0, 0, 0, 0, 0);
        a.readUntil(p -> p.id == 0x01, 5000, "Login InterA");
        a.readUntil(p -> p.id == 0x0D, 5000, "Pos InterA");
        a.readUntil(p -> p.id == 0x68, 5000, "Items InterA");
        a.echoPosition(true);
        a.posAcked = true;
        a.readUntil(p -> p.id == 0x33, 5000, "Chunk InterA");
        trace.append("prelogin_custom=WL:PRELOGIN len:4 accepted_noop:true\n");

        b.loginAndSync("InterB", srv.port(), 0, false);
        int gx = a.floorX() + 2;
        int gz = a.floorZ();
        Protocol29Helpers.awaitChunk(a, gx, gz);
        Protocol29Helpers.awaitChunk(b, gx, gz);

        byte[] regA = "WL:RAIL\0WL:FOREST".getBytes(StandardCharsets.UTF_8);
        byte[] regB = "WL:THAUM\0WL:SYNC".getBytes(StandardCharsets.UTF_8);
        Protocol29Packet.ItemSlot stone = Protocol29WireWrite.plainItem(1, 1, 0);
        Protocol29Helpers.giveHotbar(a, 0, stone);
        a.chatFence("INTER_PREP");
        Protocol29WireWrite.sendCustomPayload(a.out(), "REGISTER", regA.length, regA);
        Protocol29WireWrite.sendCustomPayload(b.out(), "REGISTER", regB.length, regB);
        Protocol29WireWrite.sendChat(a.out(), "INTER_A1");
        Protocol29WireWrite.sendCustomPayload(a.out(), "WL:RAIL", 128, fill(128, 5));
        Protocol29WireExtra.sendLook(a.out(), 90.0f, 10.0f, true);
        Protocol29WireWrite.sendCustomPayload(b.out(), "WL:THAUM", 0, new byte[0]);
        Protocol29WireWrite.sendChat(b.out(), "INTER_B1");
        Protocol29WireWrite.sendCustomPayload(a.out(), "WL:FOREST", 1, new byte[] {0x7F});

        Protocol29Helpers.placeBlock(a, 0, stone, gx, 3, gz, 1, 1);
        b.readUntil(p -> p.id == 0x35 && p.intAt(0) == gx && p.intAt(1) == 4
            && p.intAt(2) == gz && p.intAt(3) == 1, 5000, "InterB observes Stone 0x35");

        Protocol29WireWrite.sendCustomPayload(a.out(), "UNREGISTER", 7,
            "WL:RAIL".getBytes(StandardCharsets.UTF_8));
        Protocol29WireWrite.sendCustomPayload(b.out(), "UNREGISTER", 8,
            "WL:THAUM".getBytes(StandardCharsets.UTF_8));

        a.findOrRead(p -> p.id == 0x03 && p.strAt(0).contains("INTER_B1"), 5000, "A sees B1");
        b.findOrRead(p -> p.id == 0x03 && p.strAt(0).contains("INTER_A1"), 5000, "B sees A1");
        a.chatFence("INTER_DONE_A");
        b.chatFence("INTER_DONE_B");

        trace.append("interleaved_a=REGISTER,WL:RAIL(128),look,WL:FOREST(1),place_stone,UNREGISTER\n")
            .append("interleaved_b=REGISTER,WL:THAUM(0),chat,saw_stone_0x35,UNREGISTER\n")
            .append("fences=INTER_DONE_A,INTER_DONE_B\n");
        a.disconnect("Quitting");
        b.disconnect("Quitting");
      }
      String sig = "preloginCustom=noop,interleaved=2clients+chat+look+place+0xFA,fences=2/2";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static byte[] fill(int len, int mult) {
    byte[] out = new byte[len];
    for (int i = 0; i < len; i++) {
      out[i] = (byte) ((i * mult + 3) & 0xFF);
    }
    return out;
  }
}
