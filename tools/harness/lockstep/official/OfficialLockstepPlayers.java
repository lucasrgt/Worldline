import java.util.HashMap;
import java.util.Map;

/**
 * Official twin of MappedLockstepPlayers: the idle anchor, the socketless client logins, the
 * EntityPlayerMP behind each connection and the server-side player state read for the trace.
 */
final class OfficialLockstepPlayers {
  private final OfficialLockstepWorlds worlds;
  private final Map<LockstepConnection, OfficialLockstepConnection> connections = new HashMap<>();
  private dl actor; // EntityPlayerMP
  private LockstepConnection actorConnection;

  OfficialLockstepPlayers(OfficialLockstepWorlds worlds) {
    this.worlds = worlds;
  }

  int anchor(double x, double y, double z) {
    actor().c(x, y, z, 0F, 0F); // setLocationAndAngles
    worlds.server.f.c(actor); // playerLoggedIn
    return actor.aG;
  }

  private dl actor() {
    if (actor == null) {
      actor = new dl(worlds.server, worlds.world, "anchor", new pu(worlds.world));
      actor.a = OfficialLockstepNet.create(); // playerNetServerHandler
    }
    return actor;
  }

  void actor(LockstepConnection connection) {
    actorConnection = connection;
  }

  /** The player the world inputs act through: the anchor, or the actor connection's player. */
  dl acting() {
    return actorConnection == null ? actor() : playerOf(actorConnection);
  }

  void connect(LockstepConnection connection, boolean op) {
    if (op)
      worlds.server.f.e(connection.name); // configManager.opPlayer
    OfficialLockstepConnection manager = OfficialLockstepConnection.create(connection);
    ee login = LockstepSeeds.allocate(ee.class); // NetLoginHandler
    LockstepSeeds.write(login, ee.class, "e", worlds.server); // mcServer
    LockstepSeeds.write(login, ee.class, "i", ""); // serverId
    login.b = manager; // netManager
    manager.a(login); // setNetHandler
    manager.f = 0; // chunkDataSendCounter
    connections.put(connection, manager);
    LockstepSeeds.append(worlds.server.c, cu.class, "g", login);
  }

  dl playerOf(LockstepConnection connection) {
    me handler = connections.get(connection).handler();
    if (!(handler instanceof ha)) // NetServerHandler
      return null;
    return (dl) LockstepSeeds.read(handler, ha.class, "e"); // playerEntity
  }

  LockstepGame.PlayerView player(LockstepConnection connection) {
    dl player = playerOf(connection);
    if (player == null)
      return null;
    ha handler = (ha) connections.get(connection).handler();
    LockstepGame.PlayerView view = new LockstepGame.PlayerView();
    view.entityId = player.aG;
    view.dimension = player.s; // dimension
    view.health = player.ab; // health
    view.slot = player.i.c; // inventory.currentItem
    view.window = player.k.f; // currentCraftingInventory.windowId
    view.air = player.bC;
    view.fire = player.by;
    view.x = player.aP;
    view.y = player.aQ;
    view.z = player.aR;
    view.yaw = player.aV;
    view.pitch = player.aW;
    view.ground = player.ba;
    view.sleeping = player.L(); // func_22057_E (isPlayerSleeping)
    view.dead = player.bh;
    view.moved = (Boolean) LockstepSeeds.read(handler, ha.class, "m"); // hasMoved
    view.closed = handler.c; // connectionClosed
    view.inventory = new int[40][];
    for (int index = 0; index < 36; index++)
      view.inventory[index] = stack(player.i.a[index]); // mainInventory
    for (int index = 0; index < 4; index++)
      view.inventory[36 + index] = stack(player.i.b[index]); // armorInventory
    cl container = player.k; // Container
    view.container = new int[container.e.size()][]; // inventorySlots
    for (int index = 0; index < view.container.length; index++)
      view.container[index] = stack(((el) container.e.get(index)).a()); // Slot.getStack
    view.cursor = stack(player.i.j()); // getItemStack
    return view;
  }

  private static int[] stack(fy stack) { // ItemStack itemID c, stackSize a, getItemDamage h()
    return stack == null ? null : new int[] {stack.c, stack.a, stack.h()};
  }

  int[] containerSlot(LockstepConnection connection, int slot) {
    dl player = playerOf(connection);
    if (player == null || slot < 0 || slot >= player.k.e.size())
      return null;
    return stack(((el) player.k.e.get(slot)).a());
  }

  boolean teleport(LockstepConnection connection, double x, double y, double z) {
    dl player = playerOf(connection);
    if (player == null)
      return false;
    ((ha) connections.get(connection).handler()).a(x, y, z, player.aV, player.aW); // teleportTo
    return true;
  }

  int[] heldItem(LockstepConnection connection) {
    dl player = playerOf(connection);
    return player == null ? null : stack(player.i.b()); // getCurrentItem
  }

  float digStrength(LockstepConnection connection, int x, int y, int z) {
    dl player = playerOf(connection);
    if (player == null)
      return 0F;
    int id = player.aL.a(x, y, z); // worldObj.getBlockId
    return id == 0 ? 0F : na.m[id].a(player); // Block.blocksList[id].blockStrength
  }

  int nearestEntity(LockstepConnection connection, String type) {
    dl player = playerOf(connection);
    if (player == null)
      return -1;
    lq best = null;
    double distance = Double.MAX_VALUE;
    for (Object value : player.aL.b) { // worldObj.loadedEntityList
      lq entity = (lq) value;
      if (entity == player || !type.equals("any") && !type.equals(OfficialLockstepSinks.name(entity)))
        continue;
      double candidate = player.g(entity); // getDistanceSqToEntity
      if (candidate < distance) {
        distance = candidate;
        best = entity;
      }
    }
    return best == null ? -1 : best.aG;
  }
}
