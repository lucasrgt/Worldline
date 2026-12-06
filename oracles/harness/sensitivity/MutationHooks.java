import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.SortedSet;

/** Loaded only into the diagnostic candidate. Activation is independent of the oracle observation. */
public final class MutationHooks {
  private static boolean exercised;
  private static final List<Runnable> queued = new ArrayList<>();

  private static void witness(String detail) {
    if (!exercised)
      System.out.println("SENSITIVITY_EXERCISED " + detail);
    exercised = true;
  }

  public static byte[] wool(byte[] metadata, byte[] blocks) {
    byte[] result = metadata;
    for (int index = 0; index < blocks.length; index++) {
      int shift = (index & 1) * 4;
      if (blocks[index] == 35 && ((metadata[index >> 1] >> shift) & 15) != 0) {
        if (result == metadata)
          result = metadata.clone();
        result[index >> 1] &= (byte) ~(15 << shift);
        witness("nonzero wool metadata cleared on disk");
      }
    }
    return result;
  }

  public static int draw(Random random, int bound) {
    if (!exercised) {
      random.nextInt();
      witness("extra Random.nextInt before block tick RNG");
    }
    return random.nextInt(bound);
  }

  public static Object nextTick(SortedSet<?> ticks, Object first, long now) throws ReflectiveOperationException {
    if (exercised || ticks.size() < 2)
      return first;
    Iterator<?> order = ticks.iterator();
    order.next();
    Object second = order.next();
    Field time = first.getClass().getField("scheduledTime");
    if (time.getLong(first) == time.getLong(second) && time.getLong(second) <= now) {
      witness("exchanged " + entry(first) + " and " + entry(second) + " at world time " + now);
      return second;
    }
    return first;
  }

  private static String entry(Object tick) throws ReflectiveOperationException {
    Class<?> type = tick.getClass();
    return type.getField("blockID").getInt(tick) + "@"
        + type.getField("xCoord").getInt(tick) + "," + type.getField("yCoord").getInt(tick)
        + "," + type.getField("zCoord").getInt(tick);
  }

  public static void sound(Object listener, String name, double x, double y, double z, float volume, float pitch)
      throws ReflectiveOperationException {
    Class<?> type = listener.getClass().getClassLoader().loadClass("net.minecraft.src.IWorldAccess");
    Method play = type.getMethod("playSound", String.class, double.class, double.class, double.class,
        float.class, float.class);
    queued.add(() -> {
      try {
        play.invoke(listener, name, x, y, z, volume, pitch);
      } catch (ReflectiveOperationException failure) {
        throw new IllegalStateException(failure);
      }
    });
  }

  public static void tick() {
    if (queued.isEmpty())
      return;
    List<Runnable> pending = new ArrayList<>(queued);
    queued.clear();
    pending.forEach(Runnable::run);
    witness("delivered queued sound on the next client tick");
  }

  private MutationHooks() {}
}
