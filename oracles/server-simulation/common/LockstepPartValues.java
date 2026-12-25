import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * {@code @ TICK part NAME} (Beta 1.7.3) for values that are lost further on. {@code walk-length}: steps
 * whose length lies so close to the middle of two floats that one rounding more or less in the sum of
 * squares changes it. {@code mob-spawn}: the bytes of a mob's spawn packet, which the wire oracle
 * compares without its angles. {@code odd-tags}: a stored chunk whose two lists have a name and no value,
 * which the game's own files never hold.
 */
final class LockstepPartValues {
  /** East and south parts of each step, from the middle of the block at 0, 0. */
  static final double[][] STEPS = {{0x1.38ea4a7dc2e2fp+0, 0x1.5b9969cb45e14p+0},
      {0x1.dd2395aafb410p-2, 0x1.8cd5d6575edb2p+0}, {0x1.1676047a33d53p+0, 0x1.db3c5bebf7feap-1},
      {0x1.4153784b57331p+0, 0x1.b67a16131e8bep-1}, {0x1.3eecc2cc1b5fap+0, 0x1.71eb8d578a6bbp-1},
      {0x1.e8efef19716a0p-2, 0x1.856407af1caf2p+0}, {0x1.64eadbbd900a0p-2, 0x1.77d0d6d582a4bp+0},
      {0x1.49d3c6bdd0e94p+0, 0x1.fd00bd884badbp-1}};
  private final LockstepPartNames names;
  private final Object world;

  LockstepPartValues(LockstepPartNames names, Object world) {
    this.names = names;
    this.world = world;
  }

  String apply(String name) throws IOException {
    switch (name) {
      case "walk-length":
        return walkLength();
      case "mob-spawn":
        return mobSpawn();
      case "odd-tags":
        return oddTags();
      default:
        return null;
    }
  }

  private Object at(String owner, double x, double y, double z) {
    Object entity = names.create(owner, world);
    Class<?> d = double.class, f = float.class;
    names.call(entity, "Entity", "setLocationAndAngles", new Class<?>[] {d, d, d, f, f}, x, y, z, 100F, -40F);
    return entity;
  }

  private String walkLength() {
    StringBuilder out = new StringBuilder();
    Class<?> d = double.class;
    for (double[] step : STEPS) {
      Object ball = at("EntitySnowball", 0.5D, 120D, 0.5D);
      names.call(ball, "Entity", "moveEntity", new Class<?>[] {d, d, d}, step[0], 0D, step[1]);
      float walked = (Float) names.get(ball, "Entity", "distanceWalkedModified");
      out.append(out.length() == 0 ? "" : " ").append(Integer.toHexString(Float.floatToRawIntBits(walked)));
    }
    return out.toString();
  }

  @SuppressWarnings("unchecked")
  private String oddTags() {
    Class<?> compound = names.type("NBTTagCompound"), chunk = names.type("Chunk"), at = names.type("World");
    Object level = names.create("NBTTagCompound");
    Object first = names.call(world, "World", "getChunkFromChunkCoords", new Class<?>[] {int.class, int.class}, 0, 0);
    names.call(null, "ChunkLoader", "storeChunkInCompound", new Class<?>[] {chunk, at, compound}, first, world,
        level);
    java.util.Map<String, Object> inside =
        (java.util.Map<String, Object>) names.get(level, "NBTTagCompound", "tagMap");
    inside.put("Entities", null);
    inside.put("TileEntities", null);
    Object read = names.call(null, "ChunkLoader", "loadChunkIntoWorldFromCompound", new Class<?>[] {at, compound},
        world, level);
    return "chunk=" + names.get(read, "Chunk", "xPosition") + "," + names.get(read, "Chunk", "zPosition") + " held="
        + ((java.util.Map<?, ?>) names.get(read, "Chunk", "chunkTileEntityMap")).size();
  }

  private String mobSpawn() throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    Object pig = at("EntityPig", 10.5D, 70D, -3.25D);
    names.set(pig, "Entity", "entityId", 77);
    names.call(names.create("Packet24MobSpawn", pig), "Packet24MobSpawn", "writePacketData",
        new Class<?>[] {DataOutputStream.class}, new DataOutputStream(bytes));
    StringBuilder out = new StringBuilder();
    for (byte value : bytes.toByteArray())
      out.append(String.format("%02x", value));
    return out.toString();
  }
}
