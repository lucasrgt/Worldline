import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Version-2 client inputs ({@code OP P ARGS}): logins, then the packets a logged-in client sends
 * through its LockstepClient. Block offsets are relative to the client's feet cell, and the
 * {@code pset}, {@code pitem} and {@code pspawn} world inputs run in the client's dimension.
 */
final class LockstepPlayerInputs {
  static final List<String> OPS = Collections.unmodifiableList(Arrays.asList("login", "logout",
      "move", "look", "movelook", "flying", "steer", "slot", "dig-start", "dig-finish",
      "dig-status", "drop", "place", "use-air", "attack", "interact", "click", "close",
      "respawn", "chat", "sneak", "wake", "swing", "sign", "pset", "pfill", "pitem", "pspawn",
      "enchant", "stop-use", "sprint", "creative-slot", "abilities", "tp", "mpkt", "eof", "mute"));

  private final LockstepGame game;
  private final List<LockstepClient> clients;
  private final LockstepWorldInputs worlds;
  private final LockstepDigging digging;

  LockstepPlayerInputs(LockstepGame game, List<LockstepClient> clients, LockstepWorldInputs worlds,
      LockstepDigging digging) {
    this.game = game;
    this.clients = clients;
    this.worlds = worlds;
    this.digging = digging;
  }

  /** Version-2 client input: {@code OP P ARGS}; block offsets are relative to the client's feet cell. */
  String apply(String[] op) {
    int index = i(op[1]);
    if (op[0].equals("login")) {
      LockstepScript.require(!op[2].equals("anchor"), "the name anchor is reserved");
      LockstepScript.require(index == clients.size(), "login " + index + " must be client " + clients.size());
      LockstepConnection connection = new LockstepConnection(index, op[2]);
      LockstepClient client = new LockstepClient(connection, game.protocol(), game::itemHasWireNbt);
      if (op.length > 4) // the protocol version the login names
        client.loginVersion = i(op[4]);
      clients.add(client);
      game.connect(connection, op[3].equals("1"));
      return "i login " + index + " " + op[2] + " " + op[3] + (op.length > 4 ? " " + op[4] : "") + " 1";
    }
    LockstepScript.require(index >= 0 && index < clients.size(), "no client " + index);
    LockstepClient client = clients.get(index);
    StringBuilder line = new StringBuilder("i ").append(op[0]).append(' ').append(index);
    if (op[0].equals("eof")) { // the socket closes without Packet255, in any state, as a crashed client's does
      boolean open = client.state != LockstepClient.State.CLOSED;
      if (open) { // the reader meets the end of the stream; packets the client had not sent are lost
        client.connection.inbox.clear();
        client.connection.shutdown("disconnect.endOfStream", new Object[0]);
        client.state = LockstepClient.State.CLOSED;
      }
      return line.append(open ? " 1" : " 0").toString();
    }
    if (op[0].equals("mute")) { // in any state: a client that hangs, with its socket still open
      client.muted = true;
      return line.append(" 1").toString();
    }
    if (!client.playing())
      return line.append(" 0").toString();
    int bx = LockstepClient.floor(client.x), by = LockstepClient.floor(client.y),
        bz = LockstepClient.floor(client.z);
    switch (op[0]) {
      case "logout":
        client.disconnect();
        break;
      case "move":
        client.move(client.x + d(op[2]), client.y + d(op[3]), client.z + d(op[4]), op[5].equals("1"));
        line.append(' ').append(LockstepObserver.bits(client.x)).append(' ')
            .append(LockstepObserver.bits(client.y)).append(' ').append(LockstepObserver.bits(client.z));
        break;
      case "look":
        client.look(Float.parseFloat(op[2]), Float.parseFloat(op[3]), op[4].equals("1"));
        break;
      case "movelook": {
        double x = client.x + d(op[2]), y = client.y + d(op[3]), z = client.z + d(op[4]);
        float yaw = Float.parseFloat(op[5]), pitch = Float.parseFloat(op[6]);
        client.x = x;
        client.y = y;
        client.z = z;
        client.yaw = yaw;
        client.pitch = pitch;
        client.moveLook(x, y, y + LockstepClient.EYE, z, yaw, pitch, op[7].equals("1"));
        line.append(' ').append(LockstepObserver.bits(x)).append(' ').append(LockstepObserver.bits(y))
            .append(' ').append(LockstepObserver.bits(z));
        break;
      }
      case "tp": { // absolute coordinates, through the server's own NetServerHandler.teleportTo
        double x = d(op[2]), y = d(op[3]), z = d(op[4]);
        line.append(' ').append(LockstepObserver.bits(x)).append(' ').append(LockstepObserver.bits(y)).append(' ')
            .append(LockstepObserver.bits(z));
        return line.append(game.teleport(client.connection, x, y, z) ? " 1" : " 0").toString();
      }
      case "flying":
        client.flying(op[2].equals("1"));
        break;
      case "steer":
        client.steer(d(op[2]), d(op[3]), Float.parseFloat(op[4]), Float.parseFloat(op[5]));
        break;
      case "slot":
        client.selectSlot(i(op[2]));
        line.append(' ').append(op[2]);
        break;
      case "dig-start":
      case "dig-finish":
      case "dig-status": {
        int status = op[0].equals("dig-start") ? 0 : op[0].equals("dig-finish") ? 2 : i(op[2]);
        int first = op[0].equals("dig-status") ? 3 : 2;
        int x = bx + i(op[first]), y = by + i(op[first + 1]), z = bz + i(op[first + 2]), face = i(op[first + 3]);
        client.dig(status, x, y, z, face);
        if (status == 0)
          digging.start(client, x, y, z, face);
        else if (status == 2)
          digging.stop(index);
        line.append(' ').append(status).append(' ').append(x).append(' ').append(y).append(' ').append(z)
            .append(' ').append(face);
        break;
      }
      case "drop":
        client.dig(4, 0, 0, 0, 0);
        break;
      case "place": {
        int x = bx + i(op[2]), y = by + i(op[3]), z = bz + i(op[4]), face = i(op[5]);
        client.place(x, y, z, face, game.heldItem(client.connection),
            game.itemNbtWire(client.connection, true, 0));
        line.append(' ').append(x).append(' ').append(y).append(' ').append(z).append(' ').append(face);
        break;
      }
      case "use-air":
        client.place(-1, -1, -1, 255, game.heldItem(client.connection),
            game.itemNbtWire(client.connection, true, 0));
        break;
      case "attack":
      case "interact": {
        int target = game.nearestEntity(client.connection, op[2]);
        line.append(' ').append(op[2]).append(' ').append(target);
        if (target < 0)
          return line.append(" 0").toString();
        client.useEntity(target, op[0].equals("attack"));
        break;
      }
      case "click": {
        LockstepScript.require(op.length == 5 || (op.length == 6 && "bad".equals(op[5])),
            "click args: " + Arrays.toString(op));
        int slot = i(op[2]);
        boolean bad = op.length == 6;
        int[] predicted = slot == -999 ? null : game.containerSlot(client.connection, slot);
        byte[] nbt = bad || slot == -999 ? null : game.itemNbtWire(client.connection, false, slot);
        if (bad)
          predicted = predicted == null ? new int[] {1, 1, 0} : null;
        client.click(slot, i(op[3]), op[4].equals("1"), predicted, nbt);
        line.append(" w").append(client.window).append(' ').append(slot).append(' ').append(op[3]).append(' ')
            .append(op[4]).append(bad ? " bad" : "");
        break;
      }
      case "enchant":
        LockstepScript.require(client.protocol == LockstepClient.PROTOCOL_29, "enchant needs protocol 29");
        client.enchant(i(op[2]));
        line.append(" w").append(client.window).append(' ').append(op[2]);
        break;
      case "stop-use":
        client.dig(5, 0, 0, 0, 255);
        break;
      case "sprint":
        client.entityAction(op[2].equals("1") ? 4 : 5);
        line.append(' ').append(op[2]);
        break;
      case "creative-slot": {
        LockstepScript.require(client.protocol == LockstepClient.PROTOCOL_29, "creative-slot needs protocol 29");
        int slot = i(op[2]), id = op[3].equals("-1") ? -1 : LockstepRegistry.id("item", op[3]);
        int[] item = id < 0 ? null : new int[] {id, i(op[4]), i(op[5])};
        client.creativeSlot(slot, item, null);
        line.append(' ').append(slot).append(' ').append(id);
        break;
      }
      case "abilities":
        LockstepScript.require(client.protocol == LockstepClient.PROTOCOL_29, "abilities needs protocol 29");
        client.abilities(op[2].equals("1"), op[3].equals("1"), op[4].equals("1"), op[5].equals("1"));
        break;
      case "close":
        client.closeWindow();
        break;
      case "respawn":
        client.respawn();
        break;
      case "chat": {
        String message = String.join(" ", Arrays.copyOfRange(op, 2, op.length));
        client.chat(message);
        line.append(' ').append(message);
        break;
      }
      case "sneak":
        client.entityAction(op[2].equals("1") ? 1 : 2);
        line.append(' ').append(op[2]);
        break;
      case "wake":
        client.entityAction(3);
        break;
      case "swing":
        client.swing();
        break;
      case "sign": {
        int x = bx + i(op[2]), y = by + i(op[3]), z = bz + i(op[4]);
        String[] lines = new String[4];
        for (int row = 0; row < 4; row++)
          lines[row] = op.length > 5 + row && !op[5 + row].equals("-") ? op[5 + row] : "";
        client.sign(x, y, z, lines);
        line.append(' ').append(x).append(' ').append(y).append(' ').append(z);
        break;
      }
      case "mpkt": {
        LockstepScript.require(op.length == 4, "mpkt requires: mpkt <client> <channel> <hex-payload>");
        byte[] wire = LockstepModPackets.encode(op[2], op[3], game.getClass().getClassLoader());
        client.raw(wire);
        line.append(' ').append(op[2]).append(' ').append(wire.length).append(' ')
            .append(HexDigest.hex(HexDigest.sha256().digest(wire)).substring(0, 16));
        break;
      }
      case "pfill": {
        int x1 = bx + i(op[2]), y1 = by + i(op[3]), z1 = bz + i(op[4]);
        int x2 = bx + i(op[5]), y2 = by + i(op[6]), z2 = bz + i(op[7]);
        int fb = LockstepRegistry.id("block", op[8]), fm = i(op[9]);
        boolean any = false;
        game.select(client.dimension);
        try {
          for (int fx = x1; fx <= x2; fx++)
            for (int fy = y1; fy <= y2; fy++)
              for (int fz = z1; fz <= z2; fz++)
                any |= game.set(fx, fy, fz, fb, fm);
        } finally {
          game.select(0);
        }
        return "i pfill " + index + " " + x1 + " " + y1 + " " + z1 + " " + x2 + " " + y2 + " " + z2
            + " " + fb + " " + fm + " " + (any ? 1 : 0);
      }
      case "pset":
      case "pitem":
      case "pspawn": {
        int x = bx + i(op[2]), y = by + i(op[3]), z = bz + i(op[4]);
        String[] world = new String[op.length - 1];
        world[0] = op[0].substring(1);
        System.arraycopy(op, 2, world, 1, op.length - 2);
        game.select(client.dimension);
        try {
          String echo = worlds.world(world, x, y, z, client.dimension);
          return "i " + op[0] + " " + index + echo.substring(1 + world[0].length() + 1);
        } finally {
          game.select(0);
        }
      }
      default:
        throw new IllegalArgumentException("unknown player op: " + op[0]);
    }
    return line.append(" 1").toString();
  }

  private static double d(String value) {
    return Double.parseDouble(value);
  }

  private static int i(String value) {
    return Integer.parseInt(value);
  }
}
