import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Pillar 1 scenarios: {@code Packet250CustomPayload (0xFA)} channels, {@code REGISTER}/
 * {@code UNREGISTER}, payload size boundaries ({@code 0}, {@code -1}, {@code 1}, typical, max
 * {@code 32766}), TCP-fragmented and multi-frame bursts, and invalid/oversized rejection bounds
 * ({@code channel.length() == 17}, negative channel length, and the vanilla {@code length == 32767}
 * stream-desync quirk verified directly from official 1.2.5 bytecode).
 */
final class ScenariosCustomPayload {
  private ScenariosCustomPayload() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Arrays.asList(
        new Protocol29Scenario.Spec("p29-custom-payload-channels", "custom-payload",
            ScenariosCustomPayload::channelsAndSizes),
        new Protocol29Scenario.Spec("p29-custom-payload-fragmented", "custom-payload",
            ScenariosCustomPayload::fragmentedAndMultiFrame),
        new Protocol29Scenario.Spec("p29-custom-payload-bounds", "custom-payload",
            ScenariosCustomPayload::invalidBounds));
  }

  private static Protocol29Scenario.Outcome channelsAndSizes(Path workDir, Path jar)
      throws Exception {
    try (Protocol29Server srv = Protocol29Server.start(workDir, "cp-chan", jar, "FLAT", 0,
        new String[] {"ProtoCP"})) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-custom-payload-channels\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoCP", srv.port(), 0, false);

        byte[] reg = "Forge\0WL:CHAN1\0WL:CHAN2".getBytes(StandardCharsets.UTF_8);
        Protocol29WireWrite.sendCustomPayload(cli.out(), "REGISTER", reg.length, reg);
        cli.chatFence("CP_REG");
        trace.append("frame_1=REGISTER len=").append(reg.length).append(" fence=CP_REG\n");

        byte[] empty = new byte[0];
        Protocol29WireWrite.sendCustomPayload(cli.out(), "WL:CHAN1", 0, empty);
        cli.chatFence("CP_EMPTY");
        trace.append("frame_2=WL:CHAN1 declared_len=0 wire_bytes=0 fence=CP_EMPTY\n");

        Protocol29WireWrite.sendCustomPayload(cli.out(), "WL:CHAN1", -1, empty);
        cli.chatFence("CP_NEG1");
        trace.append("frame_3=WL:CHAN1 declared_len=-1 wire_bytes=0 fence=CP_NEG1\n");

        byte[] one = new byte[] {0x42};
        Protocol29WireWrite.sendCustomPayload(cli.out(), "WL:CHAN1", 1, one);
        cli.chatFence("CP_MIN1");
        trace.append("frame_4=WL:CHAN1 declared_len=1 wire_bytes=1 fence=CP_MIN1\n");

        String maxChan = "0123456789ABCDEF"; // exact 16-char max in Packet.readString(in, 16)
        byte[] typical = pattern(256, 7);
        Protocol29WireWrite.sendCustomPayload(cli.out(), maxChan, typical.length, typical);
        cli.chatFence("CP_TYP");
        trace.append("frame_5=").append(maxChan).append(" chan_len=16 declared_len=256 sha=")
            .append(Protocol29Digest.sha256(typical).substring(0, 12)).append(" fence=CP_TYP\n");

        byte[] maxValid = pattern(32766, 19); // exact max: gl.a reads iff (b > 0 && b < 32767)
        Protocol29WireWrite.sendCustomPayload(cli.out(), maxChan, maxValid.length, maxValid);
        cli.chatFence("CP_MAX32766");
        trace.append("frame_6=").append(maxChan).append(" declared_len=32766 sha=")
            .append(Protocol29Digest.sha256(maxValid).substring(0, 12))
            .append(" fence=CP_MAX32766\n");

        byte[] unreg = "WL:CHAN1\0WL:CHAN2".getBytes(StandardCharsets.UTF_8);
        Protocol29WireWrite.sendCustomPayload(cli.out(), "UNREGISTER", unreg.length, unreg);
        cli.chatFence("CP_UNREG");
        trace.append("frame_7=UNREGISTER len=").append(unreg.length).append(" fence=CP_UNREG\n");

        cli.disconnect("Quitting");
      }
      String sig = "register=ok,unregister=ok,chanMax=16,sizes=0|-1|1|256|32766,allFences=ok";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Scenario.Outcome fragmentedAndMultiFrame(Path workDir, Path jar)
      throws Exception {
    try (Protocol29Server srv = Protocol29Server.start(workDir, "cp-frag", jar, "FLAT", 0,
        new String[] {"ProtoFrag"})) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-custom-payload-fragmented\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoFrag", srv.port(), 0, false);

        byte[] payload = pattern(512, 31);
        byte[] fragFrame = Protocol29WireWrite.encodeCustomPayloadFrame("WL:FRAG",
            payload.length, payload);
        // Split across packet id (1), partial channel UTF-16BE (5, 11), partial len (18), payload
        int[] cuts = new int[] {1, 5, 11, 18, 25, 140, 320};
        Protocol29WireWrite.writeFragmented(cli.rawOut(), fragFrame, cuts);
        cli.chatFence("FRAG_SINGLE_OK");
        trace.append("fragmented_frame=WL:FRAG total_bytes=").append(fragFrame.length)
            .append(" segments=").append(cuts.length + 1).append(" fence=FRAG_SINGLE_OK\n");

        // Coalesced multi-frame burst: REGISTER + 3 data frames + UNREGISTER in one write
        byte[] f1 = Protocol29WireWrite.encodeCustomPayloadFrame("REGISTER", 13,
            "WL:B1\0WL:B2\0X".getBytes(StandardCharsets.UTF_8));
        byte[] f2 = Protocol29WireWrite.encodeCustomPayloadFrame("WL:B1", 64, pattern(64, 3));
        byte[] f3 = Protocol29WireWrite.encodeCustomPayloadFrame("WL:B2", 0, new byte[0]);
        byte[] f4 = Protocol29WireWrite.encodeCustomPayloadFrame("WL:B2", 128, pattern(128, 9));
        byte[] f5 = Protocol29WireWrite.encodeCustomPayloadFrame("UNREGISTER", 5,
            "WL:B1".getBytes(StandardCharsets.UTF_8));
        byte[] burst = concat(f1, f2, f3, f4, f5);
        // Split the coalesced burst across frame boundaries mid-header and mid-payload
        Protocol29WireWrite.writeFragmented(cli.rawOut(), burst,
            new int[] {f1.length - 2, f1.length + 7, f1.length + f2.length + f3.length + 3});
        cli.chatFence("FRAG_BURST_OK");
        trace.append("multiframe_burst=frames:5 total_bytes=").append(burst.length)
            .append(" split_segments=4 fence=FRAG_BURST_OK\n");

        cli.disconnect("Quitting");
      }
      String sig = "fragmented=8-writes-512B,burst=5-frames-4-splits,fences=2/2";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Scenario.Outcome invalidBounds(Path workDir, Path jar)
      throws Exception {
    try (Protocol29Server srv = Protocol29Server.start(workDir, "cp-bnd", jar, "FLAT", 0,
        new String[] {"Bnd1", "Bnd2", "Bnd3", "BndOk"})) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-custom-payload-bounds\n");

      // Case A: channel length 17 (> 16 max in gl.a -> Packet.readString(in, 16))
      int markA = srv.logCount();
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("Bnd1", srv.port(), 0, false);
        Protocol29WireWrite.sendCustomPayload(cli.out(), "0123456789ABCDEFG", 0, new byte[0]);
        Protocol29Scenario.require(cli.awaitEof(5000), "expected disconnect on 17-char channel");
      }
      srv.awaitLogSince(markA, "Received string length longer than maximum allowed (17 > 16)", 5);
      trace.append("case_a=chan_len_17 rejected=StringTooLong(17>16) eof=true\n");

      // Case B: negative channel length (-1)
      int markB = srv.logCount();
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("Bnd2", srv.port(), 0, false);
        cli.out().writeByte(0xFA);
        cli.out().writeShort(-1);
        cli.out().flush();
        Protocol29Scenario.require(cli.awaitEof(5000), "expected disconnect on negative chan len");
      }
      srv.awaitLogSince(markB, "Received string length is less than zero! Weird string!", 5);
      trace.append("case_b=chan_len_-1 rejected=NegativeStringLen eof=true\n");

      // Case C: length == 32767 (Short.MAX_VALUE) quirk: gl.a checks (b > 0 && b < 32767),
      // so payload bytes are NOT consumed; leading 0xBB (187) triggers "Bad packet id 187"!
      int markC = srv.logCount();
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("Bnd3", srv.port(), 0, false);
        byte[] trailing = new byte[] {(byte) 0xBB, 0x00, 0x00, 0x00};
        Protocol29WireWrite.sendCustomPayload(cli.out(), "WL:MAX", 32767, trailing);
        Protocol29Scenario.require(cli.awaitEof(5000), "expected desync disconnect on len=32767");
      }
      srv.awaitLogSince(markC, "Bad packet id 187", 5);
      trace.append("case_c=len_32767_quirk not_consumed=true next_byte=0xBB rejected=BadPacketId(187)\n");

      // Prove server remains completely healthy after all 3 malformed clients
      try (Protocol29Client ok = Protocol29Client.connect(srv.port(), 5000)) {
        ok.loginAndSync("BndOk", srv.port(), 0, false);
        ok.chatFence("SERVER_HEALTHY");
        ok.disconnect("Quitting");
      }
      trace.append("server_survived=true fence=SERVER_HEALTHY\n");
      String sig = "chan17=rejected,chanNeg1=rejected,len32767=unconsumed-desync-BadPacketId187,healthy=true";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static byte[] pattern(int len, int step) {
    byte[] out = new byte[len];
    for (int i = 0; i < len; i++) {
      out[i] = (byte) ((i * step + 13) & 0xFF);
    }
    return out;
  }

  private static byte[] concat(byte[]... parts) {
    int total = 0;
    for (byte[] p : parts) {
      total += p.length;
    }
    byte[] out = new byte[total];
    int pos = 0;
    for (byte[] p : parts) {
      System.arraycopy(p, 0, out, pos, p.length);
      pos += p.length;
    }
    return out;
  }
}
