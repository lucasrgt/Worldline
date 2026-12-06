import java.io.DataOutput;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

/** Official-name 1.2.5 registry snapshot, tile entities and canonical NBT access. */
final class OfficialLockstepRegistry implements LockstepNbt.Access {
  private final OfficialLockstepWorlds worlds;

  OfficialLockstepRegistry(OfficialLockstepWorlds worlds) {
    this.worlds = worlds;
  }

  void registry(LockstepGame.RegistrySink sink) {
    for (vz block : vz.m)
      if (block != null)
        sink.entry("block", block.bO, strip(block.q(), "tile."), block.getClass());
    for (id item : id.d)
      if (item != null && item.bP >= 256)
        sink.entry("item", item.bP, strip(item.b(), "item."), item.getClass());
    Map<?, ?> names = (Map<?, ?>) LockstepSeeds.read(null, kr.class, "c");
    Map<?, ?> ids = (Map<?, ?>) LockstepSeeds.read(null, kr.class, "e");
    for (Map.Entry<?, ?> entry : names.entrySet()) {
      Class<?> cls = (Class<?>) entry.getKey();
      String name = (String) entry.getValue();
      if (cls == null || name == null)
        continue;
      Integer id = (Integer) ids.get(cls);
      sink.entry("entity", id == null ? -1 : id, name, cls);
    }
    Map<?, ?> tiles = (Map<?, ?>) LockstepSeeds.read(null, qj.class, "b");
    for (Map.Entry<?, ?> entry : tiles.entrySet())
      if (entry.getKey() != null && entry.getValue() != null)
        sink.entry("tile", -1, (String) entry.getValue(), (Class<?>) entry.getKey());
  }

  void tileEntities(LockstepGame.TileSink sink) {
    Map<?, ?> names = (Map<?, ?>) LockstepSeeds.read(null, qj.class, "b");
    for (Object value : worlds.world.c) {
      qj tile = (qj) value;
      ph compound = new ph();
      tile.b(compound);
      sink.tile(tile.l, tile.m, tile.n, (String) names.get(tile.getClass()), compound);
    }
  }

  Object entityNbt(Object entity) {
    ph compound = new ph();
    ((tv) entity).d(compound);
    return compound;
  }

  @Override
  public int type(Object tag) {
    return ((jz) tag).a();
  }

  @Override
  public Map<?, ?> compound(Object tag) {
    return (Map<?, ?>) LockstepSeeds.read(tag, ph.class, "a");
  }

  @Override
  public List<?> list(Object tag) {
    return (List<?>) LockstepSeeds.read(tag, tx.class, "a");
  }

  @Override
  public int listType(Object tag) {
    return ((Byte) LockstepSeeds.read(tag, tx.class, "b")).intValue();
  }

  @Override
  public void payload(Object tag, DataOutput out) throws IOException {
    try {
      // NBTBase.write(DataOutput), found by signature: a name string would be read as a field by LockstepRemap
      Method write = null;
      for (Method method : jz.class.getDeclaredMethods())
        if (method.getReturnType() == void.class && method.getParameterTypes().length == 1
            && method.getParameterTypes()[0] == DataOutput.class)
          write = method;
      if (write == null)
        throw new NoSuchMethodException("jz.a(DataOutput)");
      write.setAccessible(true);
      write.invoke(tag, out);
    } catch (InvocationTargetException error) {
      throw new IOException(error.getCause());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("jz.a(DataOutput) is unreachable", error);
    }
  }

  static String strip(String name, String prefix) {
    return name == null ? null : name.startsWith(prefix) ? name.substring(prefix.length()) : name;
  }
}
