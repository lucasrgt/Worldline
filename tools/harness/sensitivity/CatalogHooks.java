import java.lang.reflect.InvocationTargetException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** The candidate's bootstrap helper. Each JVM runs one intervention and reports its first effect. */
public final class CatalogHooks {
  private static final AtomicBoolean exercised = new AtomicBoolean();
  private static Object tickingWorld;

  private static void witness(String detail) {
    System.out.println("SENSITIVITY_EXERCISED " + detail);
  }

  public static int entityId(int original) {
    if (!exercised.compareAndSet(false, true)) return original;
    witness("next entity ID advanced from " + original + " to " + (original + 1));
    return original + 1;
  }

  public static void beginTick(Object world) {
    tickingWorld = world;
  }

  public static void endLighting(Object world) {
    if (world == tickingWorld) tickingWorld = null;
  }

  public static Object light(List<?> pending, int index, Object world) {
    if (world == tickingWorld && index >= 1 && index == pending.size() - 1
        && exercised.compareAndSet(false, true)) {
      witness("reversed the first two pending light regions, queue size " + pending.size());
      Collections.swap(pending, index - 1, index);
    }
    return pending.remove(index);
  }

  public static void save(Object loader, Object world, Object chunk) throws Throwable {
    if (exercised.compareAndSet(false, true)) {
      var type = chunk.getClass();
      witness("skipped chunk save at " + type.getField("xPosition").getInt(chunk) + ","
          + type.getField("zPosition").getInt(chunk));
      return;
    }
    var classes = loader.getClass().getClassLoader();
    String prefix = "net.minecraft.src.";
    var type = classes.loadClass(prefix + "IChunkLoader");
    var method = type.getMethod("saveChunk", classes.loadClass(prefix + "World"),
        classes.loadClass(prefix + "Chunk"));
    try {
      method.invoke(loader, world, chunk);
    } catch (InvocationTargetException failure) {
      throw failure.getCause();
    }
  }

  public static float rounded(float value) {
    if (!exercised.get() && Float.isFinite(value)) {
      float lower = Float.float16ToFloat(Float.floatToFloat16(value));
      if (Float.isFinite(lower) && Float.floatToRawIntBits(lower) != Float.floatToRawIntBits(value)
          && exercised.compareAndSet(false, true)) {
        witness("NBT float rounded through binary16 from " + Float.toHexString(value)
            + " to " + Float.toHexString(lower));
        return lower;
      }
    }
    return value;
  }

  public static void delay(Object tick) throws ReflectiveOperationException {
    if (!exercised.compareAndSet(false, true)) return;
    var time = tick.getClass().getField("scheduledTime");
    long original = time.getLong(tick);
    time.setLong(tick, original + 1);
    witness("scheduled entry delayed from " + original + " to " + (original + 1));
  }

  public static boolean spawned(boolean accepted, Object entity) {
    if (accepted && !exercised.get()) {
      for (Class<?> type = entity.getClass(); type != null; type = type.getSuperclass()) {
        if (type.getName().equals("net.minecraft.src.EntityPlayer")) break;
        if (type.getName().equals("net.minecraft.src.EntityLiving") && exercised.compareAndSet(false, true)) {
          Math.random();
          witness("consumed Math.random after spawning " + entity.getClass().getSimpleName());
          break;
        }
      }
    }
    return accepted;
  }

  public static boolean enqueue(List<Object> queue, Object packet) {
    boolean added = queue.add(packet);
    int last = queue.size() - 1;
    if (!exercised.get() && added && last > 0 && queue.get(last - 1).getClass() == packet.getClass()
        && queue.get(last - 1) != packet && exercised.compareAndSet(false, true)) {
      Collections.swap(queue, last - 1, last);
      witness("swapped two queued " + packet.getClass().getSimpleName() + " packets at index " + (last - 1));
    }
    return added;
  }

  public static byte[] chunkNibble(byte[] bytes, int x, int y, int z) {
    if (x == 16 && y == 128 && z == 16 && bytes.length == 81920 && exercised.compareAndSet(false, true)) {
      byte[] changed = bytes.clone();
      int offset = x * y * z;
      changed[offset] ^= 1;
      witness("flipped the low metadata nibble of the first block in the outgoing full chunk");
      return changed;
    }
    return bytes;
  }

  private CatalogHooks() {}
}
