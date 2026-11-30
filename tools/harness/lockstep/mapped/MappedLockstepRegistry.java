import java.io.DataOutput;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import net.minecraft.src.Block;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityList;
import net.minecraft.src.Item;
import net.minecraft.src.NBTBase;
import net.minecraft.src.NBTTagCompound;
import net.minecraft.src.NBTTagList;
import net.minecraft.src.TileEntity;

/** Version-3 registry snapshot, tile entities and NBT access of the mapped server. */
final class MappedLockstepRegistry implements LockstepNbt.Access {
  private final MappedLockstepWorlds worlds;

  MappedLockstepRegistry(MappedLockstepWorlds worlds) {
    this.worlds = worlds;
  }

  void registry(LockstepGame.RegistrySink sink) {
    for (Block block : Block.blocksList)
      if (block != null)
        sink.entry("block", block.blockID, strip(block.getBlockName(), "tile."), block.getClass());
    for (Item item : Item.itemsList)
      if (item != null && item.shiftedIndex >= 256)
        sink.entry("item", item.shiftedIndex, strip(item.getItemName(), "item."), item.getClass());
    Map<?, ?> names = (Map<?, ?>) LockstepSeeds.read(null, EntityList.class, "classToStringMapping");
    for (Map.Entry<?, ?> entry : ((Map<?, ?>) LockstepSeeds.read(null, EntityList.class, "classToIDMapping")).entrySet())
      sink.entry("entity", (Integer) entry.getValue(), (String) names.get(entry.getKey()), (Class<?>) entry.getKey());
    for (Map.Entry<?, ?> entry : ((Map<?, ?>) LockstepSeeds.read(null, TileEntity.class, "classToNameMap")).entrySet())
      sink.entry("tile", -1, (String) entry.getValue(), (Class<?>) entry.getKey());
  }

  void tileEntities(LockstepGame.TileSink sink) {
    Map<?, ?> names = (Map<?, ?>) LockstepSeeds.read(null, TileEntity.class, "classToNameMap");
    for (Object value : worlds.world.loadedTileEntityList) {
      TileEntity tile = (TileEntity) value;
      NBTTagCompound compound = new NBTTagCompound();
      tile.writeToNBT(compound);
      sink.tile(tile.xCoord, tile.yCoord, tile.zCoord, (String) names.get(tile.getClass()), compound);
    }
  }

  Object entityNbt(Object entity) {
    NBTTagCompound compound = new NBTTagCompound();
    ((Entity) entity).writeToNBT(compound);
    return compound;
  }

  @Override
  public int type(Object tag) {
    return ((NBTBase) tag).getType();
  }

  @Override
  public Map<String, ?> compound(Object tag) {
    @SuppressWarnings("unchecked")
    Map<String, ?> map = (Map<String, ?>) LockstepSeeds.read(tag, NBTTagCompound.class, "tagMap");
    return map;
  }

  @Override
  public List<?> list(Object tag) {
    return (List<?>) LockstepSeeds.read(tag, NBTTagList.class, "tagList");
  }

  @Override
  public int listType(Object tag) {
    return ((Byte) LockstepSeeds.read(tag, NBTTagList.class, "tagType")).intValue();
  }

  @Override
  public void payload(Object tag, DataOutput out) throws IOException {
    try {
      Method write = NBTBase.class.getDeclaredMethod("writeTagContents", DataOutput.class);
      write.setAccessible(true);
      write.invoke(tag, out);
    } catch (InvocationTargetException error) {
      throw new IOException(error.getCause());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("NBTBase.writeTagContents is unreachable", error);
    }
  }

  static String strip(String name, String prefix) {
    return name == null ? null : name.startsWith(prefix) ? name.substring(prefix.length()) : name;
  }
}
