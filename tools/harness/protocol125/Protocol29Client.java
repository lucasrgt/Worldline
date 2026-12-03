import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * Bounded-deadline Protocol 29 loopback TCP client. Automatically answers server {@code 0x00}
 * KeepAlive packets while polling for expected S2C frames, with zero fixed sleeps.
 */
final class Protocol29Client implements AutoCloseable {
  private final Socket socket;
  private final DataInputStream in;
  private final OutputStream rawOut;
  private final DataOutputStream out;
  private final List<Protocol29Packet> received = new ArrayList<Protocol29Packet>();

  int entityId = -1;
  String levelType = "";
  int gameMode;
  int dimension;
  int difficulty;
  int worldHeight;
  int maxPlayers;
  int spawnX;
  int spawnY;
  int spawnZ;
  double posX;
  double posY;
  double stance;
  double posZ;
  float yaw;
  float pitch;
  boolean posAcked;
  final Map<String, Protocol29Packet> chunks = new LinkedHashMap<String, Protocol29Packet>();

  private Protocol29Client(Socket socket) throws IOException {
    this.socket = socket;
    this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream(), 16384));
    this.rawOut = socket.getOutputStream();
    this.out = new DataOutputStream(rawOut);
  }

  static Protocol29Client connect(int port, int timeoutMs) throws IOException {
    Socket s = new Socket();
    s.setTcpNoDelay(true);
    s.connect(new InetSocketAddress("127.0.0.1", port), timeoutMs);
    s.setSoTimeout(timeoutMs);
    return new Protocol29Client(s);
  }

  DataOutputStream out() {
    return out;
  }

  OutputStream rawOut() {
    return rawOut;
  }

  List<Protocol29Packet> received() {
    return received;
  }

  int floorX() {
    return (int) Math.floor(posX);
  }

  int floorY() {
    return (int) Math.floor(posY);
  }

  int floorZ() {
    return (int) Math.floor(posZ);
  }

  Protocol29Packet readNext(int timeoutMs) throws IOException {
    socket.setSoTimeout(timeoutMs);
    int id = in.read();
    if (id < 0) {
      return null;
    }
    socket.setSoTimeout(Math.max(timeoutMs, 5000));
    Protocol29Packet pkt = Protocol29Codec.readPacketBody(id, in);
    if (pkt.id == 0x00) {
      Protocol29WireWrite.sendKeepAlive(out, pkt.intAt(0));
    }
    record(pkt);
    return pkt;
  }

  Protocol29Packet findOrRead(Predicate<Protocol29Packet> match, int timeoutMs, String what)
      throws IOException {
    for (Protocol29Packet p : received) {
      if (match.test(p)) {
        return p;
      }
    }
    return readUntil(match, timeoutMs, what);
  }

  Protocol29Packet readUntil(Predicate<Protocol29Packet> match, int timeoutMs, String what)
      throws IOException {
    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
    while (true) {
      long remMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
      if (remMs <= 0L) {
        throw new IOException("timed out waiting for " + what + " after " + timeoutMs
            + "ms; recent=" + recentSummary(12));
      }
      int slice = (int) Math.min(remMs, 100L);
      try {
        Protocol29Packet pkt = readNext(slice);
        if (pkt == null) {
          throw new IOException("unexpected EOF waiting for " + what);
        }
        if (match.test(pkt)) {
          return pkt;
        }
      } catch (SocketTimeoutException ignored) {
        if (posAcked) {
          Protocol29WireWrite.sendFlying(out, true);
        }
      }
    }
  }

  boolean awaitEof(int timeoutMs) throws IOException {
    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
    while (true) {
      long remMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
      if (remMs <= 0L) {
        return false;
      }
      int slice = (int) Math.min(remMs, 300L);
      try {
        Protocol29Packet pkt = readNext(slice);
        if (pkt == null) {
          return true;
        }
      } catch (SocketTimeoutException ignored) {
      } catch (IOException closed) {
        return true;
      }
    }
  }

  /** Performs Protocol 29 handshake + login and waits until initial spawn/chunk/position arrive. */
  String loginAndSync(String username, int port, int serverMode, boolean preLoginCustomPayload)
      throws IOException {
    Protocol29WireWrite.sendHandshake(out, username + ";127.0.0.1:" + port);
    Protocol29Packet hs = readUntil(p -> p.id == 0x02 || p.id == 0xFF, 5000, "Handshake");
    if (hs.id == 0xFF) {
      throw new IOException("rejected during handshake: " + hs.strAt(0));
    }
    if (preLoginCustomPayload) {
      Protocol29WireWrite.sendCustomPayload(out, "REGISTER", 5,
          new byte[] {'F', 'o', 'r', 'g', 'e'});
    }
    Protocol29WireWrite.sendLogin(out, 29, username, "", serverMode, 0, 0, 0, 0);
    Protocol29Packet login = readUntil(p -> p.id == 0x01 || p.id == 0xFF, 5000, "Login");
    if (login.id == 0xFF) {
      throw new IOException("rejected during login: " + login.strAt(0));
    }
    boolean gotSpawn = false;
    boolean gotTime = false;
    boolean gotPos = false;
    boolean gotItems = false;
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (!(gotSpawn && gotTime && gotPos && gotItems)) {
      long remMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
      if (remMs <= 0L) {
        throw new IOException("incomplete post-login sync: spawn=" + gotSpawn + " time=" + gotTime
            + " pos=" + gotPos + " items=" + gotItems);
      }
      try {
        Protocol29Packet pkt = readNext((int) Math.min(remMs, 200L));
        if (pkt == null) {
          throw new IOException("EOF during post-login sync");
        }
        if (pkt.id == 0x06) {
          gotSpawn = true;
        } else if (pkt.id == 0x04) {
          gotTime = true;
        } else if (pkt.id == 0x0D) {
          gotPos = true;
        } else if (pkt.id == 0x68) {
          gotItems = true;
        } else if (pkt.id == 0xFF) {
          throw new IOException("kicked during post-login sync: " + pkt.strAt(0));
        }
      } catch (SocketTimeoutException ignored) {
      }
    }
    echoPosition(true);
    posAcked = true;
    readUntil(p -> p.id == 0x33, 5000, "initial Anvil MapChunk 0x33");
    return hs.strAt(0);
  }

  void echoPosition(boolean onGround) throws IOException {
    Protocol29WireWrite.sendPositionLook(out, posX, posY, stance, posZ, yaw, pitch, onGround);
  }

  void lookAt(float newYaw, float newPitch) throws IOException {
    this.yaw = newYaw;
    this.pitch = newPitch;
    echoPosition(true);
  }

  void chatFence(String token) throws IOException {
    Protocol29WireWrite.sendChat(out, token);
    readUntil(p -> p.id == 0x03 && p.strAt(0).contains(token), 5000, "chat fence " + token);
  }

  void disconnect(String reason) {
    try {
      Protocol29WireWrite.sendDisconnect(out, reason);
    } catch (IOException ignored) {
    }
  }

  private void record(Protocol29Packet pkt) {
    received.add(pkt);
    if (pkt.id == 0x01) {
      entityId = pkt.intAt(0);
      levelType = pkt.strAt(1);
      gameMode = pkt.intAt(1);
      dimension = pkt.intAt(2);
      difficulty = pkt.intAt(3);
      worldHeight = pkt.intAt(4);
      maxPlayers = pkt.intAt(5);
    } else if (pkt.id == 0x06) {
      spawnX = pkt.intAt(0);
      spawnY = pkt.intAt(1);
      spawnZ = pkt.intAt(2);
    } else if (pkt.id == 0x0D) {
      posX = pkt.doubleAt(0);
      stance = pkt.doubleAt(1);
      posY = pkt.doubleAt(2);
      posZ = pkt.doubleAt(3);
      yaw = pkt.floats[0];
      pitch = pkt.floats[1];
    } else if (pkt.id == 0x33) {
      chunks.put(pkt.intAt(0) + "," + pkt.intAt(1), pkt);
    }
  }

  private String recentSummary(int n) {
    StringBuilder sb = new StringBuilder();
    int shown = 0;
    for (int i = received.size() - 1; i >= 0 && shown < n; i--) {
      Protocol29Packet p = received.get(i);
      if (p.id == 0x33 || p.id == 0x32 || p.id == 0x04 || p.id == 0x00) {
        continue;
      }
      if (shown > 0) {
        sb.append(',');
      }
      shown++;
      sb.append(p.hexId()).append(':').append(p.name);
      if (p.id == 0x28 || p.id == 0x18 || p.id == 0x15 || p.id == 0x26 || p.id == 0x1D
          || p.id == 0x67 || p.id == 0x03 || p.id == 0x35) {
        sb.append('(');
        if (p.id == 0x35) {
          sb.append(p.intAt(0)).append(',').append(p.intAt(1)).append(',').append(p.intAt(2))
              .append('=').append(p.intAt(3)).append(':').append(p.intAt(4));
        } else if (p.ints.length > 0) {
          sb.append(p.intAt(0));
        }
        if (p.strings.length > 0) {
          sb.append(':').append(p.strAt(0));
        }
        sb.append(')');
      }
    }
    return sb.toString();
  }

  @Override
  public void close() {
    try {
      socket.close();
    } catch (IOException ignored) {
    }
  }
}
