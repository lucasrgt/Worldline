import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;

/**
 * The game's classes and members by their mapped names, for {@link LockstepParts}. The mapped twin
 * passes an empty table; the official twin's table gives each name its official one, as
 * {@code Owner=xx} for a class, {@code Owner.field=x} and {@code Owner.method()=x}.
 */
final class LockstepPartNames {
  static final String SERVER = "MinecraftServer";
  private final Map<String, String> official;

  LockstepPartNames(Map<String, String> official) {
    this.official = official;
  }

  private String name(String key, String mapped) {
    LockstepScript.require(official.isEmpty() || official.containsKey(key), "no official name for " + key);
    return official.getOrDefault(key, mapped);
  }

  Class<?> type(String owner) {
    try {
      return Class.forName(owner.equals(SERVER) ? "net.minecraft.server.MinecraftServer"
          : name(owner, "net.minecraft.src." + owner));
    } catch (ClassNotFoundException error) {
      throw new IllegalStateException("no class " + owner, error);
    }
  }

  private Field field(String owner, String member) throws NoSuchFieldException {
    Field field = type(owner).getDeclaredField(name(owner + "." + member, member));
    field.setAccessible(true);
    return field;
  }

  Object get(Object target, String owner, String member) {
    try {
      return field(owner, member).get(target);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("field is unreadable: " + owner + "." + member, error);
    }
  }

  void set(Object target, String owner, String member, Object value) {
    try {
      field(owner, member).set(target, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("field is unwritable: " + owner + "." + member, error);
    }
  }

  /** The class's only constructor with this many arguments. */
  Object create(String owner, Object... arguments) {
    for (Constructor<?> constructor : type(owner).getDeclaredConstructors())
      if (constructor.getParameterCount() == arguments.length) {
        constructor.setAccessible(true);
        try {
          return constructor.newInstance(arguments);
        } catch (InvocationTargetException error) {
          throw failure(owner, error.getCause());
        } catch (ReflectiveOperationException error) {
          throw new IllegalStateException("cannot create " + owner, error);
        }
      }
    throw new IllegalStateException("no constructor of " + owner);
  }

  /** Calls the method with these parameter types, declared by {@code owner}. */
  Object call(Object target, String owner, String member, Class<?>[] types, Object... arguments) {
    try {
      Method method = type(owner).getDeclaredMethod(name(owner + "." + member + "()", member), types);
      method.setAccessible(true);
      return method.invoke(target, arguments);
    } catch (InvocationTargetException error) {
      throw failure(owner + "." + member, error.getCause());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot call " + owner + "." + member, error);
    }
  }

  private static RuntimeException failure(String what, Throwable cause) {
    return cause instanceof RuntimeException ? (RuntimeException) cause : new IllegalStateException(what, cause);
  }
}
