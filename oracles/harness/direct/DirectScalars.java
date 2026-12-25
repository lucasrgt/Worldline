package worldline.direct;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.logging.Level;
import java.util.logging.LogRecord;

/** Numbers and texts for {@link DirectValues}: usual limits, what the method names, what the receiver holds. */
final class DirectScalars {
  private static final int[] NUMBERS = {0, 1, -1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 15, 16, 17, 31, 32, 36, 39, 44,
      45, 63, 64, 65, 100, 127, 128, 255, 256, 257, -2, -16, -128, 1000, 1200, 32767, 32768, 65535, 1 << 20,
      -(1 << 20), 30000000, -30000001, Integer.MAX_VALUE, Integer.MIN_VALUE};
  private static final double[] REALS = {0, -0.0, 1, -1, 0.5, -0.5, 0.01, 1e-5, 2, 10, 45, 90, -90, 100, 180,
      -180, 270, 360, -360, 720, -720, 1000, 3e7, -3e7, 1e10, Double.NaN, Double.POSITIVE_INFINITY,
      Double.NEGATIVE_INFINITY};
  private static final String[] TEXTS = {"", "a", "part", "Part", "part one", "one\ntwo", "\u00a74red\u00a7",
      "\u00a7", "\u0001", "/part", "12", "-3", "\u00e9",
      "a longer text of more than thirty-two letters, twice over, and more"};
  private static final Level[] LEVELS = {Level.FINEST, Level.FINER, Level.FINE, Level.CONFIG, Level.INFO,
      Level.WARNING, Level.SEVERE, Level.OFF};
  private final List<Integer> near = new ArrayList<>();
  private final DirectObjects objects;
  /** What the called method looks at, or null for the usual values only. */
  DirectFocus focus;

  DirectScalars(DirectObjects objects) {
    this.objects = objects;
  }

  /** Forgets the receiver before. */
  void forget() {
    near.clear();
  }

  /** The numbers and texts of the receiver and of what it holds: a key or a slot that is there. */
  void remember(Object self, int depth) {
    if (self == null || DirectObjects.foreign(self.getClass()) || near.size() > 400)
      return;
    for (Field field : objects.fields(self.getClass())) {
      Object inside = DirectObjects.read(self, field);
      if (inside instanceof Integer || inside instanceof Byte || inside instanceof Short)
        near.add(((Number) inside).intValue());
      else if (inside instanceof Object[])
        for (int i = 0; i < Math.min(64, ((Object[]) inside).length) && depth > 0; i++)
          remember(((Object[]) inside)[i], 0);
      else if (depth > 0 && inside != null && !field.getType().isPrimitive())
        remember(inside, depth - 1);
      if (inside != null && inside.getClass().isArray())
        near.add(Array.getLength(inside));
    }
  }

  int whole(Random random) {
    int kind = random.nextInt(10);
    if (focus != null && !focus.numbers.isEmpty() && random.nextInt(4) == 0)
      return focus.numbers.get(random.nextInt(focus.numbers.size())).intValue()
          + (kind == 0 ? 1 : kind == 1 ? -1 : 0);
    if (!near.isEmpty() && random.nextInt(4) == 0)
      return near.get(random.nextInt(near.size())) + (kind == 0 ? 1 : kind == 1 ? -1 : 0);
    return kind < 5 ? NUMBERS[random.nextInt(NUMBERS.length)] : kind < 8 ? random.nextInt(20)
        : kind == 8 ? random.nextInt(400) - 100 : random.nextInt();
  }

  String text(Random random) {
    if (focus != null && !focus.texts.isEmpty() && random.nextInt(3) == 0)
      return focus.texts.get(random.nextInt(focus.texts.size()));
    int kind = random.nextInt(TEXTS.length + 1);
    return kind < TEXTS.length ? TEXTS[kind]
        : new String(new char[random.nextBoolean() ? 200 : 40000]).replace('\0', 'x');
  }

  Object primitive(Class<?> type, Random random) {
    if (type == boolean.class)
      return random.nextBoolean();
    if (type == double.class || type == float.class) {
      if (focus != null && !focus.numbers.isEmpty() && random.nextInt(4) == 0) {
        double seen = focus.numbers.get(random.nextInt(focus.numbers.size())) * (1 + (random.nextInt(3) - 1) * 0.01);
        return type == double.class ? (Object) seen : (Object) (float) seen;
      }
      double value = random.nextBoolean() ? REALS[random.nextInt(REALS.length)] : random.nextGaussian() * 20;
      return type == double.class ? (Object) value : (Object) (float) value;
    }
    int value = whole(random);
    return type == int.class ? (Object) value : type == long.class ? (Object) (long) value
        : type == short.class ? (Object) (short) value : type == byte.class ? (Object) (byte) value
        : (Object) (char) value;
  }

  /** A line for a log, at any level, with an exception or none. */
  LogRecord record(Random random) {
    LogRecord record = new LogRecord(LEVELS[random.nextInt(LEVELS.length)], text(random));
    record.setMillis(0L);
    IllegalStateException thrown = new IllegalStateException("part");
    thrown.setStackTrace(new StackTraceElement[0]); // it names the game's classes
    record.setThrown(random.nextInt(4) == 0 ? thrown : null);
    return record;
  }
}
