import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Order, lighting, sound, worldgen, protocol, render and census hooks for the Atlas. */
public final class AtlasOrderHooks {
  private static final List<Runnable> queuedSounds = new ArrayList<Runnable>();
  private static Object[] deferredDeco;
  private static Object[] deferredOre;

  public static void skipSave(Object loader, Object world, Object chunk, String mutant) throws Throwable {
    if (AtlasHooks.take(mutant, "skipped chunk save")) return;
    ClassLoader classes = loader.getClass().getClassLoader();
    String prefix = "net.minecraft.src.";
    Class<?> type = classes.loadClass(prefix + "IChunkLoader");
    Method method = type.getMethod("saveChunk", classes.loadClass(prefix + "World"),
        classes.loadClass(prefix + "Chunk"));
    try {
      method.invoke(loader, world, chunk);
    } catch (InvocationTargetException failure) {
      throw failure.getCause();
    }
  }

  public static boolean skipSpawn(Object world, Object entity, String mutant) throws Throwable {
    if (AtlasHooks.take(mutant, "skipped worldgen spawn of " + entity.getClass().getSimpleName())) {
      return false;
    }
    ClassLoader cl = world.getClass().getClassLoader();
    Method m = cl.loadClass("net.minecraft.src.World").getMethod("spawnEntityInWorld",
        cl.loadClass("net.minecraft.src.Entity"));
    try {
      return ((Boolean) m.invoke(world, entity)).booleanValue();
    } catch (InvocationTargetException failure) {
      throw failure.getCause();
    }
  }

  public static Object lightOrderList(List<?> pending, int index, String mutant) {
    if (!AtlasHooks.isActive() && index >= 1 && index == pending.size() - 1
        && AtlasHooks.take(mutant, "reversed top two pending light regions, size " + pending.size())) {
      Collections.swap(pending, index - 1, index);
    }
    return pending.remove(index);
  }

  public static int lightDelaySize(List<?> pending, String mutant) {
    int size = pending.size();
    if (size > 0 && AtlasHooks.ticking() && AtlasHooks.take(mutant, "deferred light drain by one tick")) {
      return 0;
    }
    return size;
  }

  public static void updateLightReverse(Object world, int x, int y, int z, String mutant) throws Throwable {
    ClassLoader cl = world.getClass().getClassLoader();
    Class<?> wType = cl.loadClass("net.minecraft.src.World");
    Class<?> skyEnum = cl.loadClass("net.minecraft.src.EnumSkyBlock");
    Object sky = skyEnum.getField("Sky").get(null);
    Object block = skyEnum.getField("Block").get(null);
    Field provField = AtlasHooks.findField(wType, "worldProvider");
    Object prov = provField.get(world);
    boolean noSky = AtlasHooks.findField(prov.getClass(), "hasNoSky").getBoolean(prov);
    Method update = wType.getMethod("updateLightByType", skyEnum, int.class, int.class, int.class);
    try {
      if (!noSky && AtlasHooks.take(mutant, "reversed Sky/Block light update order at " + x + "," + y + "," + z)) {
        update.invoke(world, block, Integer.valueOf(x), Integer.valueOf(y), Integer.valueOf(z));
        update.invoke(world, sky, Integer.valueOf(x), Integer.valueOf(y), Integer.valueOf(z));
        return;
      }
      if (!noSky) update.invoke(world, sky, Integer.valueOf(x), Integer.valueOf(y), Integer.valueOf(z));
      update.invoke(world, block, Integer.valueOf(x), Integer.valueOf(y), Integer.valueOf(z));
    } catch (InvocationTargetException failure) {
      throw failure.getCause();
    }
  }

  public static void lightProp(Object world, String mutant) throws ReflectiveOperationException {
    if (AtlasHooks.isActive() || !AtlasHooks.ticking() || world == null) return;
    Class<?> block = world.getClass().getClassLoader().loadClass("net.minecraft.src.Block");
    if (mutant.equals("light-block-emit")) {
      int[] vals = (int[]) AtlasHooks.findField(block, "lightValue").get(null);
      if (vals[89] == 15 && AtlasHooks.take(mutant, "clamped glowstone lightValue[89] 15 -> 14")) vals[89] = 14;
    } else if (mutant.equals("light-attenuation")) {
      int[] opac = (int[]) AtlasHooks.findField(block, "lightOpacity").get(null);
      if (opac[0] == 0 && AtlasHooks.take(mutant, "raised air lightOpacity[0] 0 -> 2")) opac[0] = 2;
    } else if (mutant.equals("light-sky-shadow")) {
      int[] opac = (int[]) AtlasHooks.findField(block, "lightOpacity").get(null);
      if (opac[1] == 255 && AtlasHooks.take(mutant, "lowered stone lightOpacity[1] 255 -> 1")) opac[1] = 1;
    }
  }

  public static void scheduleLightUpdate(Object world, Object sky, int x0, int y0, int z0,
      int x1, int y1, int z1, String mutant) throws Throwable {
    ClassLoader cl = world.getClass().getClassLoader();
    Class<?> wType = cl.loadClass("net.minecraft.src.World");
    Class<?> skyEnum = cl.loadClass("net.minecraft.src.EnumSkyBlock");
    if (!AtlasHooks.isActive() && "Block".equals(sky.toString())) {
      int id = ((Integer) wType.getMethod("getBlockId", int.class, int.class, int.class)
          .invoke(world, Integer.valueOf(x0), Integer.valueOf(y0), Integer.valueOf(z0))).intValue();
      int saved = ((Integer) wType.getMethod("getSavedLightValue", skyEnum, int.class, int.class, int.class)
          .invoke(world, sky, Integer.valueOf(x0), Integer.valueOf(y0), Integer.valueOf(z0))).intValue();
      if (id == 0 && saved == 15
          && AtlasHooks.take(mutant, "skipped block-light decay update at " + x0 + "," + y0 + "," + z0)) {
        return;
      }
    }
    Method m = wType.getMethod("func_484_a", skyEnum, int.class, int.class, int.class,
        int.class, int.class, int.class, boolean.class);
    try {
      m.invoke(world, sky, Integer.valueOf(x0), Integer.valueOf(y0), Integer.valueOf(z0),
          Integer.valueOf(x1), Integer.valueOf(y1), Integer.valueOf(z1), Boolean.TRUE);
    } catch (InvocationTargetException failure) {
      throw failure.getCause();
    }
  }

  public static boolean decoSwap(Object gen, Object world, Random rand, int x, int y, int z, String mutant)
      throws Throwable {
    if (!AtlasHooks.isActive()) {
      if (deferredDeco == null) {
        deferredDeco = new Object[] {gen, world, rand, Integer.valueOf(x), Integer.valueOf(y), Integer.valueOf(z)};
        return false;
      }
      if (AtlasHooks.take(mutant, "swapped decoration order at " + x + "," + y + "," + z)) {
        Object[] first = deferredDeco;
        deferredDeco = null;
        boolean second = invokeGen(gen, world, rand, x, y, z);
        invokeGen(first[0], first[1], (Random) first[2], ((Integer) first[3]).intValue(),
            ((Integer) first[4]).intValue(), ((Integer) first[5]).intValue());
        return second;
      }
    }
    return invokeGen(gen, world, rand, x, y, z);
  }

  private static boolean invokeGen(Object gen, Object world, Random rand, int x, int y, int z)
      throws Throwable {
    ClassLoader cl = gen.getClass().getClassLoader();
    Method m = cl.loadClass("net.minecraft.src.WorldGenerator").getMethod("generate",
        cl.loadClass("net.minecraft.src.World"), Random.class, int.class, int.class, int.class);
    try {
      return ((Boolean) m.invoke(gen, world, rand, Integer.valueOf(x), Integer.valueOf(y),
          Integer.valueOf(z))).booleanValue();
    } catch (InvocationTargetException failure) {
      throw failure.getCause();
    }
  }

  public static void oreSwap125(Object dec, int count, Object gen, int minY, int maxY, String mutant)
      throws Throwable {
    if (!AtlasHooks.isActive()) {
      if (deferredOre == null) {
        deferredOre = new Object[] {dec, Integer.valueOf(count), gen, Integer.valueOf(minY), Integer.valueOf(maxY)};
        return;
      }
      if (AtlasHooks.take(mutant, "swapped BiomeDecorator ore order count=" + count)) {
        Object[] first = deferredOre;
        deferredOre = null;
        invokeOre(dec, count, gen, minY, maxY);
        invokeOre(first[0], ((Integer) first[1]).intValue(), first[2], ((Integer) first[3]).intValue(),
            ((Integer) first[4]).intValue());
        return;
      }
    }
    invokeOre(dec, count, gen, minY, maxY);
  }

  private static void invokeOre(Object dec, int count, Object gen, int minY, int maxY) throws Throwable {
    ClassLoader cl = dec.getClass().getClassLoader();
    Method m = dec.getClass().getDeclaredMethod("genStandardOre1", int.class,
        cl.loadClass("net.minecraft.src.WorldGenerator"), int.class, int.class);
    m.setAccessible(true);
    try {
      m.invoke(dec, Integer.valueOf(count), gen, Integer.valueOf(minY), Integer.valueOf(maxY));
    } catch (InvocationTargetException failure) {
      throw failure.getCause();
    }
  }

  public static void queueSound(Object listener, String name, double x, double y, double z,
      float vol, float pitch, String mutant) throws ReflectiveOperationException {
    Class<?> type = listener.getClass().getClassLoader().loadClass("net.minecraft.src.IWorldAccess");
    final Method play = type.getMethod("playSound", String.class, double.class, double.class, double.class,
        float.class, float.class);
    queuedSounds.add(new Runnable() {
      @Override
      public void run() {
        try {
          play.invoke(listener, name, Double.valueOf(x), Double.valueOf(y), Double.valueOf(z),
              Float.valueOf(vol), Float.valueOf(pitch));
        } catch (ReflectiveOperationException failure) {
          throw new IllegalStateException(failure);
        }
      }
    });
  }

  public static void flushSound(String mutant) {
    if (queuedSounds.isEmpty()) return;
    List<Runnable> pending = new ArrayList<Runnable>(queuedSounds);
    queuedSounds.clear();
    for (Runnable r : pending) r.run();
    AtlasHooks.take(mutant, "delivered queued sound on next client tick");
  }

  public static void lightTable(Object provider, String mutant) throws ReflectiveOperationException {
    if (AtlasHooks.blocked(mutant)) return;
    Field f = AtlasHooks.findField(provider.getClass(), "lightBrightnessTable");
    float[] table = (float[]) f.get(provider);
    if (table != null && table.length > 8 && AtlasHooks.take(mutant, "perturbed lightBrightnessTable[8]")) {
      table[8] = Math.min(1.0F, table[8] + 0.15F);
    }
  }

  public static Object mutateStackCount(Object stack, String mutant) throws ReflectiveOperationException {
    if (stack == null || AtlasHooks.blocked(mutant)) return stack;
    Field f = AtlasHooks.findField(stack.getClass(), "stackSize");
    int count = f.getInt(stack);
    if (count > 0 && AtlasHooks.take(mutant, "ItemStack.stackSize " + count + " -> " + (count + 1))) {
      f.setInt(stack, count + 1);
    }
    return stack;
  }

  public static String[] mutateSign(String[] lines, String mutant) {
    if (lines != null && lines.length > 0 && lines[0] != null && !AtlasHooks.blocked(mutant)
        && AtlasHooks.take(mutant, "mutated sign line 0")) {
      String[] copy = lines.clone();
      copy[0] = copy[0] + "X";
      return copy;
    }
    return lines;
  }

  public static byte[] mutatePayload(byte[] data, String mutant) {
    if (data != null && data.length > 0 && !AtlasHooks.blocked(mutant)
        && AtlasHooks.take(mutant, "mutated custom payload byte 0")) {
      byte[] copy = data.clone();
      copy[0] = (byte) (copy[0] ^ 1);
      return copy;
    }
    return data;
  }

  public static void mutateNbtPacket(Object tag, String mutant) throws ReflectiveOperationException {
    if (tag == null || AtlasHooks.blocked(mutant)) return;
    Method setShort = tag.getClass().getMethod("setShort", String.class, short.class);
    if (AtlasHooks.take(mutant, "injected atlasTag short into packet NBT")) {
      setShort.invoke(tag, "atlasTag", Short.valueOf((short) 1));
    }
  }

  public static void swapHeightMap(Object chunk, String mutant) throws ReflectiveOperationException {
    if (AtlasHooks.blocked(mutant) || chunk == null) return;
    byte[] heights = (byte[]) AtlasHooks.findField(chunk.getClass(), "heightMap").get(chunk);
    if (heights == null || heights.length < 2) return;
    for (int i = 1; i < heights.length; i++) {
      if (heights[i] != heights[0]
          && AtlasHooks.take(mutant, "swapped heightMap[0]=" + (heights[0] & 255)
              + " and heightMap[" + i + "]=" + (heights[i] & 255))) {
        byte tmp = heights[0];
        heights[0] = heights[i];
        heights[i] = tmp;
        return;
      }
    }
  }

  public static byte[] chunkNibble(byte[] bytes, int x, int y, int z, String mutant) {
    if (x == 16 && y == 128 && z == 16 && bytes.length == 81920 && !AtlasHooks.blocked(mutant)) {
      int pos = mutant.equals("proto-b173-chunk-nibble") ? x * y * z + 32768 : x * y * z;
      if (AtlasHooks.take(mutant, "flipped nibble byte " + pos + " in Packet51MapChunk")) {
        byte[] copy = bytes.clone();
        copy[pos] ^= 1;
        return copy;
      }
    }
    return bytes;
  }

  private AtlasOrderHooks() {}
}
