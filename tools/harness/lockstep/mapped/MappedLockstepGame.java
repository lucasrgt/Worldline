import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.AxisAlignedBB;
import net.minecraft.src.Block;
import net.minecraft.src.Chunk;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.ChunkProviderServer;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityFallingSand;
import net.minecraft.src.EntityItem;
import net.minecraft.src.EntityList;
import net.minecraft.src.EntityLiving;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.EntityTNTPrimed;
import net.minecraft.src.EntityTracker;
import net.minecraft.src.ItemInWorldManager;
import net.minecraft.src.ItemStack;
import net.minecraft.src.NextTickListEntry;
import net.minecraft.src.PropertyManager;
import net.minecraft.src.SaveOldDir;
import net.minecraft.src.ServerConfigurationManager;
import net.minecraft.src.Vec3D;
import net.minecraft.src.World;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldManager;
import net.minecraft.src.WorldServer;

/** Mapped-name LockstepGame over an unstarted MinecraftServer and one overworld WorldServer. */
final class MappedLockstepGame implements LockstepGame {
  private MinecraftServer server;
  private WorldServer world;
  private EntityPlayerMP actor;

  @Override
  public void create(LockstepScript script, File directory) {
    server = new MinecraftServer();
    server.propertyManagerObj = new PropertyManager(new File(directory, "server.properties"));
    server.spawnPeacefulMobs = script.mobs;
    server.configManager = new ServerConfigurationManager(server);
    server.entityTracker[0] = new EntityTracker(server, 0);
    server.entityTracker[1] = new EntityTracker(server, -1);
    server.worldMngr = new WorldServer[2];
    world = new WorldServer(server, new SaveOldDir(directory, "world", true), "world", 0, script.seed);
    server.worldMngr[0] = world;
    world.addWorldAccess(new WorldManager(server, world));
    world.difficultySetting = script.mobs ? 1 : 0;
    world.setAllowedSpawnTypes(script.mobs, script.mobs);
    server.configManager.setPlayerManager(server.worldMngr);
  }

  @Override
  public void preload(int chunkX, int chunkZ) {
    world.chunkProviderServer.loadChunk(chunkX, chunkZ);
    while (world.func_6156_d()) {
    }
  }

  @Override
  public int[] spawn() {
    ChunkCoordinates spawn = world.getSpawnPoint();
    return new int[] {spawn.posX, spawn.posY, spawn.posZ};
  }

  @Override
  public int anchor(double x, double y, double z) {
    actor().setLocationAndAngles(x, y, z, 0F, 0F);
    server.configManager.playerLoggedIn(actor);
    return actor.entityId;
  }

  /** The idle player: logged in as the anchor, or detached when the script has no anchor. */
  private EntityPlayerMP actor() {
    if (actor == null) {
      actor = new EntityPlayerMP(server, world, "anchor", new ItemInWorldManager(world));
      actor.playerNetServerHandler = MappedLockstepNet.create();
    }
    return actor;
  }

  @Override
  public void tickWorld() {
    AxisAlignedBB.clearBoundingBoxPool();
    Vec3D.initialize();
    world.tick();
    while (world.func_6156_d()) {
    }
    world.updateEntities();
  }

  @Override
  public void tickTail() {
    server.configManager.onTick();
    for (EntityTracker tracker : server.entityTracker)
      tracker.updateTrackedEntities();
  }

  @Override
  public int height(int x, int z) {
    return world.getHeightValue(x, z);
  }

  @Override
  public boolean set(int x, int y, int z, int id, int meta) {
    return world.setBlockAndMetadataWithNotify(x, y, z, id, meta);
  }

  @Override
  public boolean use(int x, int y, int z, int side, int item, int count, int damage) {
    EntityPlayerMP player = actor();
    ItemStack stack = new ItemStack(item, count, damage);
    player.inventory.mainInventory[player.inventory.currentItem] = stack;
    boolean used = player.itemInWorldManager.activeBlockOrUseItem(player, world, stack, x, y, z, side);
    player.inventory.mainInventory[player.inventory.currentItem] = null;
    return used;
  }

  @Override
  public boolean dig(int x, int y, int z) {
    return actor().itemInWorldManager.func_325_c(x, y, z);
  }

  @Override
  public boolean spawnEntity(String name, double x, double y, double z, float yaw) {
    Entity entity = EntityList.createEntityInWorld(name, world);
    if (entity == null)
      return false;
    entity.setLocationAndAngles(x, y, z, yaw, 0F);
    return world.entityJoinedWorld(entity);
  }

  @Override
  public boolean spawnItem(double x, double y, double z, int item, int count, int damage) {
    EntityItem entity = new EntityItem(world, x, y, z, new ItemStack(item, count, damage));
    entity.delayBeforeCanPickup = 10;
    return world.entityJoinedWorld(entity);
  }

  @Override
  public long time() {
    return world.getWorldTime();
  }

  @Override
  public Random rand() {
    return world.rand;
  }

  @Override
  public int distHash() {
    return LockstepSeeds.readInt(world, World.class, "distHashCounter");
  }

  @Override
  public int ambient() {
    return LockstepSeeds.readInt(world, World.class, "ambientTickCountdown");
  }

  @Override
  public int[] weather() {
    WorldInfo info = world.getWorldInfo();
    return new int[] {info.getRainTime(), info.getIsRaining() ? 1 : 0, info.getThunderTime(),
        info.getIsThundering() ? 1 : 0};
  }

  @Override
  public int nextEntityId() {
    return LockstepSeeds.readInt(null, Entity.class, "nextEntityID");
  }

  @Override
  public void pending(PendingSink sink) {
    for (Object value : (TreeSet<?>) LockstepSeeds.read(world, World.class, "scheduledTickTreeSet")) {
      NextTickListEntry entry = (NextTickListEntry) value;
      sink.tick(entry.xCoord, entry.yCoord, entry.zCoord, entry.blockID, entry.scheduledTime);
    }
  }

  @Override
  public void chunks(ChunkSink sink) {
    for (Object value : (List<?>) LockstepSeeds.read(world.chunkProviderServer,
        ChunkProviderServer.class, "field_727_f")) {
      Chunk chunk = (Chunk) value;
      sink.chunk(chunk.xPosition, chunk.zPosition, chunk.blocks, chunk.data.data,
          chunk.skylightMap.data, chunk.blocklightMap.data);
    }
  }

  @Override
  public void entities(EntitySink sink) {
    for (Object value : world.loadedEntityList) {
      Entity entity = (Entity) value;
      double[] position = {entity.posX, entity.posY, entity.posZ, entity.motionX, entity.motionY,
          entity.motionZ};
      sink.entity(entity.entityId, name(entity), position,
          entity.rotationYaw, entity.rotationPitch, entity.onGround, entity.isDead,
          ((Float) LockstepSeeds.read(entity, Entity.class, "fallDistance")).floatValue(),
          entity.fire, extra(entity), (Random) LockstepSeeds.read(entity, Entity.class, "rand"));
    }
  }

  private static String name(Entity entity) {
    String name = EntityList.getEntityString(entity);
    return name != null ? name : entity instanceof EntityPlayer ? "Player" : "?";
  }

  private static String extra(Entity entity) {
    if (entity instanceof EntityItem) {
      EntityItem item = (EntityItem) entity;
      return "item=" + item.item.itemID + ":" + item.item.stackSize + ":" + item.item.getItemDamage()
          + ",age=" + item.age + ",pickup=" + item.delayBeforeCanPickup;
    }
    if (entity instanceof EntityFallingSand)
      return "block=" + ((EntityFallingSand) entity).blockID + ",fall=" + ((EntityFallingSand) entity).fallTime;
    if (entity instanceof EntityTNTPrimed)
      return "fuse=" + ((EntityTNTPrimed) entity).fuse;
    if (entity instanceof EntityLiving)
      return "hp=" + ((EntityLiving) entity).health;
    return "-";
  }

  @Override
  public Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<>();
    roles.put("net/minecraft/src/World", "world");
    roles.put("net/minecraft/src/Entity", "entity");
    roles.put("net/minecraft/src/BlockChest", "block");
    roles.put("net/minecraft/src/BlockFurnace", "block");
    roles.put("net/minecraft/src/BlockDispenser", "block");
    roles.put("net/minecraft/src/Item", "item");
    roles.put("net/minecraft/src/TileEntityDispenser", "tile");
    roles.put("net/minecraft/src/Explosion", "explosion");
    return roles;
  }

  @Override
  public int entityId(Object entity) {
    return ((Entity) entity).entityId;
  }

  @Override
  public int blockId(Object block) {
    return ((Block) block).blockID;
  }
}
