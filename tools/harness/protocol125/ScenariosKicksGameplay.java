import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Gameplay kick edge cases (chat length/chars/spam, illegal stance/position/speed/flying,
 * unexpected post-login packet, slash commands, height limit) and {@code 0x09} Respawn (death
 * respawn + Overworld &lt;-&gt; Nether dimension transitions).
 */
final class ScenariosKicksGameplay {
  private ScenariosKicksGameplay() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Arrays.asList(
        new Protocol29Scenario.Spec("p29-kicks-chat-move-and-protocol", "login-kicks",
            ScenariosKicksGameplay::chatMoveAndProtocolKicks),
        new Protocol29Scenario.Spec("p29-respawn-death-and-nether", "login-kicks",
            ScenariosKicksGameplay::respawnDeathAndNether));
  }

  private static Protocol29Scenario.Outcome chatMoveAndProtocolKicks(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 0;
    cfg.allowFlight = false;
    cfg.ops = new String[] {"KickOp"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "kick-gp", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-kicks-chat-move-and-protocol\n");

      // 1) Chat too long (> 100 chars)
      StringBuilder longMsg = new StringBuilder();
      for (int i = 0; i < 101; i++) {
        longMsg.append('a');
      }
      String rLong = triggerKick(srv.port(), "KLong", c ->
          Protocol29WireWrite.sendChat(c.out(), longMsg.toString()));
      Protocol29Scenario.require("Chat message too long".equals(rLong), "long chat: " + rLong);

      // 2) Illegal character in chat (U+00A7)
      String rChar = triggerKick(srv.port(), "KChar", c ->
          Protocol29WireWrite.sendChat(c.out(), "bad\u00A7char"));
      Protocol29Scenario.require("Illegal characters in chat".equals(rChar), "bad char: " + rChar);

      // 3) Chat spam (> 200 counter at +20/msg)
      String rSpam = triggerKick(srv.port(), "KSpam", c -> {
        for (int i = 0; i < 12; i++) {
          Protocol29WireWrite.sendChat(c.out(), "spam" + i);
        }
      });
      Protocol29Scenario.require("disconnect.spam".equals(rSpam), "spam: " + rSpam);

      // 4) Illegal stance (stance - y = 2.0 > 1.65)
      String rStance = triggerKick(srv.port(), "KStance", c ->
          Protocol29WireExtra.sendPosition(c.out(), c.posX, c.posY, c.posY + 2.0D, c.posZ, true));
      Protocol29Scenario.require("Illegal stance".equals(rStance), "stance: " + rStance);

      // 5) Illegal position (|x| > 3.2E7)
      String rPos = triggerKick(srv.port(), "KPos", c ->
          Protocol29WireExtra.sendPosition(c.out(), 3.3E7D, c.posY, c.stance, c.posZ, true));
      Protocol29Scenario.require("Illegal position".equals(rPos), "pos: " + rPos);

      // 6) Moved too quickly (distSq > 100)
      String rFast = triggerKick(srv.port(), "KFast", c ->
          Protocol29WireExtra.sendPosition(c.out(), c.posX + 15.0D, c.posY, c.stance, c.posZ, true));
      Protocol29Scenario.require("You moved too quickly :( (Hacking?)".equals(rFast),
          "fast: " + rFast);

      // 7) Floating / flying kick (allow-flight=false, > 80 air ticks at y=5.5 onGround=false)
      String rFly = triggerKick(srv.port(), "KFly", c -> {
        c.posY = 5.5D;
        c.stance = 7.12D;
        for (int i = 0; i < 90; i++) {
          Protocol29WireExtra.sendPosition(c.out(), c.posX, c.posY, c.stance, c.posZ, false);
        }
      });
      Protocol29Scenario.require("Flying is not enabled on this server".equals(rFly),
          "fly: " + rFly);

      // 8) Unexpected post-login packet (0x02 Handshake after login)
      String rUnexp = triggerKick(srv.port(), "KUnexp", c ->
          Protocol29WireWrite.sendHandshake(c.out(), "late;127.0.0.1:0"));
      Protocol29Scenario.require("Protocol error, unexpected packet".equals(rUnexp),
          "unexp: " + rUnexp);

      // 9) Slash commands (/me, /tell online & missing), build-height chat, invalid hotbar slot
      try (Protocol29Client op = Protocol29Client.connect(srv.port(), 5000)) {
        op.loginAndSync("KickOp", srv.port(), 0, false);
        Protocol29WireWrite.sendChat(op.out(), "/me waves");
        op.readUntil(p -> p.id == 0x03 && p.strAt(0).contains("* KickOp waves"),
            5000, "/me chat");
        Protocol29WireWrite.sendChat(op.out(), "/tell MissingUser hello");
        op.readUntil(p -> p.id == 0x03 && p.strAt(0).contains("no player by that name"),
            5000, "/tell missing");
        Protocol29WireWrite.sendChat(op.out(), "/tell KickOp hiSelf");
        op.readUntil(p -> p.id == 0x03 && p.strAt(0).contains("whispers hiSelf"),
            5000, "/tell self");
        Protocol29WireWrite.sendPlace(op.out(), op.floorX(), 255, op.floorZ(), 1,
            Protocol29Packet.ItemSlot.empty());
        op.readUntil(p -> p.id == 0x03 && p.strAt(0).contains("Height limit for building is 256"),
            5000, "Height limit chat");
        int mark = srv.logCount();
        Protocol29WireWrite.sendHeldItem(op.out(), 9);
        srv.awaitLogSince(mark, "tried to set an invalid carried item", 5);
        op.disconnect("Quitting");
      }

      trace.append("chat_kicks=long:").append(Protocol29Digest.escape(rLong))
          .append(" char:").append(Protocol29Digest.escape(rChar))
          .append(" spam:").append(Protocol29Digest.escape(rSpam)).append('\n')
          .append("move_kicks=stance:").append(Protocol29Digest.escape(rStance))
          .append(" pos:").append(Protocol29Digest.escape(rPos))
          .append(" fast:").append(Protocol29Digest.escape(rFast))
          .append(" fly:").append(Protocol29Digest.escape(rFly)).append('\n')
          .append("postlogin_unexpected=").append(Protocol29Digest.escape(rUnexp)).append('\n')
          .append("edges=slash_me+tell+height256+badHotbar\n");
      String sig = "kicks=8reasons(chat3+move4+proto1),edges=me+tell+height256+hotbar9";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Scenario.Outcome respawnDeathAndNether(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 0;
    cfg.allowNether = true;
    cfg.ops = new String[] {"ProtoDim"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "resp-dim", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-respawn-death-and-nether\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoDim", srv.port(), 0, false);

        // 1) Death respawn in Survival: /kill (past 60-tick login invuln) -> C2S 0x09 -> S2C 0x09
        Protocol29Helpers.killSurvival(cli);
        Protocol29WireExtra.sendRespawn(cli.out(), 0, 1, 0, 256, "flat");
        Protocol29Packet rDeath = cli.readUntil(
            p -> p.id == 0x09 && p.intAt(0) == 0, 5000, "Death Respawn 0x09");
        Protocol29Scenario.require(rDeath.intAt(1) == 1 && rDeath.intAt(2) == 0
            && rDeath.intAt(3) == 256 && "flat".equals(rDeath.strAt(0)),
            "death respawn fields drift");
        cli.readUntil(p -> p.id == 0x0D, 5000, "Death respawn 0x0D");
        cli.echoPosition(true);
        cli.findOrRead(p -> p.id == 0x08 && p.intAt(0) == 20, 5000, "Respawn full hp 0x08");
        trace.append("death_respawn_0x09=dim:0 diff:1 mode:0 height:256 levelType:flat hp:20\n");

        // 2) Switch to Creative, build 4x5 Obsidian Nether portal + light with Flint & Steel
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoDim", 1);
        int px = cli.floorX() + 3;
        int pz = cli.floorZ();
        Protocol29Helpers.awaitChunk(cli, px, pz);
        Protocol29Packet.ItemSlot obs = Protocol29WireWrite.plainItem(49, 16, 0);
        Protocol29Packet.ItemSlot flint = Protocol29WireWrite.plainItem(259, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 0, obs);
        Protocol29Helpers.giveHotbar(cli, 1, flint);
        cli.chatFence("PORTAL_TOOLS");
        // Bottom row at y=4 (pz-1..pz+2), pillars at pz-1 & pz+2 (y=5..7), top at y=8
        for (int dz = -1; dz <= 2; dz++) {
          Protocol29Helpers.placeBlock(cli, 0, obs, px, 3, pz + dz, 1, 49);
        }
        for (int y = 4; y <= 6; y++) {
          Protocol29Helpers.placeBlock(cli, 0, obs, px, y, pz - 1, 1, 49);
          Protocol29Helpers.placeBlock(cli, 0, obs, px, y, pz + 2, 1, 49);
        }
        Protocol29Helpers.placeBlock(cli, 0, obs, px, 7, pz - 1, 1, 49);
        Protocol29Helpers.placeBlock(cli, 0, obs, px, 8, pz - 1, 3, 49);
        Protocol29Helpers.placeBlock(cli, 0, obs, px, 8, pz, 3, 49);
        Protocol29Helpers.placeBlock(cli, 0, obs, px, 7, pz + 2, 1, 49);
        Protocol29WireWrite.sendHeldItem(cli.out(), 1);
        Protocol29WireWrite.sendPlace(cli.out(), px, 4, pz, 1, flint);
        cli.readUntil(p -> p.id == 0x35 && p.intAt(3) == 90, 5000, "Nether Portal Block 90");

        // 3) Drain EntityPlayer.timeUntilPortal (starts at 20 on respawn) OUTSIDE the portal
        //    so setInPortal() sets inPortal=true instead of resetting timeUntilPortal=10, then
        //    stand inside portal (px+0.5, 5.0, pz+0.5) driving 0x0A ticks until 0x09 dim=-1.
        Protocol29Helpers.driveFlying(cli, 25, true);
        cli.chatFence("PORTAL_COOLDOWN");
        Protocol29Helpers.moveTo(cli, px + 0.5D, 5.0D, pz + 0.5D, true);
        Protocol29Packet toNether = awaitPortalRespawn(cli, -1, 15000);
        Protocol29Scenario.require(toNether.intAt(1) == 1 && toNether.intAt(2) == 1
            && toNether.intAt(3) == 256, "Nether Respawn fields");
        cli.readUntil(p -> p.id == 0x0D, 8000, "Nether arrival 0x0D");
        double npX = cli.posX, npY = cli.posY, npZ = cli.posZ;
        cli.echoPosition(true);
        cli.readUntil(p -> p.id == 0x33, 10000, "Nether MapChunk 0x33");
        trace.append("nether_respawn_0x09=dim:-1 diff:1 mode:1 height:256 chunk_0x33:true\n");

        // 4) Step 1 block perpendicular out of the Nether portal (into Teleporter's cleared air
        //    corridor), drain timeUntilPortal & timeInPortal, then step back in -> Overworld 0x09
        boolean portalAlongX = Math.abs(npX - Math.round(npX)) < 0.01D;
        double outX = portalAlongX ? npX : npX + 1.0D;
        double outZ = portalAlongX ? npZ + 1.0D : npZ;
        Protocol29Helpers.moveTo(cli, outX, npY, outZ, true);
        Protocol29Helpers.driveFlying(cli, 25, true);
        cli.chatFence("NETHER_COOLDOWN");
        Protocol29Helpers.moveTo(cli, npX, npY, npZ, true);
        Protocol29Packet backOw = awaitPortalRespawn(cli, 0, 15000);
        Protocol29Scenario.require(backOw.intAt(0) == 0 && backOw.intAt(3) == 256,
            "Overworld return fields");
        trace.append("return_respawn_0x09=dim:0 diff:1 mode:1 height:256\n");
        cli.disconnect("Quitting");
      }
      String sig = "death0x09=dim0+hp20,nether0x09=dim-1+chunk,return0x09=dim0";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Packet awaitPortalRespawn(Protocol29Client cli, int expectDim,
      int timeoutMs) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
    long nextFly = System.nanoTime();
    while (System.nanoTime() < deadline) {
      long now = System.nanoTime();
      if (now >= nextFly) {
        Protocol29WireWrite.sendFlying(cli.out(), true);
        nextFly = now + TimeUnit.MILLISECONDS.toNanos(20);
      }
      try {
        Protocol29Packet p = cli.readNext(25);
        if (p == null) {
          throw new IllegalStateException("EOF waiting for portal Respawn dim=" + expectDim);
        }
        if (p.id == 0x09 && p.intAt(0) == expectDim) {
          return p;
        }
      } catch (java.net.SocketTimeoutException ignored) {
      }
    }
    throw new IllegalStateException("timed out waiting for portal Respawn dim=" + expectDim);
  }

  private interface ClientAction {
    void run(Protocol29Client cli) throws Exception;
  }

  private static String triggerKick(int port, String user, ClientAction action) throws Exception {
    try (Protocol29Client cli = Protocol29Client.connect(port, 5000)) {
      cli.loginAndSync(user, port, 0, false);
      action.run(cli);
      Protocol29Packet kick = cli.readUntil(p -> p.id == 0xFF, 8000, "Kick " + user);
      Protocol29Scenario.require(cli.awaitEof(3000), "EOF after kick " + user);
      return kick.strAt(0);
    }
  }
}
