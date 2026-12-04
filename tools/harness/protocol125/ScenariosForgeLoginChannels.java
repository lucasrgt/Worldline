import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Protocol 29 Forge 1.2.5 scenarios covering 0xFA Forge/FML handshakes, missing-mod kicks, and
 * REGISTER/UNREGISTER channel payload dispatch.
 */
final class ScenariosForgeLoginChannels {
  private ScenariosForgeLoginChannels() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Arrays.asList(
        new Protocol29Scenario.Spec("p29-forge-login-handshake", "forge-login",
            ScenariosForgeLoginChannels::forgeLoginHandshake),
        new Protocol29Scenario.Spec("p29-forge-custom-payload-channels", "forge-custom-payload",
            ScenariosForgeLoginChannels::customPayloadChannels),
        new Protocol29Scenario.Spec("p29-forge-missing-mods-kick", "forge-login",
            ScenariosForgeLoginChannels::missingModsKick));
  }

  private static Protocol29Scenario.Outcome forgeLoginHandshake(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    try (Protocol29Server srv = Protocol29Server.start(workDir, "f-login", jar, cfg)) {
      String noForge = rejectVanillaClient(srv.port(), "NoForge");
      Protocol29Scenario.require(noForge.contains("requires you to have Minecraft Forge"),
          "no-forge kick: " + noForge);

      String badLen = rejectModList(srv.port(), "NegLen",
          Protocol29ForgeClient.encodeRawModList(-1, true));
      Protocol29Scenario.require("Invalid mod list response, Size: -1".equals(badLen),
          "negative modlist kick: " + badLen);

      String no4096 = rejectModList(srv.port(), "OldForge",
          Protocol29ForgeClient.encodeModList(new String[] {
              Protocol29ForgeClient.FORGE_MOD_STR,
              Protocol29ForgeClient.PROBE_MOD_STR}, false));
      Protocol29Scenario.require(no4096.contains("Forge build #136+ (4096 fix)"),
          "missing 4096 kick: " + no4096);

      Protocol29ForgeClient.LoginInfo info;
      int dim;
      String levelType;
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        info = Protocol29ForgeClient.forgeLoginAndSync(cli, "ForgeHero", srv.port(),
            new String[] {Protocol29ForgeClient.FORGE_MOD_STR,
                Protocol29ForgeClient.PROBE_MOD_STR});
        dim = cli.dimension;
        levelType = cli.levelType;
        cli.chatFence("FORGE_LOGIN_OK");
        cli.disconnect("Quitting");
      }

      StringBuilder modSummary = new StringBuilder();
      for (Map.Entry<Integer, String> entry : info.serverModList.modIds.entrySet()) {
        if (modSummary.length() > 0) {
          modSummary.append(';');
        }
        modSummary.append(entry.getKey()).append('=').append(entry.getValue());
      }
      String trace = "scenario=p29-forge-login-handshake\n"
          + "no_forge_kick=" + Protocol29Digest.escape(noForge) + "\n"
          + "neg_len_kick=" + Protocol29Digest.escape(badLen) + "\n"
          + "no_4096_kick=" + Protocol29Digest.escape(no4096) + "\n"
          + "s2c_register=" + String.join(",", info.registers) + "\n"
          + "s2c_modlist_has4096=" + info.serverModList.has4096
          + " mods=" + Protocol29Digest.escape(modSummary.toString()) + "\n"
          + "login_complete=dim:" + dim + " levelType:" + levelType
          + " ready:" + Protocol29Digest.escape(info.loginReadyMsg) + "\n";
      String sig = "kicks=3(noForge+negLen+no4096),mods=" + info.serverModList.modIds.size()
          + ",has4096=true,login=dim" + dim;
      return new Protocol29Scenario.Outcome(trace, sig);
    }
  }

  private static String rejectVanillaClient(int port, String user) throws Exception {
    try (Protocol29Client cli = Protocol29Client.connect(port, 5000)) {
      Protocol29WireWrite.sendHandshake(cli.out(), user + ";127.0.0.1:" + port);
      cli.readUntil(p -> p.id == 0x02, 5000, "Handshake");
      Protocol29WireWrite.sendLogin(cli.out(), 29, user, "", 0, 0, 0, 0, 0);
      Protocol29Packet kick = cli.readUntil(p -> p.id == 0xFF, 5000, "NoForge kick");
      Protocol29Scenario.require(cli.awaitEof(3000), "EOF after no-Forge kick");
      return kick.strAt(0);
    }
  }

  private static String rejectModList(int port, String user, byte[] modListBytes) throws Exception {
    try (Protocol29Client cli = Protocol29Client.connect(port, 5000)) {
      Protocol29WireWrite.sendHandshake(cli.out(), user + ";127.0.0.1:" + port);
      cli.readUntil(p -> p.id == 0x02, 5000, "Handshake");
      Protocol29WireWrite.sendLogin(cli.out(), 29, user, "",
          Protocol29ForgeClient.FORGE_MAGIC_SERVER_MODE, 0, 0, 0, 0);
      Protocol29ForgeClient.awaitHandshakeModList(cli, new ArrayList<String>());
      Protocol29WireWrite.sendCustomPayload(cli.out(), "Forge", modListBytes.length, modListBytes);
      Protocol29Packet kick = cli.readUntil(p -> p.id == 0xFF, 5000, "ModList rejection");
      Protocol29Scenario.require(cli.awaitEof(3000), "EOF after ModList rejection");
      return kick.strAt(0);
    }
  }

  private static Protocol29Scenario.Outcome customPayloadChannels(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    try (Protocol29Server srv = Protocol29Server.start(workDir, "f-chan", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-forge-custom-payload-channels\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        Protocol29ForgeClient.forgeLoginAndSync(cli, "ForgeChan", srv.port(),
            new String[] {Protocol29ForgeClient.FORGE_MOD_STR,
                Protocol29ForgeClient.PROBE_MOD_STR});

        Protocol29ForgeClient.sendUtf8(cli, "REGISTER",
            Protocol29ForgeClient.CH_FORGE + "\0" + Protocol29ForgeClient.CH_FML);

        String actForge1 = queryAndRead(cli, Protocol29ForgeClient.CH_FORGE,
            "CHECK_ACTIVE:" + Protocol29ForgeClient.CH_FORGE, "ACTIVE:");
        Protocol29Scenario.require("ACTIVE:WL:FORGE:forge=true:fml=false".equals(actForge1),
            "unexpected active check: " + actForge1);

        String actFml1 = queryAndRead(cli, Protocol29ForgeClient.CH_FORGE,
            "CHECK_ACTIVE:" + Protocol29ForgeClient.CH_FML, "ACTIVE:");
        Protocol29Scenario.require("ACTIVE:WL:FML:forge=true:fml=true".equals(actFml1),
            "unexpected FML active check: " + actFml1);

        String pong = queryAndRead(cli, Protocol29ForgeClient.CH_FORGE, "PING:alpha", "PONG:");
        Protocol29Scenario.require("PONG:alpha:forge=true:fml=true".equals(pong),
            "unexpected PONG: " + pong);

        String echo1 = queryAndRead(cli, Protocol29ForgeClient.CH_FML, "ECHO:beta", "FML_ECHO:");
        Protocol29Scenario.require("FML_ECHO:beta:player=ForgeChan:active=true".equals(echo1),
            "unexpected FML echo1: " + echo1);

        Protocol29ForgeClient.sendUtf8(cli, "UNREGISTER", Protocol29ForgeClient.CH_FORGE);
        String actForge2 = queryAndRead(cli, Protocol29ForgeClient.CH_FORGE,
            "CHECK_ACTIVE:" + Protocol29ForgeClient.CH_FORGE, "ACTIVE:");
        Protocol29Scenario.require("ACTIVE:WL:FORGE:forge=false:fml=false".equals(actForge2),
            "expected WL:FORGE inactive: " + actForge2);

        String echo2 = queryAndRead(cli, Protocol29ForgeClient.CH_FML, "ECHO:gamma", "FML_ECHO:");
        Protocol29Scenario.require("FML_ECHO:gamma:player=ForgeChan:active=true".equals(echo2),
            "expected WL:FML still active: " + echo2);

        Protocol29ForgeClient.sendUtf8(cli, "UNREGISTER", Protocol29ForgeClient.CH_FML);
        String echo3 = queryAndRead(cli, Protocol29ForgeClient.CH_FML, "ECHO:delta", "FML_ECHO:");
        Protocol29Scenario.require("FML_ECHO:delta:player=ForgeChan:active=false".equals(echo3),
            "expected WL:FML inactive: " + echo3);

        Protocol29ForgeClient.sendUtf8(cli, "REGISTER",
            Protocol29ForgeClient.CH_FORGE + "\0" + Protocol29ForgeClient.CH_FML);
        String actFml2 = queryAndRead(cli, Protocol29ForgeClient.CH_FORGE,
            "CHECK_ACTIVE:" + Protocol29ForgeClient.CH_FML, "ACTIVE:");
        Protocol29Scenario.require("ACTIVE:WL:FML:forge=true:fml=true".equals(actFml2),
            "expected WL:FML re-activated: " + actFml2);
        cli.disconnect("Quitting");

        trace.append("register=").append(actForge1).append('|').append(actFml1).append('\n')
            .append("forge_roundtrip=").append(pong).append('\n')
            .append("fml_roundtrip=").append(echo1).append('\n')
            .append("unregister_forge=").append(actForge2).append('|').append(echo2).append('\n')
            .append("unregister_fml=").append(echo3).append('|').append(actFml2).append('\n');
      }
      String sig = "channels=REGISTER+UNREGISTER(WL:FORGE+WL:FML),roundtrip=2handlers";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static String queryAndRead(Protocol29Client cli, String channel, String payload,
      String replyPrefix) throws Exception {
    int mark = cli.received().size();
    Protocol29ForgeClient.sendUtf8(cli, channel, payload);
    Protocol29Packet pkt = Protocol29ForgeClient.awaitChannelPrefix(
        cli, mark, channel, replyPrefix, 5000);
    return new String(pkt.bytes, StandardCharsets.UTF_8);
  }

  private static Protocol29Scenario.Outcome missingModsKick(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    try (Protocol29Server srv = Protocol29Server.start(workDir, "f-miss", jar, cfg);
        Protocol29Client watcher = Protocol29Client.connect(srv.port(), 5000)) {
      Protocol29ForgeClient.forgeLoginAndSync(watcher, "ModWatch", srv.port(),
          new String[] {Protocol29ForgeClient.FORGE_MOD_STR,
              Protocol29ForgeClient.PROBE_MOD_STR});

      List<String> missingEmpty = expectMissingMods(srv, watcher, "MissNone", new String[0],
          "joined with no mods");
      Protocol29Scenario.require(missingEmpty.size() == 1
          && Protocol29ForgeClient.PROBE_MOD_STR.equals(missingEmpty.get(0)),
          "unexpected missing mods list (empty): " + missingEmpty);

      List<String> missingVer = expectMissingMods(srv, watcher, "MissVer",
          new String[] {Protocol29ForgeClient.FORGE_MOD_STR, "mod_WorldlineForgeProto wrong"},
          "joined with: [MinecraftForge 3.3.8.152, WorldlineForgeProto wrong]");
      Protocol29Scenario.require(missingVer.size() == 1
          && Protocol29ForgeClient.PROBE_MOD_STR.equals(missingVer.get(0)),
          "unexpected missing mods list (wrong ver): " + missingVer);

      watcher.chatFence("AFTER_MISSING_OK");
      watcher.disconnect("Quitting");

      String trace = "scenario=p29-forge-missing-mods-kick\n"
          + "empty_modlist_missing=" + String.join(",", missingEmpty) + "\n"
          + "wrong_ver_missing=" + String.join(",", missingVer) + "\n"
          + "watcher_saw_leave_chat=true\n"
          + "server_healthy_after_kicks=true\n";
      String sig = "missingMods=type3(empty+wrongVer)->disconnect,healthy=true";
      return new Protocol29Scenario.Outcome(trace, sig);
    }
  }

  private static List<String> expectMissingMods(Protocol29Server srv, Protocol29Client watcher,
      String user, String[] mods, String expectedLog) throws Exception {
    int logMark = srv.logCount();
    int watchMark = watcher.received().size();
    try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
      Protocol29WireWrite.sendHandshake(cli.out(), user + ";127.0.0.1:" + srv.port());
      cli.readUntil(p -> p.id == 0x02, 5000, "Handshake");
      Protocol29WireWrite.sendLogin(cli.out(), 29, user, "",
          Protocol29ForgeClient.FORGE_MAGIC_SERVER_MODE, 0, 0, 0, 0);
      Protocol29ForgeClient.awaitHandshakeModList(cli, new ArrayList<String>());

      byte[] modList = Protocol29ForgeClient.encodeModList(mods, true);
      Protocol29WireWrite.sendCustomPayload(cli.out(), "Forge", modList.length, modList);

      Protocol29Packet pkt = cli.readUntil(
          p -> p.id == 0xFA && "Forge".equals(p.strAt(0)) && p.bytes.length > 0
              && (p.bytes[0] & 0xFF) == 3,
          5000, "Forge PacketMissingMods type 3");
      Protocol29Scenario.require(cli.awaitEof(3000), "EOF after PacketMissingMods");
      srv.awaitLogSince(logMark, expectedLog, 5);
      Protocol29Helpers.findOrReadSince(watcher, watchMark,
          p -> p.id == 0x03 && p.strAt(0).contains(user + " left the game."),
          5000, user + " leave chat");
      return Protocol29ForgeClient.decodeMissingMods(pkt.bytes).mods;
    }
  }
}
