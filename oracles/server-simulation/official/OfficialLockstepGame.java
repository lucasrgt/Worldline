import java.io.File;
import java.util.Map;
import java.util.Random;

/**
 * Official-name twin of MappedLockstepGame against the untouched server JAR. Each member carries
 * the mapped name it stands for; RetroMCP conf/mappings.tiny is the source of every translation.
 * It routes each LockstepGame call to the twin's worlds, players, inputs or sinks.
 */
final class OfficialLockstepGame implements LockstepGame {
  private final OfficialLockstepWorlds worlds = new OfficialLockstepWorlds();
  private final OfficialLockstepPlayers players = new OfficialLockstepPlayers(worlds);
  private final OfficialLockstepInputs inputs = new OfficialLockstepInputs(worlds, players);
  private final OfficialLockstepSinks sinks = new OfficialLockstepSinks(worlds);
  private final OfficialLockstepRegistry registry = new OfficialLockstepRegistry(worlds);

  @Override
  public LockstepLightSteps.Access lightAccess() {
    return new OfficialLightAccess();
  }

  @Override
  public void create(LockstepScript script, File directory) {
    worlds.create(script, directory);
  }

  @Override
  public void stop() {
    worlds.stop();
  }

  @Override
  public void select(int dimension) {
    worlds.select(dimension);
  }

  @Override
  public int[] extraDimensions() {
    return worlds.extraDimensions();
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
  public void console(String command) {
    worlds.server.a(command, worlds.server); // addCommand
  }

  @Override
  public String part(String name) throws java.io.IOException {
    return LockstepParts.play(OfficialLockstepPartNames.table(), worlds.server, worlds.server.e[0], name);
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
  public int[] containerSlot(LockstepConnection connection, int slot) {
    return players.containerSlot(connection, slot);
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
  public boolean teleport(LockstepConnection connection, double x, double y, double z) {
    return players.teleport(connection, x, y, z);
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
    sinks.chunks(sink);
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
