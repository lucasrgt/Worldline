package net.minecraft.src;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Calls into the wire oracle's barrier classes ({@code WireTickClient}, {@code WireNetCounter},
 * {@code WireWriterModel}). They live in the default package on the twin's class path, defined by
 * the same loader as the driver but never rewritten, so the driver reaches them by name.
 */
final class ClientstepWire {
  /** ThreadCloseConnection sleeps 2000 ms before networkShutdown: 40 server ticks. */
  static final int CLOSE_TIMER_TICKS = 40;

  private ClientstepWire() {
  }

  static Class<?> type(String name) {
    try {
      return Class.forName(name, true, ClientstepWire.class.getClassLoader());
    } catch (ClassNotFoundException error) {
      throw new IllegalStateException("wire barrier class missing: " + name, error);
    }
  }

  /** A public method of {@code target}'s class. */
  static Object call(Object target, String name, Class<?>[] parameters, Object... arguments) {
    return call(target, target.getClass(), name, parameters, arguments);
  }

  /** A public method of {@code type}, static when {@code target} is null. */
  static Object call(Object target, Class<?> type, String name, Class<?>[] parameters, Object... arguments) {
    try {
      Method method = type.getMethod(name, parameters);
      return method.invoke(target, arguments);
    } catch (InvocationTargetException error) {
      Throwable cause = error.getCause();
      if (cause instanceof RuntimeException)
        throw (RuntimeException) cause;
      throw new IllegalStateException(type.getName() + "." + name + " failed", cause);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(type.getName() + "." + name + " is not callable", error);
    }
  }
}
