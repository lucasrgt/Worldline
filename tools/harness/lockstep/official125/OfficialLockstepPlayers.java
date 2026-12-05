import java.util.HashMap;
import java.util.Map;

/** Official-name 1.2.5 players: logins, views (food, XP, potions, stack NBT) and container queries. */
final class OfficialLockstepPlayers {
  private final OfficialLockstepWorlds worlds;
  private final OfficialLockstepRegistry registry;
  private final Map<LockstepConnection, OfficialLockstepConnection> connections = new HashMap<>();
  private gi actor;
  private LockstepConnection actorConnection;

  OfficialLockstepPlayers(OfficialLockstepWorlds worlds, OfficialLockstepRegistry registry) {
    this.worlds = worlds;
    this.registry = registry;
  }

  int anchor(double x, double y, double z) {
    actor().c(x, y, z, 0F, 0F);
    worlds.server.h.c(actor);
    return actor.bd;
  }

  private gi actor() {
    if (actor == null) {
      actor = new gi(worlds.server, worlds.world, "anchor", new wd(worlds.world));
      actor.a = OfficialLockstepNet.create();
    }
    return actor;
  }

  void actor(LockstepConnection connection) {
    actorConnection = connection;
  }

  gi acting() {
    return actorConnection == null ? actor() : playerOf(actorConnection);
  }

  void connect(LockstepConnection connection, boolean op) {
    if (op)
      worlds.server.h.e(connection.name);
    OfficialLockstepConnection manager = OfficialLockstepConnection.create(connection);
    hu login = LockstepSeeds.allocate(hu.class);
    LockstepSeeds.write(login, hu.class, "e", worlds.server);
    LockstepSeeds.write(login, hu.class, "i", "");
    login.b = manager;
    manager.a(login);
    manager.f = 0;
    connections.put(connection, manager);
    LockstepSeeds.append(worlds.server.c, fk.class, "g", login);
  }

  gi playerOf(LockstepConnection connection) {
    uq handler = connections.get(connection).handler();
    if (!(handler instanceof mm))
      return null;
    return (gi) LockstepSeeds.read(handler, mm.class, "e");
  }

  boolean teleport(LockstepConnection connection, double x, double y, double z) {
    gi player = playerOf(connection);
    if (player == null)
      return false;
    ((mm) connections.get(connection).handler()).a(x, y, z, player.bs, player.bt); // teleportTo
    return true;
  }

  LockstepGame.PlayerView player(LockstepConnection connection) {
    gi player = playerOf(connection);
    if (player == null)
      return null;
    mm handler = (mm) connections.get(connection).handler();
    LockstepGame.PlayerView view = new LockstepGame.PlayerView();
    view.entityId = player.bd;
    view.dimension = player.w;
    view.health = LockstepSeeds.readInt(player, ne.class, "ap");
    view.slot = player.k.c;
    view.window = player.m.f;
    view.air = player.ba();
    view.fire = LockstepSeeds.readInt(player, tv.class, "c");
    view.x = player.bm;
    view.y = player.bn;
    view.z = player.bo;
    view.yaw = player.bs;
    view.pitch = player.bt;
    view.ground = player.bx;
    view.sleeping = player.Z();
    view.dead = player.bE;
    view.moved = (Boolean) LockstepSeeds.read(handler, mm.class, "r");
    view.closed = handler.c;
    ti food = (ti) LockstepSeeds.read(player, ih.class, "n");
    view.food = LockstepSeeds.readInt(food, ti.class, "a");
    view.saturation = ((Float) LockstepSeeds.read(food, ti.class, "b")).floatValue();
    view.exhaustion = ((Float) LockstepSeeds.read(food, ti.class, "c")).floatValue();
    view.foodTimer = LockstepSeeds.readInt(food, ti.class, "d");
    view.xpLevel = player.M;
    view.xpTotal = player.N;
    view.xp = player.O;
    view.gamemode = player.c.a();
    view.sprinting = player.aZ();
    view.effects = OfficialLockstepSinks.potions(player);
    view.inventory = new int[40][];
    view.inventoryNbt = new String[40];
    for (int index = 0; index < 36; index++) {
      kp item = player.k.a[index];
      view.inventory[index] = stack(item);
      view.inventoryNbt[index] = nbtHash(item);
    }
    for (int index = 0; index < 4; index++) {
      kp item = player.k.b[index];
      view.inventory[36 + index] = stack(item);
      view.inventoryNbt[36 + index] = nbtHash(item);
    }
    ew container = player.m;
    view.container = new int[container.e.size()][];
    view.containerNbt = new String[view.container.length];
    for (int index = 0; index < view.container.length; index++) {
      kp item = ((ig) container.e.get(index)).b();
      view.container[index] = stack(item);
      view.containerNbt[index] = nbtHash(item);
    }
    kp cursor = player.k.l();
    view.cursor = stack(cursor);
    view.cursorNbt = nbtHash(cursor);
    return view;
  }

  private String nbtHash(kp stack) {
    return stack == null || stack.d == null ? null : LockstepNbt.hash(stack.d, registry);
  }

  private static int[] stack(kp stack) {
    return stack == null ? null : new int[] {stack.c, stack.a, stack.h()};
  }

  int[] containerSlot(LockstepConnection connection, int slot) {
    return stack(containerItem(connection, slot));
  }

  int[] heldItem(LockstepConnection connection) {
    gi player = playerOf(connection);
    return player == null ? null : stack(player.k.d());
  }

  byte[] itemNbtWire(LockstepConnection connection, boolean held, int slot) {
    gi player = playerOf(connection);
    if (player == null)
      return null;
    kp item = held ? player.k.d() : containerItem(connection, slot);
    if (item == null || item.d == null)
      return null;
    return bf.a(item.d);
  }

  private kp containerItem(LockstepConnection connection, int slot) {
    gi player = playerOf(connection);
    if (player == null || slot < 0 || slot >= player.m.e.size())
      return null;
    return ((ig) player.m.e.get(slot)).b();
  }

  float digStrength(LockstepConnection connection, int x, int y, int z) {
    gi player = playerOf(connection);
    if (player == null)
      return 0F;
    int id = player.bi.a(x, y, z);
    return id == 0 ? 0F : vz.m[id].a(player);
  }

  int nearestEntity(LockstepConnection connection, String type) {
    gi player = playerOf(connection);
    if (player == null)
      return -1;
    tv best = null;
    double distance = Double.MAX_VALUE;
    for (Object value : player.bi.b) {
      tv entity = (tv) value;
      if (entity == player || !type.equals("any") && !type.equals(OfficialLockstepSinks.name(entity)))
        continue;
      double candidate = player.j(entity);
      if (candidate < distance) {
        distance = candidate;
        best = entity;
      }
    }
    return best == null ? -1 : best.bd;
  }
}
