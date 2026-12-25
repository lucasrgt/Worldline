package net.minecraft.src;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Reflection boundary of the driver. Field names are written as {@code @f:OWNER:NAME} markers in
 * mapped names; ClientstepRemap translates them for the official twin, and the name used at run
 * time is the segment after the last colon.
 */
final class ClientstepReflect {
  private ClientstepReflect() {
  }

  static Field field(Class<?> owner, String marker) {
    try {
      Field field = owner.getDeclaredField(marker.substring(marker.lastIndexOf(':') + 1));
      field.setAccessible(true);
      return field;
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("field is unreachable: " + marker, error);
    }
  }

  static Object get(Object target, Class<?> owner, String marker) {
    try {
      return field(owner, marker).get(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("field is unreadable: " + marker, error);
    }
  }

  static void set(Object target, Class<?> owner, String marker, Object value) {
    try {
      field(owner, marker).set(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("field is unwritable: " + marker, error);
    }
  }

  /** Field read via MethodHandle without forcing resolution of unrelated field types on owner. */
  static Object get(Object target, Class<?> owner, String marker, Class<?> type) {
    try {
      String name = marker.substring(marker.lastIndexOf(':') + 1);
      return privateLookup(owner).findGetter(owner, name, type).invoke(target);
    } catch (Throwable error) {
      throw new IllegalStateException("field is unreadable: " + marker, error);
    }
  }

  /** Field write via MethodHandle without forcing resolution of unrelated field types on owner. */
  static void set(Object target, Class<?> owner, String marker, Class<?> type, Object value) {
    try {
      String name = marker.substring(marker.lastIndexOf(':') + 1);
      privateLookup(owner).findSetter(owner, name, type).invoke(target, value);
    } catch (Throwable error) {
      throw new IllegalStateException("field is unwritable: " + marker, error);
    }
  }

  private static MethodHandles.Lookup privateLookup(Class<?> owner)
      throws ReflectiveOperationException {
    try {
      Method method = MethodHandles.class.getMethod(
          "privateLookupIn", Class.class, MethodHandles.Lookup.class);
      return (MethodHandles.Lookup) method.invoke(null, owner, MethodHandles.lookup());
    } catch (NoSuchMethodException jdk8) {
      Field field = MethodHandles.Lookup.class.getDeclaredField("IMPL_LOOKUP");
      field.setAccessible(true);
      return (MethodHandles.Lookup) field.get(null);
    }
  }

  /** Calls a declared no-argument method named by an @m:OWNER:NAME:()V marker. */
  static void call(Object target, Class<?> owner, String marker) {
    String[] parts = marker.split(":");
    try {
      java.lang.reflect.Method method = owner.getDeclaredMethod(parts[2]);
      method.setAccessible(true);
      method.invoke(target);
    } catch (java.lang.reflect.InvocationTargetException error) {
      throw new IllegalStateException(marker + " failed", error.getCause());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("method is unreachable: " + marker, error);
    }
  }

  /** Calls a declared method named by an @m:OWNER:NAME:DESC marker. */
  static Object call(Object target, Class<?> owner, String marker, Class<?>[] types, Object... arguments) {
    try {
      java.lang.reflect.Method method = owner.getDeclaredMethod(marker.split(":")[2], types);
      method.setAccessible(true);
      return method.invoke(target, arguments);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("method fails: " + marker, error);
    }
  }

  static <T> T allocate(Class<T> type) {
    try {
      Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
      Field field = unsafeType.getDeclaredField("theUnsafe");
      field.setAccessible(true);
      Object unsafe = field.get(null);
      return type.cast(unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, type));
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot allocate " + type.getName(), error);
    }
  }

  /** The JVM-wide generator behind Math.random(). */
  static Random math() {
    try {
      Field field = Class.forName("java.lang.Math$RandomNumberGeneratorHolder")
          .getDeclaredField("randomNumberGenerator");
      field.setAccessible(true);
      return (Random) field.get(null);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("Math.random() generator is unreachable", error);
    }
  }

  /** The 48-bit internal state of a java.util.Random. */
  static long state(Random random) {
    try {
      Field field = Random.class.getDeclaredField("seed");
      field.setAccessible(true);
      return ((AtomicLong) field.get(random)).get();
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("java.util.Random state is unreadable", error);
    }
  }

  /** Shared SHA-256 digest instance for Beta 1.7.3 and 1.2.5 client lockstep drivers. */
  static MessageDigest sha256() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException error) {
      throw new AssertionError(error);
    }
  }
}
