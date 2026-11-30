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
import net.minecraft.src.ConsoleCommandHandler;
import net.minecraft.src.Container;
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
import net.minecraft.src.NetHandler;
import net.minecraft.src.NetLoginHandler;
import net.minecraft.src.NetServerHandler;
import net.minecraft.src.NetworkListenThread;
import net.minecraft.src.NextTickListEntry;
import net.minecraft.src.Packet4UpdateTime;
import net.minecraft.src.PropertyManager;
import net.minecraft.src.SaveOldDir;
import net.minecraft.src.ServerConfigurationManager;
import net.minecraft.src.Slot;
import net.minecraft.src.Vec3D;
import net.minecraft.src.World;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldManager;
import net.minecraft.src.WorldServer;
import net.minecraft.src.WorldServerMulti;

/** Mapped-name LockstepGame over an unstarted MinecraftServer and one overworld WorldServer. */
final class MappedLockstepGame implements LockstepGame {
  private MinecraftServer server;
  private WorldServer world;
  private EntityPlayerMP actor;
  private LockstepScript script;
  private int ticks;
  private final Map<LockstepConnection, MappedLockstepConnection> connections = new HashMap<>();
  private LockstepConnection actorConnection;

  @Override
  public void create(LockstepScript script, File directory) {
    this.script = script;
    if (script.version == 2) {
      createServer(script, directory);
      return;
    }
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

  /**
   * Version 2: MinecraftServer.startServer from server.properties (offline mode, so login never
   * reaches the session server), the NetworkListenThread without its ServerSocket and accept
   * thread, ConsoleCommandHandler, then initWorld's loop over both worlds.
   */
  private void createServer(LockstepScript script, File directory) {
    server = new MinecraftServer();
    LockstepSeeds.write(server, MinecraftServer.class, "commandHandler", new ConsoleCommandHandler(server));
    server.propertyManagerObj = new PropertyManager(new File(directory, "server.properties"));
    server.onlineMode = server.propertyManagerObj.getBooleanProperty("online-mode", true);
    server.spawnPeacefulMobs = server.propertyManagerObj.getBooleanProperty("spawn-animals", true);
    server.pvpOn = server.propertyManagerObj.getBooleanProperty("pvp", true);
    server.allowFlight = server.propertyManagerObj.getBooleanProperty("allow-flight", false);
    NetworkListenThread listener = LockstepSeeds.allocate(NetworkListenThread.class);
    listener.mcServer = server;
    listener.field_973_b = true;
    LockstepSeeds.write(listener, NetworkListenThread.class, "pendingConnections", new java.util.ArrayList<>());
    LockstepSeeds.write(listener, NetworkListenThread.class, "playerList", new java.util.ArrayList<>());
    server.networkServer = listener;
    server.configManager = new ServerConfigurationManager(server);
    server.entityTracker[0] = new EntityTracker(server, 0);
    server.entityTracker[1] = new EntityTracker(server, -1);
    server.worldMngr = new WorldServer[2];
    String level = server.propertyManagerObj.getStringProperty("level-name", "world");
    String seedText = server.propertyManagerObj.getStringProperty("level-seed", "");
    long seed;
    try {
      seed = Long.parseLong(seedText);
    } catch (NumberFormatException error) {
      seed = seedText.hashCode();
    }
    SaveOldDir save = new SaveOldDir(directory, level, true);
    for (int index = 0; index < 2; index++) {
      server.worldMngr[index] = index == 0 ? new WorldServer(server, save, level, 0, seed)
          : new WorldServerMulti(server, save, level, -1, seed, server.worldMngr[0]);
      server.worldMngr[index].addWorldAccess(new WorldManager(server, server.worldMngr[index]));
      boolean monsters = server.propertyManagerObj.getBooleanProperty("spawn-monsters", true);
      server.worldMngr[index].difficultySetting = monsters ? 1 : 0;
      server.worldMngr[index].setAllowedSpawnTypes(monsters, server.spawnPeacefulMobs);
      server.configManager.setPlayerManager(server.worldMngr);
    }
    for (WorldServer value : server.worldMngr) {
      WorldInfo info = value.getWorldInfo();
      if (script.time != null)
        info.setWorldTime(script.time[0]);
      if (script.rain != null) {
        info.setRainTime((int) script.rain[0]);
        info.setIsRaining(script.rain[1] != 0);
      }
      if (script.thunder != null) {
        info.setThunderTime((int) script.thunder[0]);
        info.setIsThundering(script.thunder[1] != 0);
      }
    }
    world = server.worldMngr[0];
  }

  @Override
  public void select(int dimension) {
    if (script.version == 2)
      world = server.worldMngr[dimension == 0 ? 0 : 1];
    else
      LockstepScript.require(dimension == 0, "a version-1 script has only the overworld");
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
    if (script.version == 1) {
      world.tick();
      while (world.func_6156_d()) {
      }
      world.updateEntities();
      return;
    }
    ticks++; // MinecraftServer.deathTime
    for (int index = 0; index < (script.nether ? 2 : 1); index++) {
      WorldServer value = server.worldMngr[index];
      if (ticks % 20 == 0)
        server.configManager.sendPacketToAllPlayersInDimension(new Packet4UpdateTime(value.getWorldTime()),
            value.worldProvider.worldType);
      value.tick();
      while (value.func_6156_d()) {
      }
      value.updateEntities();
    }
  }

  @Override
  public void tickTail() {
    server.configManager.onTick();
    for (EntityTracker tracker : server.entityTracker)
      tracker.updateTrackedEntities();
    if (script.version == 2)
      server.commandLineParser();
  }

  @Override
  public void network() {
    server.networkServer.handleNetworkListenThread();
  }

  @Override
  public void connect(LockstepConnection connection, boolean op) {
    if (op)
      server.configManager.opPlayer(connection.name);
    MappedLockstepConnection manager = MappedLockstepConnection.create(connection);
    NetLoginHandler login = LockstepSeeds.allocate(NetLoginHandler.class);
    LockstepSeeds.write(login, NetLoginHandler.class, "mcServer", server);
    LockstepSeeds.write(login, NetLoginHandler.class, "serverId", "");
    login.netManager = manager;
    manager.setNetHandler(login);
    manager.chunkDataSendCounter = 0;
    connections.put(connection, manager);
    @SuppressWarnings("unchecked")
    List<Object> pending = (List<Object>) LockstepSeeds.read(server.networkServer, NetworkListenThread.class,
        "pendingConnections");
    pending.add(login);
  }

  private EntityPlayerMP playerOf(LockstepConnection connection) {
    NetHandler handler = connections.get(connection).handler();
    if (!(handler instanceof NetServerHandler))
      return null;
    return (EntityPlayerMP) LockstepSeeds.read(handler, NetServerHandler.class, "playerEntity");
  }

  @Override
  public PlayerView player(LockstepConnection connection) {
    EntityPlayerMP player = playerOf(connection);
    if (player == null)
      return null;
    NetServerHandler handler = (NetServerHandler) connections.get(connection).handler();
    PlayerView view = new PlayerView();
    view.entityId = player.entityId;
    view.dimension = player.dimension;
    view.health = player.health;
    view.slot = player.inventory.currentItem;
    view.window = player.currentCraftingInventory.windowId;
    view.air = player.air;
    view.fire = player.fire;
    view.x = player.posX;
    view.y = player.posY;
    view.z = player.posZ;
    view.yaw = player.rotationYaw;
    view.pitch = player.rotationPitch;
    view.ground = player.onGround;
    view.sleeping = player.func_22057_E();
    view.dead = player.isDead;
    view.moved = (Boolean) LockstepSeeds.read(handler, NetServerHandler.class, "hasMoved");
    view.closed = handler.connectionClosed;
    view.inventory = new int[40][];
    for (int index = 0; index < 36; index++)
      view.inventory[index] = stack(player.inventory.mainInventory[index]);
    for (int index = 0; index < 4; index++)
      view.inventory[36 + index] = stack(player.inventory.armorInventory[index]);
    Container container = player.currentCraftingInventory;
    view.container = new int[container.inventorySlots.size()][];
    for (int index = 0; index < view.container.length; index++)
      view.container[index] = stack(((Slot) container.inventorySlots.get(index)).getStack());
    view.cursor = stack(player.inventory.getItemStack());
    return view;
  }

  private static int[] stack(ItemStack stack) {
    return stack == null ? null : new int[] {stack.itemID, stack.stackSize, stack.getItemDamage()};
  }

  @Override
  public int[] containerSlot(LockstepConnection connection, int slot) {
    EntityPlayerMP player = playerOf(connection);
    if (player == null || slot < 0 || slot >= player.currentCraftingInventory.inventorySlots.size())
      return null;
    return stack(((Slot) player.currentCraftingInventory.inventorySlots.get(slot)).getStack());
  }

  @Override
  public int cell(int dimension, int x, int y, int z) {
    WorldServer value = server.worldMngr[dimension == 0 ? 0 : 1];
    if (y < 0 || y >= 128)
      return 0;
    if (!value.chunkProviderServer.chunkExists(x >> 4, z >> 4)) // never load a chunk for the client
      return 1;
    net.minecraft.src.Material material = value.getBlockMaterial(x, y, z);
    return material.isSolid() ? 1 : material.getIsLiquid() ? 2 : 0;
  }

  @Override
  public int[] heldItem(LockstepConnection connection) {
    EntityPlayerMP player = playerOf(connection);
    return player == null ? null : stack(player.inventory.getCurrentItem());
  }

  @Override
  public float digStrength(LockstepConnection connection, int x, int y, int z) {
    EntityPlayerMP player = playerOf(connection);
    if (player == null)
      return 0F;
    int id = player.worldObj.getBlockId(x, y, z);
    return id == 0 ? 0F : Block.blocksList[id].blockStrength(player);
  }

  @Override
  public int nearestEntity(LockstepConnection connection, String type) {
    EntityPlayerMP player = playerOf(connection);
    if (player == null)
      return -1;
    Entity best = null;
    double distance = Double.MAX_VALUE;
    for (Object value : player.worldObj.loadedEntityList) {
      Entity entity = (Entity) value;
      if (entity == player || !type.equals("any") && !type.equals(name(entity)))
        continue;
      double candidate = player.getDistanceSqToEntity(entity);
      if (candidate < distance) {
        distance = candidate;
        best = entity;
      }
    }
    return best == null ? -1 : best.entityId;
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
  public void actor(LockstepConnection connection) {
    actorConnection = connection;
  }

  @Override
  public boolean use(int x, int y, int z, int side, int item, int count, int damage) {
    EntityPlayerMP player = actorConnection == null ? actor() : playerOf(actorConnection);
    if (player == null)
      return false;
    ItemStack stack = new ItemStack(item, count, damage);
    ItemStack held = player.inventory.mainInventory[player.inventory.currentItem];
    player.inventory.mainInventory[player.inventory.currentItem] = stack;
    boolean used = player.itemInWorldManager.activeBlockOrUseItem(player, player.worldObj, stack, x, y, z, side);
    player.inventory.mainInventory[player.inventory.currentItem] = held;
    return used;
  }

  @Override
  public boolean dig(int x, int y, int z) {
    EntityPlayerMP player = actorConnection == null ? actor() : playerOf(actorConnection);
    return player != null && player.itemInWorldManager.func_325_c(x, y, z);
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
