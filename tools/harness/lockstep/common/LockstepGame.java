import java.io.File;
import java.util.Map;
import java.util.Random;

/**
 * Name-dependent half of the server lockstep driver. One implementation is compiled against the
 * recompiled mapped server and one against the untouched official server JAR; LockstepDriver owns
 * every other decision, so identical traces prove both halves address the same vanilla state.
 */
interface LockstepGame {
  /** Builds the unstarted server objects and the overworld exactly as MinecraftServer.initWorld. */
  void create(LockstepScript script, File directory) throws Exception;

  /** Loads one chunk through ChunkProviderServer and drains the lighting queue like initWorld. */
  void preload(int chunkX, int chunkZ);

  int[] spawn();

  /**
   * Logs the anchor in as an idle EntityPlayerMP (ServerConfigurationManager.playerLoggedIn)
   * whose connection drops every packet, and returns its entity id.
   */
  int anchor(double x, double y, double z);

  /** MinecraftServer.doTick world phase: pools, World.tick, lighting drain, updateEntities. */
  void tickWorld();

  /** MinecraftServer.doTick tail after network input: player managers and entity trackers. */
  void tickTail();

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

  interface PendingSink {
    void tick(int x, int y, int z, int id, long time);
  }

  interface ChunkSink {
    void chunk(int x, int z, byte[] blocks, byte[] meta, byte[] sky, byte[] light);
  }

  interface EntitySink {
    void entity(int id, String name, double[] position, float yaw, float pitch, boolean ground,
        boolean dead, float fall, int fire, String extra, Random rand);
  }
}
