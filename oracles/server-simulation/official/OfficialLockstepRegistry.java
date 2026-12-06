import java.io.DataOutput;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Official twin of MappedLockstepRegistry: the version-3 registry snapshot, tile entities and NBT
 * access (Block na, Item ej, EntityList ga, TileEntity jh, NBTBase fo, NBTTagCompound iq,
 * NBTTagList lr).
 */
final class OfficialLockstepRegistry implements LockstepNbt.Access {
  private final OfficialLockstepWorlds worlds;

  OfficialLockstepRegistry(OfficialLockstepWorlds worlds) {
    this.worlds = worlds;
  }

  void registry(LockstepGame.RegistrySink sink) {
    for (na block : na.m) // blocksList
      if (block != null)
        sink.entry("block", block.bn, strip(block.l(), "tile."), block.getClass()); // blockID, getBlockName
    for (ej item : ej.c) // itemsList
      if (item != null && item.bf >= 256)
        sink.entry("item", item.bf, strip(item.a(), "item."), item.getClass()); // shiftedIndex, getItemName
    Map<?, ?> names = (Map<?, ?>) LockstepSeeds.read(null, ga.class, "b"); // classToStringMapping
    Map<?, ?> ids = (Map<?, ?>) LockstepSeeds.read(null, ga.class, "d"); // classToIDMapping
    for (Map.Entry<?, ?> entry : ids.entrySet())
      sink.entry("entity", (Integer) entry.getValue(), (String) names.get(entry.getKey()), (Class<?>) entry.getKey());
    for (Map.Entry<?, ?> entry : names.entrySet()) // a loader's entity with a name and no number (StationAPI)
      if (!ids.containsKey(entry.getKey()))
        sink.entry("entity", -1, (String) entry.getValue(), (Class<?>) entry.getKey());
    for (Map.Entry<?, ?> entry : ((Map<?, ?>) LockstepSeeds.read(null, jh.class, "b")).entrySet()) // classToNameMap
      sink.entry("tile", -1, (String) entry.getValue(), (Class<?>) entry.getKey());
  }

  void tileEntities(LockstepGame.TileSink sink) {
    Map<?, ?> names = (Map<?, ?>) LockstepSeeds.read(null, jh.class, "b");
    for (Object value : worlds.world.c) { // loadedTileEntityList
      jh tile = (jh) value;
      iq compound = new iq();
      tile.b(compound); // writeToNBT
      sink.tile(tile.e, tile.f, tile.g, (String) names.get(tile.getClass()), compound);
    }
  }

  Object entityNbt(Object entity) {
    iq compound = new iq();
    ((lq) entity).d(compound); // Entity.writeToNBT
    return compound;
  }

  @Override
  public int type(Object tag) {
    return ((fo) tag).a(); // getType
  }

  @Override
  public Map<?, ?> compound(Object tag) {
    return (Map<?, ?>) LockstepSeeds.read(tag, iq.class, "a"); // tagMap
  }

  @Override
  public List<?> list(Object tag) {
    return (List<?>) LockstepSeeds.read(tag, lr.class, "a"); // tagList
  }

  @Override
  public int listType(Object tag) {
    return ((Byte) LockstepSeeds.read(tag, lr.class, "b")).intValue(); // tagType
  }

  @Override
  public void payload(Object tag, DataOutput out) throws IOException {
    ((fo) tag).a(out); // writeTagContents
  }

  static String strip(String name, String prefix) {
    return name == null ? null : name.startsWith(prefix) ? name.substring(prefix.length()) : name;
  }
}
