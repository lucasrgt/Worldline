import java.io.File;
import java.util.Map;
import java.util.Random;

/** Mapped-name 1.2.5 LockstepGame over an unstarted MinecraftServer and its three WorldServers. */
final class MappedLockstepGame implements LockstepGame {
  private final MappedLockstepWorlds worlds = new MappedLockstepWorlds();
  private final MappedLockstepRegistry registry = new MappedLockstepRegistry(worlds);
  private final MappedLockstepPlayers players = new MappedLockstepPlayers(worlds, registry);
  private final MappedLockstepInputs inputs = new MappedLockstepInputs(worlds, players);
  private final MappedLockstepSinks sinks = new MappedLockstepSinks(worlds, registry);

  @Override
  public int protocol() {
    return LockstepClient.PROTOCOL_29;
  }

  @Override
  public boolean anvil() {
    return true;
  }

  @Override
  public void create(LockstepScript script, File directory) {
    worlds.create(script, directory);
  }

  @Override
  public void select(int dimension) {
    worlds.select(dimension);
  }

  @Override
  public int[] preloadDimensions(LockstepScript script) {
    return worlds.preloadDimensions();
  }

  @Override
  public void preload(int chunkX, int chunkZ) {
    worlds.preload(chunkX, chunkZ);
  }

  @Override
  public int[] spawn() {
    return worlds.spawn();
  }

  @Override
  public int anchor(double x, double y, double z) {
    return players.anchor(x, y, z);
  }

  @Override
  public void tickWorld() {
    worlds.tickWorld();
  }

  @Override
  public void tickTail() {
    worlds.tickTail();
  }

  @Override
  public void network() {
    worlds.network();
  }

  @Override
  public void finish() {
    worlds.drainIo();
  }

  @Override
  public void connect(LockstepConnection connection, boolean op) {
    players.connect(connection, op);
  }

  @Override
  public void actor(LockstepConnection connection) {
    players.actor(connection);
  }

  @Override
  public PlayerView player(LockstepConnection connection) {
    return players.player(connection);
  }

  @Override
  public boolean teleport(LockstepConnection connection, double x, double y, double z) {
    return players.teleport(connection, x, y, z);
  }

  @Override
  public int[] containerSlot(LockstepConnection connection, int slot) {
    return players.containerSlot(connection, slot);
  }

  @Override
  public byte[] itemNbtWire(LockstepConnection connection, boolean held, int slot) {
    return players.itemNbtWire(connection, held, slot);
  }

  @Override
  public boolean itemHasWireNbt(int id) {
    return id >= 0 && id < net.minecraft.src.Item.itemsList.length
        && net.minecraft.src.Item.itemsList[id] != null
        && (net.minecraft.src.Item.itemsList[id].isDamageable()
            || net.minecraft.src.Item.itemsList[id].func_46003_i());
  }

  @Override
  public float digStrength(LockstepConnection connection, int x, int y, int z) {
    return players.digStrength(connection, x, y, z);
  }

  @Override
  public int cell(int dimension, int x, int y, int z) {
    return worlds.cell(dimension, x, y, z);
  }

  @Override
  public int[] heldItem(LockstepConnection connection) {
    return players.heldItem(connection);
  }

  @Override
  public int nearestEntity(LockstepConnection connection, String type) {
    return players.nearestEntity(connection, type);
  }

  @Override
  public int height(int x, int z) {
    return worlds.height(x, z);
  }

  @Override
  public boolean set(int x, int y, int z, int id, int meta) {
    return inputs.set(x, y, z, id, meta);
  }

  @Override
  public boolean use(int x, int y, int z, int side, int item, int count, int damage) {
    return inputs.use(x, y, z, side, item, count, damage);
  }

  @Override
  public boolean dig(int x, int y, int z) {
    return inputs.dig(x, y, z);
  }

  @Override
  public boolean spawnEntity(String name, double x, double y, double z, float yaw) {
    return inputs.spawnEntity(name, x, y, z, yaw);
  }

  @Override
  public boolean spawnItem(double x, double y, double z, int item, int count, int damage) {
    return inputs.spawnItem(x, y, z, item, count, damage);
  }

  @Override
  public long time() {
    return worlds.time();
  }

  @Override
  public Random rand() {
    return worlds.rand();
  }

  @Override
  public int distHash() {
    return worlds.distHash();
  }

  @Override
  public int ambient() {
    return worlds.ambient();
  }

  @Override
  public int[] weather() {
    return worlds.weather();
  }

  @Override
  public int nextEntityId() {
    return worlds.nextEntityId();
  }

  @Override
  public void pending(PendingSink sink) {
    sinks.pending(sink);
  }

  @Override
  public void chunks(ChunkSink sink) {
    throw new UnsupportedOperationException("1.2.5 uses anvilChunks");
  }

  @Override
  public void anvilChunks(AnvilChunkSink sink) {
    sinks.anvilChunks(sink);
  }

  @Override
  public void entities(EntitySink sink) {
    sinks.entities(sink);
  }

  @Override
  public Map<String, String> randomRoles() {
    return sinks.randomRoles();
  }

  @Override
  public int entityId(Object entity) {
    return sinks.entityId(entity);
  }

  @Override
  public int blockId(Object block) {
    return sinks.blockId(block);
  }

  @Override
  public void registry(RegistrySink sink) {
    registry.registry(sink);
  }

  @Override
  public void tileEntities(TileSink sink) {
    registry.tileEntities(sink);
  }

  @Override
  public Object entityNbt(Object entity) {
    return registry.entityNbt(entity);
  }

  @Override
  public LockstepNbt.Access nbt() {
    return registry;
  }
}
