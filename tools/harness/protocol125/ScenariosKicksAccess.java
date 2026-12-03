import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

/**
 * Protocol 29 server access-control and login policy kicks: online server-list ping ({@code 0xFE}),
 * duplicate login kick, server-full kick, admin kick + {@code 0xC9} offline leave, player ban +
 * pardon, IP ban + pardon, and whitelist enforce + allow.
 */
final class ScenariosKicksAccess {
  private ScenariosKicksAccess() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Collections.singletonList(
        new Protocol29Scenario.Spec("p29-kicks-access-and-policy", "login-kicks",
            ScenariosKicksAccess::accessAndPolicyKicks));
  }

  private static Protocol29Scenario.Outcome accessAndPolicyKicks(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.maxPlayers = 2;
    cfg.ops = new String[] {"Pol1"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "kick-pol", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-kicks-access-and-policy\n");

      try (Protocol29Client p1 = Protocol29Client.connect(srv.port(), 5000)) {
        p1.loginAndSync("Pol1", srv.port(), 0, false);

        // 1) Server-list ping 0xFE with 1 player online (max=2)
        try (Protocol29Client ping = Protocol29Client.connect(srv.port(), 5000)) {
          Protocol29WireWrite.sendServerPing(ping.out());
          Protocol29Packet reply = ping.readUntil(p -> p.id == 0xFF, 5000, "Online 0xFE ping");
          String[] parts = reply.strAt(0).split("\u00A7", -1);
          Protocol29Scenario.require(parts.length == 3 && "1".equals(parts[1])
              && "2".equals(parts[2]), "unexpected online ping: " + reply.strAt(0));
          Protocol29Scenario.require(ping.awaitEof(3000), "ping EOF expected");
          trace.append("ping_online_0xFE=online:1 max:2\n");
        }

        // 2) Duplicate login kicks existing session with "You logged in from another location"
        try (Protocol29Client p1Dup = Protocol29Client.connect(srv.port(), 5000)) {
          p1Dup.loginAndSync("Pol1", srv.port(), 0, false);
          Protocol29Packet dupKick = p1.readUntil(p -> p.id == 0xFF, 5000, "Duplicate login kick");
          Protocol29Scenario.require("You logged in from another location".equals(dupKick.strAt(0)),
              "dup kick: " + dupKick.strAt(0));
          Protocol29Scenario.require(p1.awaitEof(3000), "dup kick EOF");
          trace.append("duplicate_login_kick=").append(Protocol29Digest.escape(dupKick.strAt(0)))
              .append('\n');

          // 3) Server full (max=2: Pol1 + Pol2 online, Pol3 rejected)
          try (Protocol29Client p2 = Protocol29Client.connect(srv.port(), 5000)) {
            p2.loginAndSync("Pol2", srv.port(), 0, false);
            String fullKick = probeLoginKick(srv.port(), "Pol3");
            Protocol29Scenario.require("The server is full!".equals(fullKick),
                "full kick: " + fullKick);
            trace.append("server_full_kick=").append(Protocol29Digest.escape(fullKick))
                .append('\n');

            // 4) Admin kick + observer receives 0xC9 PlayerInfo(online=false)
            srv.command("kick Pol2");
            Protocol29Packet admKick = p2.readUntil(p -> p.id == 0xFF, 5000, "Admin kick");
            Protocol29Scenario.require("Kicked by admin".equals(admKick.strAt(0)),
                "admin kick: " + admKick.strAt(0));
            Protocol29Scenario.require(p2.awaitEof(3000), "admin kick EOF");
            p1Dup.readUntil(p -> p.id == 0xC9 && "Pol2".equals(p.strAt(0)) && !p.flag,
                5000, "PlayerInfo 0xC9 offline for Pol2");
            trace.append("admin_kick=").append(Protocol29Digest.escape(admKick.strAt(0)))
                .append(" peer_0xC9_offline:true\n");
          }

          // 5) Player ban + pardon
          int mark = srv.logCount();
          srv.command("ban Pol2");
          srv.awaitLogSince(mark, "Banning Pol2", 5);
          String banKick = probeLoginKick(srv.port(), "Pol2");
          Protocol29Scenario.require("You are banned from this server!".equals(banKick),
              "ban kick: " + banKick);
          mark = srv.logCount();
          srv.command("pardon Pol2");
          srv.awaitLogSince(mark, "Pardoning Pol2", 5);
          trace.append("player_ban_kick=").append(Protocol29Digest.escape(banKick)).append('\n');

          // 6) IP ban + pardon-ip
          mark = srv.logCount();
          srv.command("ban-ip 127.0.0.1");
          srv.awaitLogSince(mark, "Banning ip 127.0.0.1", 5);
          String ipKick = probeLoginKick(srv.port(), "Pol2");
          Protocol29Scenario.require("Your IP address is banned from this server!".equals(ipKick),
              "ip ban kick: " + ipKick);
          mark = srv.logCount();
          srv.command("pardon-ip 127.0.0.1");
          srv.awaitLogSince(mark, "Pardoning ip 127.0.0.1", 5);
          trace.append("ip_ban_kick=").append(Protocol29Digest.escape(ipKick)).append('\n');

          p1Dup.disconnect("Quitting");
        }
      }
      // 7) Whitelist enforcement (whiteListEnforced is read at startup in ServerConfigurationManager)
      Protocol29Server.Config wlCfg = new Protocol29Server.Config();
      wlCfg.whiteList = true;
      wlCfg.ops = new String[] {"WlOp"};
      try (Protocol29Server wlSrv = Protocol29Server.start(workDir, "kick-wl", jar, wlCfg)) {
        String wlKick = probeLoginKick(wlSrv.port(), "Pol2");
        Protocol29Scenario.require("You are not white-listed on this server!".equals(wlKick),
            "whitelist kick: " + wlKick);
        int mark = wlSrv.logCount();
        wlSrv.command("whitelist add Pol2");
        wlSrv.awaitLogSince(mark, "Added pol2 to white-list", 5);
        try (Protocol29Client p2Ok = Protocol29Client.connect(wlSrv.port(), 5000)) {
          p2Ok.loginAndSync("Pol2", wlSrv.port(), 0, false);
          p2Ok.chatFence("WL_ALLOWED");
          p2Ok.disconnect("Quitting");
        }
        trace.append("whitelist_kick=").append(Protocol29Digest.escape(wlKick))
            .append(" after_add:allowed\n");
      }
      String sig = "ping=1/2,dup=ok,full=ok,admin=ok+0xC9off,ban=ok,ipBan=ok,whitelist=kick+allow";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static String probeLoginKick(int port, String user) throws Exception {
    try (Protocol29Client cli = Protocol29Client.connect(port, 5000)) {
      Protocol29WireWrite.sendHandshake(cli.out(), user + ";127.0.0.1:" + port);
      cli.readUntil(p -> p.id == 0x02, 5000, "Handshake " + user);
      Protocol29WireWrite.sendLogin(cli.out(), 29, user, "", 0, 0, 0, 0, 0);
      Protocol29Packet kick = cli.readUntil(p -> p.id == 0xFF, 5000, "Login Kick " + user);
      Protocol29Scenario.require(cli.awaitEof(3000), "expected EOF after login kick " + user);
      return kick.strAt(0);
    }
  }
}
