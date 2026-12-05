import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;

/**
 * Scripted Beta 1.7.3 client (protocol 14) on one socketless LockstepConnection. It writes the
 * exact wire bytes a vanilla client sends and reacts to the server's packets the way
 * NetClientHandler does where that reaction feeds back into the server: the handshake reply
 * starts the login, every server Packet13 teleport is echoed back with the client's bounding-box
 * y and eye stance, a rejected window transaction is acknowledged, open/close window packets set
 * the window id the next click uses, and health/respawn/kick packets update its state. Its only
 * physics is gravity (EntityLiving: motionY = (motionY - 0.08) * 0.98 per tick) down onto the
 * first solid or liquid cell under its feet column, which the twin reports from the server world
 * the client was sent; it does not collide horizontally. While playing it sends one movement
 * packet every tick: the scripted one, else a falling Packet11, else Packet10Flying, like
 * EntityClientPlayerMP.sendMotionUpdates.
 */
final class LockstepClient {
  static final int PROTOCOL = 14, PROTOCOL_29 = 29;
  static final float EYE = 1.62F;

  enum State { HANDSHAKE, LOGIN, PLAY, CLOSED }

  final LockstepConnection connection;
  final int protocol;
  private final java.util.function.IntPredicate hasNbt29;
  State state = State.HANDSHAKE;
  int entityId = -1, dimension, window, health = 20, food = 20;
  short action;
  boolean ground = true;
  /** Client position: x and z, and y of the bounding box bottom (feet). */
  double x, y, z;
  float yaw, pitch;
  String kick;
  private int movement;
  private double motionY;
  private MessageDigest received = HexDigest.sha256();
  /** Version 3/modded: k lines of the mod packets received this tick (LockstepModPackets); else null. */
  java.util.List<String> modPackets;
  private int receivedCount;

  LockstepClient(LockstepConnection connection, int protocol, java.util.function.IntPredicate hasNbt29) {
    this.connection = connection;
    this.protocol = protocol;
    this.hasNbt29 = hasNbt29;
    send(0x02, out -> LockstepWire.string(out, connection.name)); // Packet2Handshake
  }

  boolean playing() {
    return state == State.PLAY;
  }

  /** Cell kind for the client's gravity: 0 passable, 1 solid, 2 liquid. */
  interface Cells {
    int cell(int dimension, int x, int y, int z);
  }

  /** Called before the server's network phase: gravity, else the idle Packet10Flying. */
  void idle(Cells cells) {
    if (state == State.PLAY && movement == 0 && !fall(cells))
      flying(ground);
    movement = 0;
  }

  /** One client gravity step; false when the client stands on (or swims in) something. */
  private boolean fall(Cells cells) {
    int bx = floor(x), bz = floor(z), below = floor(y - 1.0E-7D);
    boolean onTop = Math.abs(below + 1 - y) < 1.0E-7D;
    if (y < 0D || cells.cell(dimension, bx, floor(y), bz) == 2
        || onTop && cells.cell(dimension, bx, below, bz) != 0) {
      motionY = 0D;
      return false;
    }
    motionY = (motionY - 0.08D) * 0.98D;
    double target = y + motionY;
    boolean landed = false;
    for (int cell = below; cell >= floor(target) && cell >= 0; cell--)
      if (cells.cell(dimension, bx, cell, bz) != 0) {
        target = cell + 1;
        landed = true;
        motionY = 0D;
        break;
      }
    move(x, target, z, landed);
    return true;
  }

  static int floor(double value) {
    int truncated = (int) value;
    return value < truncated ? truncated - 1 : truncated;
  }

  /**
   * Reads every packet that has reached the client's end of the socket since the last call,
   * hashing the bytes for the trace and queueing the client's replies for the next network phase.
   */
  void read() {
    for (byte[] wire : connection.receive()) {
      received.update(wire);
      receivedCount++;
      if (modPackets != null)
        LockstepModPackets.record(connection.index, wire, protocol, modPackets);
      react(wire);
    }
  }

  /** Count and first 16 hex digits of SHA-256 over the server-to-client bytes since the last call. */
  String receivedSummary() {
    String summary = receivedCount + ":" + HexDigest.hex(received.digest()).substring(0, 16);
    received = HexDigest.sha256();
    receivedCount = 0;
    return summary;
  }

  private void react(byte[] wire) {
    try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(wire, 1, wire.length - 1))) {
      switch (wire[0] & 255) {
        case 0x02: // Packet2Handshake: offline mode answers "-"; the client logs in
          if (state == State.HANDSHAKE) {
            state = State.LOGIN;
            send(0x01, out -> LockstepWire.login(out, protocol, connection.name, LockstepLoaderHooks.isForge125()));
          }
          break;
        case 0x01: { // Packet1Login
          int[] info = LockstepWire.readLogin(in, protocol);
          entityId = info[0];
          dimension = info[1];
          state = State.PLAY;
          break;
        }
        case 0x08: // Packet8UpdateHealth
          health = in.readShort();
          if (protocol == PROTOCOL_29)
            food = in.readShort();
          break;
        case 0x09: // Packet9Respawn
          dimension = protocol == PROTOCOL_29 ? in.readInt() : in.readByte();
          window = 0;
          break;
        case 0x0D: { // Packet13PlayerLookMove: x, eye y, feet y, z, yaw, pitch, ground
          double px = in.readDouble(), eye = in.readDouble();
          in.readDouble();
          double pz = in.readDouble();
          float pyaw = in.readFloat(), ppitch = in.readFloat();
          boolean pground = in.readBoolean();
          // NetClientHandler.handleFlying: setPositionAndRotation(x, eye, z), then echo
          // x, boundingBox.minY = eye - yOffset (1.62F), stance = posY = eye, z.
          x = px;
          y = eye - EYE;
          z = pz;
          motionY = 0D;
          yaw = pyaw;
          pitch = ppitch;
          moveLook(x, y, eye, z, yaw, pitch, pground);
          break;
        }
        case 0x64: // Packet100OpenWindow
          window = in.readByte();
          break;
        case 0x65: // Packet101CloseWindow
          window = 0;
          break;
        case 0x6A: { // Packet106Transaction: a rejected click is acknowledged
          int id = in.readByte();
          short number = in.readShort();
          if (in.readByte() == 0)
            send(0x6A, out -> {
              out.writeByte(id);
              out.writeShort(number);
              out.writeByte(1);
            });
          break;
        }
        case 0xFA: // Packet250CustomPayload (Forge handshake and mod GUIs)
          if (protocol == PROTOCOL_29)
            LockstepForgeClient.onCustomPayload(this, in);
          break;
        case 0xFF: // Packet255KickDisconnect
          kick = LockstepWire.readString(in);
          state = State.CLOSED;
          break;
        default:
          break;
      }
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  // Client-to-server packets. Coordinates are absolute; y is the bounding box bottom.

  void flying(boolean onGround) {
    ground = onGround;
    movement++;
    send(0x0A, out -> out.writeBoolean(onGround));
  }

  void move(double nx, double ny, double nz, boolean onGround) {
    x = nx;
    y = ny;
    z = nz;
    ground = onGround;
    movement++;
    send(0x0B, out -> {
      out.writeDouble(nx);
      out.writeDouble(ny);
      out.writeDouble(ny + EYE);
      out.writeDouble(nz);
      out.writeBoolean(onGround);
    });
  }

  void look(float nyaw, float npitch, boolean onGround) {
    yaw = nyaw;
    pitch = npitch;
    ground = onGround;
    movement++;
    send(0x0C, out -> {
      out.writeFloat(nyaw);
      out.writeFloat(npitch);
      out.writeBoolean(onGround);
    });
  }

  void moveLook(double nx, double ny, double stance, double nz, float nyaw, float npitch, boolean onGround) {
    ground = onGround;
    movement++;
    send(0x0D, out -> {
      out.writeDouble(nx);
      out.writeDouble(ny);
      out.writeDouble(stance);
      out.writeDouble(nz);
      out.writeFloat(nyaw);
      out.writeFloat(npitch);
      out.writeBoolean(onGround);
    });
  }

  /** A riding client's Packet13: y and stance -999, x/z carry the steering motion. */
  void steer(double motionX, double motionZ, float nyaw, float npitch) {
    yaw = nyaw;
    pitch = npitch;
    moveLook(motionX, -999.0D, -999.0D, motionZ, nyaw, npitch, ground);
  }

  void dig(int status, int bx, int by, int bz, int face) {
    send(0x0E, out -> {
      out.write(status);
      out.writeInt(bx);
      out.write(by);
      out.writeInt(bz);
      out.write(face);
    });
  }

  /** Packet15Place with the stack the client holds (direction 255 uses the item in the air). */
  void place(int bx, int by, int bz, int direction, int[] held, byte[] nbt) {
    send(0x0F, out -> {
      out.writeInt(bx);
      out.write(by);
      out.writeInt(bz);
      out.write(direction);
      LockstepWire.stackFor(out, protocol, held, nbt, hasNbt29);
    });
  }

  void useEntity(int target, boolean attack) {
    send(0x07, out -> {
      out.writeInt(entityId);
      out.writeInt(target);
      out.writeByte(attack ? 1 : 0);
    });
  }

  void respawn() {
    send(0x09, out -> LockstepWire.respawn(out, protocol, dimension));
  }

  void selectSlot(int slot) {
    send(0x10, out -> out.writeShort(slot));
  }

  void swing() {
    send(0x12, out -> {
      out.writeInt(entityId);
      out.writeByte(1);
    });
  }

  void entityAction(int actionState) {
    send(0x13, out -> {
      out.writeInt(entityId);
      out.writeByte(actionState);
    });
  }

  void closeWindow() {
    int id = window;
    window = 0;
    send(0x65, out -> out.writeByte(id));
  }

  /** Packet102WindowClick on the open window with the client's predicted result stack. */
  void click(int slot, int button, boolean shift, int[] predicted, byte[] nbt) {
    int id = window;
    short number = ++action;
    send(0x66, out -> {
      out.writeByte(id);
      out.writeShort(slot);
      out.writeByte(button);
      out.writeShort(number);
      out.writeBoolean(shift);
      LockstepWire.stackFor(out, protocol, predicted, nbt, hasNbt29);
    });
  }

  void enchant(int button) {
    int id = window;
    send(0x6C, out -> { out.writeByte(id); out.writeByte(button); });
  }

  void creativeSlot(int slot, int[] item, byte[] nbt) {
    send(0x6B, out -> { out.writeShort(slot); LockstepWire.stack29(out, item, nbt, hasNbt29); });
  }

  void abilities(boolean disableDamage, boolean flying, boolean allowFlying, boolean creative) {
    send(0xCA, out -> {
      out.writeBoolean(disableDamage); out.writeBoolean(flying);
      out.writeBoolean(allowFlying); out.writeBoolean(creative);
    });
  }

  void chat(String message) {
    send(0x03, out -> LockstepWire.string(out, message));
  }

  void sign(int bx, int by, int bz, String[] lines) {
    send(0x82, out -> {
      out.writeInt(bx); out.writeShort(by); out.writeInt(bz);
      for (String line : lines)
        LockstepWire.string(out, line);
    });
  }

  void disconnect() {
    send(0xFF, out -> LockstepWire.string(out, "Quitting"));
  }

  /**
   * The connection is lost: NetworkManager's reader meets the end of the stream and calls
   * networkShutdown("disconnect.endOfStream"); packets the client had not sent are lost with it.
   */
  void lose() {
    connection.inbox.clear();
    connection.shutdown("disconnect.endOfStream", new Object[0]);
    state = State.CLOSED;
  }

  void send(int id, LockstepWire.Body body) {
    raw(LockstepWire.packet(id, body));
  }

  void raw(byte[] wire) {
    if (state == State.CLOSED)
      return;
    connection.inbox.add(wire);
  }
}
