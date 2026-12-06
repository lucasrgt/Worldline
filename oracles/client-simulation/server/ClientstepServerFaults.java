import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.server.MinecraftServer;

/**
 * Connect-mode server fault and edge-packet ops delegated from {@link ClientstepServer}:
 * mid-login/mid-play socket drops ({@code drop}), login kicks ({@code kick-login}), access control
 * ({@code access}), and valid-framed S2C edge packets ({@code s2c-edge}). Runs inside the
 * untouched official Beta 1.7.3 dedicated server JVM.
 */
final class ClientstepServerFaults {
  private ClientstepServerFaults() {
  }

  static boolean apply(MinecraftServer server, String[] op) {
    switch (op[0]) {
      case "drop":
        drop(server, op[1]);
        return true;
      case "kick-login":
        kickLogin(server, op);
        return true;
      case "access":
        access(server, op);
        return true;
      case "s2c-edge":
        s2cEdge(server, op[1], op[2]);
        return true;
      default:
        return false;
    }
  }

  private static void drop(MinecraftServer server, String mode) {
    jl nm = activeManager(server);
    if (nm == null) {
      throw new IllegalStateException("server drop " + mode + ": no active client connection");
    }
    try {
      Socket sock = (Socket) getField(nm, "h");
      if (sock == null) {
        return;
      }
      if ("eof".equals(mode)) {
        sock.close();
      } else if ("rst".equals(mode)) {
        sock.setSoLinger(true, 0);
        sock.close();
      } else if ("bad-packet".equals(mode)) {
        writeRaw(nm, new byte[] {(byte) 0xFE});
      } else if ("bad-dir".equals(mode)) {
        writeRaw(nm, new byte[] {(byte) 0x0E});
      } else if ("bad-str-neg".equals(mode)) {
        writeRawString(nm, -1);
      } else if ("bad-str-long".equals(mode)) {
        writeRawString(nm, 200);
      } else {
        throw new IllegalArgumentException("unknown server drop mode: " + mode);
      }
    } catch (Exception error) {
      throw new IllegalStateException("server drop " + mode + " failed", error);
    }
  }

  private static void writeRawString(jl nm, int len) throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeByte(0x03);
    out.writeShort(len);
    out.close();
    writeRaw(nm, raw.toByteArray());
  }

  private static void writeRaw(jl nm, byte[] bytes) throws IOException {
    OutputStream out = (OutputStream) getField(nm, "k");
    out.write(bytes);
    out.flush();
  }

  private static void kickLogin(MinecraftServer server, String[] op) {
    ee login = pendingLogin(server);
    if (login == null) {
      throw new IllegalStateException("server kick-login: no pending NetLoginHandler");
    }
    String reason = op.length >= 2
        ? String.join(" ", Arrays.copyOfRange(op, 1, op.length)) : "kicked";
    login.a(reason);
  }

  private static void access(MinecraftServer server, String[] op) {
    fc scm = server.f;
    switch (op[1]) {
      case "ban-player":
        scm.a(op[2]);
        break;
      case "unban-player":
        scm.b(op[2]);
        break;
      case "ban-ip":
        scm.c(op[2]);
        break;
      case "unban-ip":
        scm.d(op[2]);
        break;
      case "whitelist-on":
        setField(scm, "o", Boolean.TRUE);
        break;
      case "whitelist-off":
        setField(scm, "o", Boolean.FALSE);
        break;
      case "max-players":
        setField(scm, "e", Integer.valueOf(Integer.parseInt(op[2])));
        break;
      case "online-on":
        server.l = true;
        break;
      case "online-off":
        server.l = false;
        break;
      default:
        throw new IllegalArgumentException("unknown server access op: " + op[1]);
    }
  }

  private static void s2cEdge(MinecraftServer server, String name, String kind) {
    dl player = server.f.i(name);
    if (player == null) {
      throw new IllegalStateException("server s2c-edge: " + name + " not logged in");
    }
    ha net = player.a;
    switch (kind) {
      case "keepalive":
        net.b(new hs());
        break;
      case "entity-look":
        net.b(new lh(99980, (byte) 32, (byte) 16));
        break;
      case "bad-map-item":
        net.b(new w((short) 1, (short) 0, new byte[] {0, 0, 0}));
        break;
      case "bed-oob":
        net.b(new bg(3));
        net.b(new bg(-1));
        break;
      case "collect-edge":
        net.b(new cc(99999, 99999));
        break;
      case "weather-nonlightning": {
        df pkt = new df();
        pkt.a = 99998;
        pkt.e = 0;
        net.b(pkt);
        break;
      }
      case "unknown-entity":
        sendUnknownEntity(net, player);
        break;
      case "window-edge":
        net.b(new fw(99, 99, "Bad", 9));
        net.b(new fe(99, 0, null));
        net.b(new gr(99, new ArrayList<Object>()));
        net.b(new id(99, 0, 1));
        net.b(new ja(99, (short) 1, true));
        break;
      case "flying-idle": {
        fm pkt = new fm();
        pkt.g = true;
        net.b(pkt);
        break;
      }
      case "sign-edge":
        net.b(new ms(9999, 100, 9999, new String[] {"a", "b", "c", "d"}));
        net.b(new ms(0, 99, 0, new String[] {"a", "b", "c", "d"}));
        break;
      case "vehicle-edge": {
        ls unknown = new ls(player, 99);
        unknown.a = 99990;
        net.b(unknown);
        ls arrow = new ls(player, 60, 99999);
        arrow.a = 99991;
        arrow.e = 100;
        net.b(arrow);
        ls fireball = new ls(player, 63, 1);
        fireball.a = 99992;
        fireball.e = 100;
        net.b(fireball);
        break;
      }
      case "stat-edge":
        net.b(new ix(999999, 1));
        net.b(new ix(1000, 1));
        break;
      case "respawn-nether":
      case "respawn-overworld":
        server.f.f(player);
        break;
      case "named-held": {
        hu pkt = new hu(player);
        pkt.a = 99980;
        pkt.b = "EdgePeer";
        pkt.h = 276;
        net.b(pkt);
        net.b(pkt);
        break;
      }
      default:
        throw new IllegalArgumentException("unknown server s2c-edge kind: " + kind);
    }
  }

  private static void sendUnknownEntity(ha net, dl player) {
    net.b(new ef(99999, 0.1D, 0.1D, 0.1D));
    net.b(new mr(99999));
    net.b(new gc(99999, (byte) 2));
    net.b(new l(99999, 0, null));
    im edgeAnim = new im();
    edgeAnim.a = 99980;
    edgeAnim.b = 99;
    net.b(edgeAnim);
    im crouchAnim = new im();
    crouchAnim.a = 99980;
    crouchAnim.b = 4;
    net.b(crouchAnim);
    net.b(new gq(player, 1, 0, 100, 0));
    kn tp = new kn();
    tp.a = 99999;
    net.b(tp);
    io attach = new io();
    attach.a = 99999;
    attach.b = -1;
    net.b(attach);
    gq sleep = new gq();
    sleep.a = 99999;
    sleep.e = 0;
    net.b(sleep);
    im anim = new im();
    anim.a = 99999;
    anim.b = 1;
    net.b(anim);
    nc meta = new nc();
    meta.a = 99999;
    net.b(meta);
  }

  private static jl activeManager(MinecraftServer server) {
    ee pending = pendingLogin(server);
    if (pending != null) {
      return pending.b;
    }
    List<?> players = server.f.b;
    return players.isEmpty() ? null : ((dl) players.get(0)).a.b;
  }

  private static ee pendingLogin(MinecraftServer server) {
    List<?> pending = (List<?>) getField(server.c, "g");
    return pending.isEmpty() ? null : (ee) pending.get(pending.size() - 1);
  }

  private static Object getField(Object owner, String name) {
    try {
      Field field = owner.getClass().getDeclaredField(name);
      field.setAccessible(true);
      return field.get(owner);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("field read failed: " + name, error);
    }
  }

  private static void setField(Object owner, String name, Object value) {
    try {
      Field field = owner.getClass().getDeclaredField(name);
      field.setAccessible(true);
      field.set(owner, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("field write failed: " + name, error);
    }
  }
}
