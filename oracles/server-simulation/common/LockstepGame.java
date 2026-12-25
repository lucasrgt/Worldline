import java.io.File;
import java.util.Map;
import java.util.Random;

/**
 * Name-dependent half of the server lockstep driver. One implementation is compiled against the
 * recompiled mapped server and one against the untouched official server JAR; LockstepDriver owns
 * every other decision, so identical traces prove both halves address the same vanilla state.
 */
interface LockstepGame {
  /**
   * Builds the unstarted server objects and the overworld exactly as MinecraftServer.initWorld.
   * A version-2 script builds both worlds like initWorld (the nether is ticked only with
   * {@code nether 1}, as allow-nether would) plus a NetworkListenThread without its socket.
   */
  void create(LockstepScript script, File directory) throws Exception;

  /** Ends a server as its {@code stop} command does: MinecraftServer.stopServer. */
  default void stop() {
    throw new UnsupportedOperationException("prior-run needs a Beta 1.7.3 binding");
  }

  /** Addresses every later world query and world input to dimension 0 or -1 (version 2). */
  void select(int dimension);

  /** Dimensions of worlds a loader adds past the nether; initWorld preloads them after it. */
  default int[] extraDimensions() {
    return new int[0];
  }

  /**
   * Dimensions initWorld preloads, in its order. Beta 1.7.3 preloads the overworld, and the nether
   * plus any loader dimensions only with allow-nether ({@code nether 1}); 1.2.5 overrides it.
   */
  default int[] preloadDimensions(LockstepScript script) {
    java.util.List<Integer> dimensions = new java.util.ArrayList<>(
        java.util.Collections.singletonList(0));
    if (script.nether) {
      dimensions.add(-1);
      for (int dimension : extraDimensions())
        dimensions.add(dimension);
    }
    return dimensions.stream().mapToInt(Integer::intValue).toArray();
  }

  /** Loads one chunk through ChunkProviderServer and drains the lighting queue like initWorld. */
  void preload(int chunkX, int chunkZ);

  int[] spawn();

  default LockstepLightSteps.Access lightAccess() {
    throw new IllegalStateException("light queue observations require a vanilla Beta server");
  }

  /**
   * Logs the anchor in as an idle EntityPlayerMP (ServerConfigurationManager.playerLoggedIn)
   * whose connection drops every packet, and returns its entity id.
   */
  int anchor(double x, double y, double z);

  /** MinecraftServer.doTick world phase: pools, World.tick, lighting drain, updateEntities. */
  void tickWorld();

  /** MinecraftServer.doTick tail after network input: player managers and entity trackers. */
  void tickTail();

  /** Version 2: NetworkListenThread.handleNetworkListenThread over the socketless connections. */
  void network();

  /**
   * Version 2: accepts a socketless connection as NetworkAcceptThread would (a NetLoginHandler in
   * the listener's pending list) and, when op, runs ServerConfigurationManager.opPlayer first.
   */
  void connect(LockstepConnection connection, boolean op);

  /** Queues a line of the server's own console (ServerGUI, ThreadCommandReader): addCommand. */
  default void console(String command) {
    throw new IllegalArgumentException("this game has no console input");
  }

  /** One part of the game's own code over a state no run of the world leads to; what it answered. */
  default String part(String name) throws java.io.IOException {
    throw new IllegalArgumentException("part needs a Beta 1.7.3 binding");
  }

  /**
   * Version 2: the world inputs use, ignite and break act through this connection's
   * EntityPlayerMP and its ItemInWorldManager (false while it is not logged in).
   */
  void actor(LockstepConnection connection);

  /** The connection's EntityPlayerMP, or null before login. */
  PlayerView player(LockstepConnection connection);

  /** {id, count, damage} of a slot of the player's open container, or null. */
  int[] containerSlot(LockstepConnection connection, int slot);

  /** Block.blockStrength(player) of the block at x y z in the player's world; 0 for air. */
  float digStrength(LockstepConnection connection, int x, int y, int z);

  /** World cell for the scripted client's gravity: 0 passable, 1 Material.isSolid, 2 liquid. */
  int cell(int dimension, int x, int y, int z);

  /**
   * NetServerHandler.teleportTo (the server's own teleport, as /tp and respawn use it) of the
   * connection's player to absolute x y z with its current yaw and pitch; false before login.
   */
  default boolean teleport(LockstepConnection connection, double x, double y, double z) {
    throw new UnsupportedOperationException("tp needs a Beta 1.7.3 binding");
  }

  /** {id, count, damage} of the player's current hotbar item, or null. */
  int[] heldItem(LockstepConnection connection);

  /**
   * Entity id of the nearest other entity in the player's world whose EntityList name (or
   * "Player") equals type, or any entity for "any"; -1 if none. Ties keep loadedEntityList order.
   */
  int nearestEntity(LockstepConnection connection, String type);

  int height(int x, int z);

  boolean set(int x, int y, int z, int id, int meta);

  /** ItemInWorldManager.activeBlockOrUseItem with a fresh stack held by the anchor. */
  boolean use(int x, int y, int z, int side, int item, int count, int damage);

  /** ItemInWorldManager.func_325_c (tryHarvestBlock) for the empty-handed anchor. */
  boolean dig(int x, int y, int z);

  boolean spawnEntity(String name, double x, double y, double z, float yaw);

  boolean spawnItem(double x, double y, double z, int item, int count, int damage);

  long time();

  Random rand();

  int distHash();

  int ambient();

  /** rainTime, raining, thunderTime, thundering. */
  int[] weather();

  int nextEntityId();

  void pending(PendingSink sink);

  void chunks(ChunkSink sink);

  void entities(EntitySink sink);

  /** Declaring class (internal name) of each seeded Random site mapped to its LockstepRandom role. */
  Map<String, String> randomRoles();

  int entityId(Object entity);

  int blockId(Object block);

  /**
   * Version 3: every registered block (Block.blocksList), item of id 256 and up (Item.itemsList),
   * entity (EntityList) and tile entity (TileEntity.classToNameMap), keyed by the game's own name.
   */
  void registry(RegistrySink sink);

  /** Version 3: World.loadedTileEntityList of the selected world, each with its writeToNBT compound. */
  void tileEntities(TileSink sink);

  /** Version 3: the Entity.writeToNBT compound of an entity. */
  Object entityNbt(Object entity);

  /** The twin's NBT classes, for LockstepNbt. */
  LockstepNbt.Access nbt();

  /** Wire protocol version of the game (14 for Beta 1.7.3, 29 for 1.2.5). */
  default int protocol() {
    return 14;
  }

  /** True when the game stores 256-high Anvil chunks (ExtendedBlockStorage[16] + 256 biomes). */
  default boolean anvil() {
    return false;
  }

  /** Feeds each loaded 256-high Anvil chunk of the selected world to {@code sink}. */
  default void anvilChunks(AnvilChunkSink sink) {
    throw new UnsupportedOperationException("anvilChunks requires an Anvil game binding");
  }

  /** Protocol 29: GZIP-compressed NBT bytes of the held or open-container slot stack, or null. */
  default byte[] itemNbtWire(LockstepConnection connection, boolean held, int slot) {
    return null;
  }

  /** Protocol 29: true when Packet.writeItemStack appends an NBT payload for this item id. */
  default boolean itemHasWireNbt(int id) {
    return LockstepWire.hasNbt29(id);
  }

  /** Drains any asynchronous chunk-save I/O (1.2.5 ThreadedFileIOBase) before closing. */
  default void finish() throws Exception {
  }

  /** Server-side state of one connected player, read for the trace. */
  final class PlayerView {
    int entityId, dimension, health, slot, window, air, fire;
    double x, y, z;
    float yaw, pitch;
    boolean ground, sleeping, dead, moved, closed;
    /** mainInventory (36) then armorInventory (4); each {id, count, damage} or null. */
    int[][] inventory;
    /** Every slot of the open container. */
    int[][] container;
    int[] cursor;
    /** Version 4 (1.2.5): food, XP, active potion effects, game mode, sprinting and stack NBT hashes. */
    int food, foodTimer, xpLevel, xpTotal, gamemode;
    float saturation, exhaustion, xp;
    boolean sprinting;
    String effects;
    String[] inventoryNbt, containerNbt;
    String cursorNbt;
  }

  interface PendingSink {
    void tick(int x, int y, int z, int id, long time);
  }

  interface ChunkSink {
    void chunk(int x, int z, byte[] blocks, byte[] meta, byte[] sky, byte[] light);
  }

  interface AnvilChunkSink {
    void chunk(int x, int z, byte[][] blocks, byte[][] meta, byte[][] sky, byte[][] light,
        byte[] biomes, boolean hasNoSky);
  }

  interface EntitySink {
    void entity(int id, String name, double[] position, float yaw, float pitch, boolean ground,
        boolean dead, float fall, int fire, String extra, Random rand, Object entity);
  }

  /** One registration: kind block, item, entity or tile; raw id (-1 for tiles); the game's key. */
  interface RegistrySink {
    void entry(String kind, int raw, String key, Class<?> type);
  }

  interface TileSink {
    void tile(int x, int y, int z, String name, Object compound);
  }
}
