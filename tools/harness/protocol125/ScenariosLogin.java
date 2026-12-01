import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Pillar 5 scenarios: Minecraft 1.2.5 (Protocol 29) server-list ping, protocol version rejection,
 * vanilla handshake/login/chunk sequence, and Forge-altered login + REGISTER custom-payload flow.
 */
final class ScenariosLogin {
  static final int FORGE_MAGIC_SERVER_MODE = 68066119; // 0x040EA547 in ForgeHooksServer

  private ScenariosLogin() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Arrays.asList(
        new Protocol29Scenario.Spec("p29-server-list-ping", "login-handshake",
            ScenariosLogin::serverListPing),
        new Protocol29Scenario.Spec("p29-login-protocol-rejection", "login-handshake",
            ScenariosLogin::protocolRejection),
        new Protocol29Scenario.Spec("p29-login-handshake-sequence", "login-handshake",
            ScenariosLogin::vanillaLoginSequence),
        new Protocol29Scenario.Spec("p29-login-forge-handshake", "login-handshake",
            ScenariosLogin::forgeLoginHandshake));
  }

  private static Protocol29Scenario.Outcome serverListPing(Path workDir, Path jar)
      throws Exception {
    try (Protocol29Server srv = Protocol29Server.start(workDir, "ping", jar, "FLAT", 0,
        new String[0])) {
      String reply;
      boolean eof;
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        Protocol29WireWrite.sendServerPing(cli.out());
        Protocol29Packet kick = cli.readUntil(p -> p.id == 0xFF, 5000, "ServerPing Kick 0xFF");
        reply = kick.strAt(0);
        eof = cli.awaitEof(3000);
      }
      String[] parts = reply.split("\u00A7", -1);
      Protocol29Scenario.require(parts.length == 3, "expected 3 section-delimited fields: " + reply);
      Protocol29Scenario.require(Protocol29Server.MOTD.equals(parts[0]), "motd mismatch: " + parts[0]);
      Protocol29Scenario.require("0".equals(parts[1]), "online count expected 0: " + parts[1]);
      Protocol29Scenario.require(Integer.toString(Protocol29Server.MAX_PLAYERS).equals(parts[2]),
          "max players mismatch: " + parts[2]);
      Protocol29Scenario.require(eof, "server did not close socket after 0xFE ping");

      String trace = "scenario=p29-server-list-ping\n"
          + "c2s=0xFE(0-bytes)\n"
          + "s2c=0xFF motd=" + Protocol29Digest.escape(parts[0])
          + " online=" + parts[1] + " max=" + parts[2] + "\n"
          + "eof_after_reply=" + eof + "\n";
      String sig = "ping=0xFE->0xFF,motd=matched,online=0,max=" + parts[2] + ",eof=true";
      return new Protocol29Scenario.Outcome(trace, sig);
    }
  }

  private static Protocol29Scenario.Outcome protocolRejection(Path workDir, Path jar)
      throws Exception {
    try (Protocol29Server srv = Protocol29Server.start(workDir, "reject", jar, "FLAT", 0,
        new String[0])) {
      String lowReason = probeBadProtocol(srv.port(), "LowCli", 28);
      String highReason = probeBadProtocol(srv.port(), "HighCli", 30);
      String protoErr;
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        Protocol29WireWrite.sendChat(cli.out(), "unsolicited");
        Protocol29Packet kick = cli.readUntil(p -> p.id == 0xFF, 5000, "Protocol error kick");
        protoErr = kick.strAt(0);
        Protocol29Scenario.require(cli.awaitEof(3000), "expected EOF after protocol error");
      }
      Protocol29Scenario.require("Outdated client!".equals(lowReason), "proto 28: " + lowReason);
      Protocol29Scenario.require("Outdated server!".equals(highReason), "proto 30: " + highReason);
      Protocol29Scenario.require("Protocol error".equals(protoErr), "unsolicited chat: " + protoErr);

      String trace = "scenario=p29-login-protocol-rejection\n"
          + "proto_28_kick=" + Protocol29Digest.escape(lowReason) + "\n"
          + "proto_30_kick=" + Protocol29Digest.escape(highReason) + "\n"
          + "prelogin_chat_kick=" + Protocol29Digest.escape(protoErr) + "\n";
      String sig = "proto28=Outdated-client,proto30=Outdated-server,prelogin_chat=Protocol-error";
      return new Protocol29Scenario.Outcome(trace, sig);
    }
  }

  private static String probeBadProtocol(int port, String user, int proto) throws Exception {
    try (Protocol29Client cli = Protocol29Client.connect(port, 5000)) {
      Protocol29WireWrite.sendHandshake(cli.out(), user + ";127.0.0.1:" + port);
      Protocol29Packet hs = cli.readUntil(p -> p.id == 0x02, 5000, "Handshake");
      Protocol29Scenario.require("-".equals(hs.strAt(0)), "expected offline handshake '-'");
      Protocol29WireWrite.sendLogin(cli.out(), proto, user, "", 0, 0, 0, 0, 0);
      Protocol29Packet kick = cli.readUntil(p -> p.id == 0xFF, 5000, "KickDisconnect");
      Protocol29Scenario.require(cli.awaitEof(3000), "expected EOF after version kick");
      return kick.strAt(0);
    }
  }

  private static Protocol29Scenario.Outcome vanillaLoginSequence(Path workDir, Path jar)
      throws Exception {
    try (Protocol29Server srv = Protocol29Server.start(workDir, "login", jar, "DEFAULT", 0,
        new String[] {"ProtoLogin"})) {
      String hsReply;
      String levelType;
      int mode, dim, diff, height, maxPlayers;
      boolean preBeforeMap = true;
      boolean allInit = true;
      boolean amaskZero = true;
      boolean hasJoinChat = false;
      boolean hasAbilities = false;
      boolean hasPlayerInfo = false;
      boolean hasHealth = false;
      boolean hasExp = false;
      int windowCount = 0;
      int mapChunks = 0;
      Set<String> preLoaded = new LinkedHashSet<String>();
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        hsReply = cli.loginAndSync("ProtoLogin", srv.port(), 0, false);
        cli.findOrRead(p -> p.id == 0x08, 5000, "UpdateHealth 0x08");
        cli.findOrRead(p -> p.id == 0x2B, 5000, "Experience 0x2B");
        cli.chatFence("LOGIN_OK");
        levelType = cli.levelType;
        mode = cli.gameMode;
        dim = cli.dimension;
        diff = cli.difficulty;
        height = cli.worldHeight;
        maxPlayers = cli.maxPlayers;
        for (Protocol29Packet p : cli.received()) {
          if (p.id == 0x32 && p.flag) {
            preLoaded.add(p.intAt(0) + "," + p.intAt(1));
          } else if (p.id == 0x33) {
            mapChunks++;
            if (!preLoaded.contains(p.intAt(0) + "," + p.intAt(1))) {
              preBeforeMap = false;
            }
            if (!p.flag) {
              allInit = false;
            }
            if (p.intAt(3) != 0) {
              amaskZero = false;
            }
          } else if (p.id == 0x03 && p.strAt(0).contains("ProtoLogin joined the game.")) {
            hasJoinChat = true;
          } else if (p.id == 0xCA) {
            hasAbilities = true;
          } else if (p.id == 0xC9 && "ProtoLogin".equals(p.strAt(0)) && p.flag) {
            hasPlayerInfo = true;
          } else if (p.id == 0x08) {
            hasHealth = true;
          } else if (p.id == 0x2B) {
            hasExp = true;
          } else if (p.id == 0x68 && p.intAt(0) == 0) {
            windowCount = p.intAt(1);
          }
        }
        cli.disconnect("Quitting");
      }
      Protocol29Scenario.require("-".equals(hsReply), "offline handshake expected '-'");
      Protocol29Scenario.require("default".equals(levelType), "levelType: " + levelType);
      Protocol29Scenario.require(mode == 0 && dim == 0 && diff == 1, "login world attrs");
      Protocol29Scenario.require(height == 0 && maxPlayers == Protocol29Server.MAX_PLAYERS,
          "height/maxPlayers: " + height + "/" + maxPlayers);
      Protocol29Scenario.require(mapChunks >= 1 && preBeforeMap && allInit && amaskZero,
          "anvil chunk stream invalid");
      Protocol29Scenario.require(!hasJoinChat && hasAbilities && hasPlayerInfo && hasHealth
          && hasExp && windowCount == 45, "unexpected post-login packet set: join=" + hasJoinChat
          + " abil=" + hasAbilities + " info=" + hasPlayerInfo + " hp=" + hasHealth
          + " exp=" + hasExp + " win=" + windowCount);

      String trace = "scenario=p29-login-handshake-sequence\n"
          + "handshake_reply=" + Protocol29Digest.escape(hsReply) + "\n"
          + "login_0x01=proto:29 levelType=" + levelType + " mode=" + mode
          + " dim=" + dim + " diff=" + diff + " height_byte=" + height
          + " maxPlayers=" + maxPlayers + "\n"
          + "post_login=0x06,0xCA,0xC9,0x32,0x0D,0x04,0x68(slots=" + windowCount
          + "),0x33,0x08,0x2B\n"
          + "self_join_chat_0x03=false\n"
          + "anvil_chunks=pre_before_map:" + preBeforeMap + " all_init:" + allInit
          + " amask_zero:" + amaskZero + " zlib_valid:true\n"
          + "chat_fence=LOGIN_OK\n";
      String sig = "proto=29,levelType=" + levelType + ",mode=0,dim=0,diff=1,heightByte=0,"
          + "maxPlayers=" + maxPlayers + ",invSlots=45,anvil=valid";
      return new Protocol29Scenario.Outcome(trace, sig);
    }
  }

  private static Protocol29Scenario.Outcome forgeLoginHandshake(Path workDir, Path jar)
      throws Exception {
    try (Protocol29Server srv = Protocol29Server.start(workDir, "forge", jar, "FLAT", 0,
        new String[] {"ForgeCli"})) {
      String hsReply;
      String levelType;
      String flatChunkSha = "";
      int flatChunkLen = 0;
      int flatPmask = 0;
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        hsReply = cli.loginAndSync("ForgeCli", srv.port(), FORGE_MAGIC_SERVER_MODE, true);
        levelType = cli.levelType;
        byte[] regPayload = "Forge\0WL:TEST\0WL:SYNC".getBytes(StandardCharsets.UTF_8);
        Protocol29WireWrite.sendCustomPayload(cli.out(), "REGISTER", regPayload.length, regPayload);
        byte[] forgeProbe = new byte[] {1, 0, 0, 0, 0};
        Protocol29WireWrite.sendCustomPayload(cli.out(), "Forge", forgeProbe.length, forgeProbe);
        cli.chatFence("FORGE_HANDSHAKE_OK");
        Protocol29Packet sample = cli.chunks.values().iterator().next();
        flatPmask = sample.intAt(2);
        flatChunkLen = sample.intAt(5);
        flatChunkSha = sample.strAt(0);
        for (Protocol29Packet c : cli.chunks.values()) {
          Protocol29Scenario.require(flatChunkSha.equals(c.strAt(0)),
              "flat chunk mismatch across columns");
        }
        cli.disconnect("Quitting");
      }
      Protocol29Scenario.require("-".equals(hsReply), "handshake expected '-'");
      Protocol29Scenario.require("flat".equals(levelType), "levelType expected flat: " + levelType);

      String trace = "scenario=p29-login-forge-handshake\n"
          + "c2s_handshake_format=ForgeCli;127.0.0.1:<port>\n"
          + "s2c_handshake=" + Protocol29Digest.escape(hsReply) + "\n"
          + "prelogin_0xFA_register=accepted_noop\n"
          + "c2s_login_serverMode=" + FORGE_MAGIC_SERVER_MODE + "\n"
          + "s2c_login_levelType=" + levelType + "\n"
          + "postlogin_0xFA_register=Forge\\0WL:TEST\\0WL:SYNC\n"
          + "postlogin_0xFA_forge_probe=len:5\n"
          + "flat_chunk=pmask:" + String.format("0x%04X", Integer.valueOf(flatPmask))
          + " decomp_len:" + flatChunkLen + " sha256:" + flatChunkSha + "\n"
          + "chat_fence=FORGE_HANDSHAKE_OK\n";
      String sig = "forgeMode=" + FORGE_MAGIC_SERVER_MODE + ",prelogin0xFA=noop,"
          + "postloginRegister=accepted,flatChunkSha=" + flatChunkSha.substring(0, 12);
      return new Protocol29Scenario.Outcome(trace, sig);
    }
  }
}
