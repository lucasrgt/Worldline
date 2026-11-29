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

  @Override
  public void create(LockstepScript script, File directory) {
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
    world.h(); // tick
    while (world.f()) {
    }
    world.e(); // updateEntities
  }

  @Override
  public void tickTail() {
    server.f.b(); // configManager.onTick
    for (nl tracker : server.k)
      tracker.a(); // updateTrackedEntities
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
  public boolean use(int x, int y, int z, int side, int item, int count, int damage) {
    dl player = actor();
    fy stack = new fy(item, count, damage);
    player.i.a[player.i.c] = stack; // inventory.mainInventory[currentItem]
    boolean used = player.c.a(player, world, stack, x, y, z, side); // activeBlockOrUseItem
    player.i.a[player.i.c] = null;
    return used;
  }

  @Override
  public boolean dig(int x, int y, int z) {
    return actor().c.c(x, y, z); // itemInWorldManager.func_325_c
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
