import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;
import net.minecraft.server.MinecraftServer;

/**
 * Official-name twin of MappedLockstepGame against the untouched server JAR. Each member carries
 * the mapped name it stands for; RetroMCP conf/mappings.tiny is the source of every translation.
 */
final class OfficialLockstepGame implements LockstepGame {
  private MinecraftServer server;
  private dp world; // WorldServer
  private dl actor; // EntityPlayerMP
  private LockstepScript script;
  private int ticks;
  private final Map<LockstepConnection, OfficialLockstepConnection> connections = new HashMap<>();
  private LockstepConnection actorConnection;

  @Override
  public void create(LockstepScript script, File directory) {
    this.script = script;
    if (script.version == 2) {
      createServer(script, directory);
      return;
    }
    server = new MinecraftServer();
    server.d = new ky(new File(directory, "server.properties")); // propertyManagerObj
    server.m = script.mobs; // spawnPeacefulMobs
    server.f = new fc(server); // configManager
    server.k[0] = new nl(server, 0); // entityTracker
    server.k[1] = new nl(server, -1);
    server.e = new dp[2]; // worldMngr
    world = new dp(server, new ie(directory, "world", true), "world", 0, script.seed); // SaveOldDir
    server.e[0] = world;
    world.a(new dm(server, world)); // addWorldAccess(WorldManager)
    world.q = script.mobs ? 1 : 0; // difficultySetting
    world.a(script.mobs, script.mobs); // setAllowedSpawnTypes
    server.f.a(server.e); // setPlayerManager
  }

  private void createServer(LockstepScript script, File directory) {
    server = new MinecraftServer();
    LockstepSeeds.write(server, MinecraftServer.class, "p", new mc(server)); // commandHandler
    server.d = new ky(new File(directory, "server.properties")); // propertyManagerObj
    server.l = server.d.a("online-mode", true); // onlineMode, getBooleanProperty
    server.m = server.d.a("spawn-animals", true); // spawnPeacefulMobs
    server.n = server.d.a("pvp", true); // pvpOn
    server.o = server.d.a("allow-flight", false); // allowFlight
    cu listener = LockstepSeeds.allocate(cu.class); // NetworkListenThread
    listener.c = server; // mcServer
    listener.b = true; // field_973_b
    LockstepSeeds.write(listener, cu.class, "g", new java.util.ArrayList<>()); // pendingConnections
    LockstepSeeds.write(listener, cu.class, "h", new java.util.ArrayList<>()); // playerList
    server.c = listener; // networkServer
    server.f = new fc(server); // configManager
    server.k[0] = new nl(server, 0); // entityTracker
    server.k[1] = new nl(server, -1);
    server.e = new dp[2]; // worldMngr
    String level = server.d.a("level-name", "world"); // getStringProperty
    String seedText = server.d.a("level-seed", "");
    long seed;
    try {
      seed = Long.parseLong(seedText);
    } catch (NumberFormatException error) {
      seed = seedText.hashCode();
    }
    ie save = new ie(directory, level, true); // SaveOldDir
    for (int index = 0; index < 2; index++) {
      server.e[index] = index == 0 ? new dp(server, save, level, 0, seed)
          : new eg(server, save, level, -1, seed, server.e[0]); // WorldServerMulti
      server.e[index].a(new dm(server, server.e[index])); // addWorldAccess(WorldManager)
      boolean monsters = server.d.a("spawn-monsters", true);
      server.e[index].q = monsters ? 1 : 0; // difficultySetting
      server.e[index].a(monsters, server.m); // setAllowedSpawnTypes
      server.f.a(server.e); // setPlayerManager
    }
    for (dp value : server.e) {
      ct info = value.q(); // getWorldInfo
      if (script.time != null)
        info.a(script.time[0]); // setWorldTime
      if (script.rain != null) {
        info.c((int) script.rain[0]); // setRainTime
        info.b(script.rain[1] != 0); // setIsRaining
      }
      if (script.thunder != null) {
        info.b((int) script.thunder[0]); // setThunderTime
        info.a(script.thunder[1] != 0); // setIsThundering
      }
    }
    world = server.e[0];
  }

  @Override
  public void select(int dimension) {
    if (script.version == 2)
      world = server.e[dimension == 0 ? 0 : 1];
    else
      LockstepScript.require(dimension == 0, "a version-1 script has only the overworld");
  }

  @Override
  public void preload(int chunkX, int chunkZ) {
    world.C.c(chunkX, chunkZ); // chunkProviderServer.loadChunk
    while (world.f()) { // func_6156_d
    }
  }

  @Override
  public int[] spawn() {
    ay spawn = world.n(); // getSpawnPoint
    return new int[] {spawn.a, spawn.b, spawn.c};
  }

  @Override
  public int anchor(double x, double y, double z) {
    actor().c(x, y, z, 0F, 0F); // setLocationAndAngles
    server.f.c(actor); // playerLoggedIn
    return actor.aG;
  }

  private dl actor() {
    if (actor == null) {
      actor = new dl(server, world, "anchor", new pu(world));
      actor.a = OfficialLockstepNet.create(); // playerNetServerHandler
    }
    return actor;
  }

  @Override
  public void tickWorld() {
    cz.a(); // AxisAlignedBB.clearBoundingBoxPool
    ba.a(); // Vec3D.initialize
    if (script.version == 1) {
      world.h(); // tick
      while (world.f()) {
      }
      world.e(); // updateEntities
      return;
    }
    ticks++; // MinecraftServer.deathTime
    for (int index = 0; index < (script.nether ? 2 : 1); index++) {
      dp value = server.e[index];
      if (ticks % 20 == 0) // sendPacketToAllPlayersInDimension(Packet4UpdateTime, worldProvider.worldType)
        server.f.a(new ew(value.m()), value.t.g);
      value.h();
      while (value.f()) {
      }
      value.e();
    }
  }

  @Override
  public void tickTail() {
    server.f.b(); // configManager.onTick
    for (nl tracker : server.k)
      tracker.a(); // updateTrackedEntities
    if (script.version == 2)
      server.b(); // commandLineParser
  }

  @Override
  public void network() {
    server.c.a(); // networkServer.handleNetworkListenThread
  }

  @Override
  public void connect(LockstepConnection connection, boolean op) {
    if (op)
      server.f.e(connection.name); // configManager.opPlayer
    OfficialLockstepConnection manager = OfficialLockstepConnection.create(connection);
    ee login = LockstepSeeds.allocate(ee.class); // NetLoginHandler
    LockstepSeeds.write(login, ee.class, "e", server); // mcServer
    LockstepSeeds.write(login, ee.class, "i", ""); // serverId
    login.b = manager; // netManager
    manager.a(login); // setNetHandler
    manager.f = 0; // chunkDataSendCounter
    connections.put(connection, manager);
    @SuppressWarnings("unchecked")
    List<Object> pending = (List<Object>) LockstepSeeds.read(server.c, cu.class, "g");
    pending.add(login);
  }

  private dl playerOf(LockstepConnection connection) {
    me handler = connections.get(connection).handler();
    if (!(handler instanceof ha)) // NetServerHandler
      return null;
    return (dl) LockstepSeeds.read(handler, ha.class, "e"); // playerEntity
  }

  @Override
  public PlayerView player(LockstepConnection connection) {
    dl player = playerOf(connection);
    if (player == null)
      return null;
    ha handler = (ha) connections.get(connection).handler();
    PlayerView view = new PlayerView();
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

  @Override
  public int[] containerSlot(LockstepConnection connection, int slot) {
    dl player = playerOf(connection);
    if (player == null || slot < 0 || slot >= player.k.e.size())
      return null;
    return stack(((el) player.k.e.get(slot)).a());
  }

  @Override
  public int cell(int dimension, int x, int y, int z) {
    dp value = server.e[dimension == 0 ? 0 : 1];
    if (y < 0 || y >= 128)
      return 0;
    if (!value.C.a(x >> 4, z >> 4)) // chunkProviderServer.chunkExists: never load a chunk for the client
      return 1;
    hj material = value.d(x, y, z); // getBlockMaterial
    return material.a() ? 1 : material.d() ? 2 : 0; // isSolid, getIsLiquid
  }

  @Override
  public int[] heldItem(LockstepConnection connection) {
    dl player = playerOf(connection);
    return player == null ? null : stack(player.i.b()); // getCurrentItem
  }

  @Override
  public float digStrength(LockstepConnection connection, int x, int y, int z) {
    dl player = playerOf(connection);
    if (player == null)
      return 0F;
    int id = player.aL.a(x, y, z); // worldObj.getBlockId
    return id == 0 ? 0F : na.m[id].a(player); // Block.blocksList[id].blockStrength
  }

  @Override
  public int nearestEntity(LockstepConnection connection, String type) {
    dl player = playerOf(connection);
    if (player == null)
      return -1;
    lq best = null;
    double distance = Double.MAX_VALUE;
    for (Object value : player.aL.b) { // worldObj.loadedEntityList
      lq entity = (lq) value;
      if (entity == player || !type.equals("any") && !type.equals(name(entity)))
        continue;
      double candidate = player.g(entity); // getDistanceSqToEntity
      if (candidate < distance) {
        distance = candidate;
        best = entity;
      }
    }
    return best == null ? -1 : best.aG;
  }

  @Override
  public int height(int x, int z) {
    return world.d(x, z); // getHeightValue
  }

  @Override
  public boolean set(int x, int y, int z, int id, int meta) {
    return world.b(x, y, z, id, meta); // setBlockAndMetadataWithNotify
  }

  @Override
  public void actor(LockstepConnection connection) {
    actorConnection = connection;
  }

  @Override
  public boolean use(int x, int y, int z, int side, int item, int count, int damage) {
    dl player = actorConnection == null ? actor() : playerOf(actorConnection);
    if (player == null)
      return false;
    fy stack = new fy(item, count, damage);
    fy held = player.i.a[player.i.c]; // inventory.mainInventory[currentItem]
    player.i.a[player.i.c] = stack;
    boolean used = player.c.a(player, player.aL, stack, x, y, z, side); // activeBlockOrUseItem(worldObj)
    player.i.a[player.i.c] = held;
    return used;
  }

  @Override
  public boolean dig(int x, int y, int z) {
    dl player = actorConnection == null ? actor() : playerOf(actorConnection);
    return player != null && player.c.c(x, y, z); // itemInWorldManager.func_325_c
  }

  @Override
  public boolean spawnEntity(String name, double x, double y, double z, float yaw) {
    lq entity = ga.a(name, world); // EntityList.createEntityInWorld
    if (entity == null)
      return false;
    entity.c(x, y, z, yaw, 0F);
    return world.b(entity); // entityJoinedWorld
  }

  @Override
  public boolean spawnItem(double x, double y, double z, int item, int count, int damage) {
    ez entity = new ez(world, x, y, z, new fy(item, count, damage)); // EntityItem
    entity.c = 10; // delayBeforeCanPickup
    return world.b(entity);
  }

  @Override
  public long time() {
    return world.m(); // getWorldTime
  }

  @Override
  public Random rand() {
    return world.r;
  }

  @Override
  public int distHash() {
    return LockstepSeeds.readInt(world, dj.class, "g"); // distHashCounter
  }

  @Override
  public int ambient() {
    return LockstepSeeds.readInt(world, dj.class, "Q");
  }

  @Override
  public int[] weather() {
    ct info = world.q(); // getWorldInfo
    return new int[] {info.m(), info.l() ? 1 : 0, info.k(), info.j() ? 1 : 0};
  }

  @Override
  public int nextEntityId() {
    return LockstepSeeds.readInt(null, lq.class, "a"); // Entity.nextEntityID
  }

  @Override
  public void pending(PendingSink sink) {
    for (Object value : (TreeSet<?>) LockstepSeeds.read(world, dj.class, "E")) {
      ki entry = (ki) value; // NextTickListEntry
      sink.tick(entry.a, entry.b, entry.c, entry.d, entry.e);
    }
  }

  @Override
  public void chunks(ChunkSink sink) {
    for (Object value : (List<?>) LockstepSeeds.read(world.C, he.class, "g")) {
      hi chunk = (hi) value; // blocks b, data e, skylightMap f, blocklightMap g
      sink.chunk(chunk.j, chunk.k, chunk.b, chunk.e.a, chunk.f.a, chunk.g.a);
    }
  }

  @Override
  public void entities(EntitySink sink) {
    for (Object value : world.b) { // loadedEntityList
      lq e = (lq) value;
      double[] position = {e.aP, e.aQ, e.aR, e.aS, e.aT, e.aU};
      sink.entity(e.aG, name(e), position, e.aV, e.aW, e.ba, e.bh,
          ((Float) LockstepSeeds.read(e, lq.class, "bn")).floatValue(), e.by, extra(e),
          (Random) LockstepSeeds.read(e, lq.class, "bv"));
    }
  }

  private static String name(lq entity) {
    String name = ga.b(entity); // EntityList.getEntityString
    return name != null ? name : entity instanceof em ? "Player" : "?";
  }

  private static String extra(lq entity) {
    if (entity instanceof ez) {
      ez item = (ez) entity; // item a, age b, delayBeforeCanPickup c; ItemStack c/a/h()
      return "item=" + item.a.c + ":" + item.a.a + ":" + item.a.h() + ",age=" + item.b + ",pickup="
          + item.c;
    }
    if (entity instanceof gl) // EntityFallingSand blockID a, fallTime b
      return "block=" + ((gl) entity).a + ",fall=" + ((gl) entity).b;
    if (entity instanceof kg) // EntityTNTPrimed fuse a
      return "fuse=" + ((kg) entity).a;
    if (entity instanceof hl) // EntityLiving health ab
      return "hp=" + ((hl) entity).ab;
    return "-";
  }

  @Override
  public Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<>();
    roles.put("dj", "world"); // World
    roles.put("lq", "entity"); // Entity
    roles.put("e", "block"); // BlockChest
    roles.put("lz", "block"); // BlockFurnace
    roles.put("pa", "block"); // BlockDispenser
    roles.put("ej", "item"); // Item
    roles.put("ak", "tile"); // TileEntityDispenser
    roles.put("kh", "explosion"); // Explosion
    return roles;
  }

  @Override
  public int entityId(Object entity) {
    return ((lq) entity).aG;
  }

  @Override
  public int blockId(Object block) {
    return ((na) block).bn; // Block.blockID
  }
}
