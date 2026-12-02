import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Resolves RetroMCP names to the classes and members of the running twin. The official twin
 * carries the RetroMCP {@code mappings.tiny} as the resource {@code worldline-names.tiny} (copied
 * by {@code RenderBuilder}); the mapped twin has no such resource and uses the names as written.
 * Lets name-independent probes in {@code common/} reach game state in both twins.
 */
public final class RenderNames {
  static final String RESOURCE = "worldline-names.tiny";
  private final Map<String, String> classes = new HashMap<>();
  private final Map<String, String> reverse = new HashMap<>();
  private final Map<String, String> fields = new HashMap<>();
  private final Map<String, String> fieldsReverse = new HashMap<>();
  private final Map<String, String> methods = new HashMap<>();
  private final boolean official;

  private RenderNames(boolean official) {
    this.official = official;
  }

  public static RenderNames load() throws IOException {
    InputStream in = RenderNames.class.getClassLoader().getResourceAsStream(RESOURCE);
    if (in == null) {
      return new RenderNames(false);
    }
    RenderNames names = new RenderNames(true);
    try (BufferedReader reader =
        new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      String owner = null;
      for (String line = reader.readLine(); line != null; line = reader.readLine()) {
        String[] p = line.split("\t", -1);
        if (p.length >= 3 && "c".equals(p[0])) {
          owner = p[1];
          if (!p[2].isEmpty()) {
            names.classes.put(p[1], p[2]);
            names.reverse.put(p[2], p[1]);
          }
        } else if (owner != null && p.length >= 5 && p[0].isEmpty() && !p[4].isEmpty()) {
          if ("f".equals(p[1])) {
            names.fields.put(owner + "." + p[3], p[4]);
            String runtimeOwner = names.classes.getOrDefault(owner, owner);
            names.fieldsReverse.put(runtimeOwner + "." + p[4], p[3]);
          } else if ("m".equals(p[1])) {
            names.methods.put(owner + "." + p[3] + p[2], p[4]);
          }
        }
      }
    }
    return names;
  }

  /** RetroMCP internal name (for example {@code net/minecraft/src/GuiButton}) to a loaded class. */
  public Class<?> cls(String mapped) {
    String runtime = official ? classes.getOrDefault(mapped, mapped) : mapped;
    try {
      return Class.forName(runtime.replace('/', '.'), true, RenderNames.class.getClassLoader());
    } catch (ClassNotFoundException error) {
      throw new IllegalStateException("class not found: " + mapped + " -> " + runtime, error);
    }
  }

  /** RetroMCP simple name of a runtime class, identical in both twins. */
  public String simpleName(Class<?> type) {
    String internal = type.getName().replace('.', '/');
    String mapped = official ? reverse.getOrDefault(internal, internal) : internal;
    return mapped.substring(mapped.lastIndexOf('/') + 1);
  }

  /** RetroMCP name of a runtime field, identical in both twins. */
  public String fieldName(Field field) {
    if (!official) {
      return field.getName();
    }
    String owner = field.getDeclaringClass().getName().replace('.', '/');
    return fieldsReverse.getOrDefault(owner + "." + field.getName(), field.getName());
  }

  public boolean isInstance(String mapped, Object value) {
    return value != null && cls(mapped).isInstance(value);
  }

  public Field field(String owner, String name) {
    String runtime = official ? fields.get(owner + "." + name) : name;
    if (runtime == null) {
      throw new IllegalStateException("no official name for field " + owner + "." + name);
    }
    try {
      Field field = cls(owner).getDeclaredField(runtime);
      field.setAccessible(true);
      return field;
    } catch (NoSuchFieldException error) {
      throw new IllegalStateException("field not found: " + owner + "." + name, error);
    }
  }

  /** {@code desc} is the RetroMCP descriptor, for example {@code (III)V}. */
  public Method method(String owner, String name, String desc) {
    String wanted = official ? translate(desc) : desc;
    String direct = official ? methods.get(owner + "." + name + desc) : name;
    List<String> candidates = new ArrayList<>();
    if (direct != null) {
      candidates.add(direct);
    } else { // an interface method is mapped on the interface only (IProgressUpdate)
      methods.forEach((key, value) -> {
        if (key.endsWith("." + name + desc)) {
          candidates.add(value);
        }
      });
    }
    for (Method method : cls(owner).getDeclaredMethods()) {
      if (candidates.contains(method.getName()) && descriptor(method).equals(wanted)) {
        method.setAccessible(true);
        return method;
      }
    }
    throw new IllegalStateException("method not found: " + owner + "." + name + desc);
  }

  public Object get(Object target, String owner, String name) {
    try {
      return field(owner, name).get(target);
    } catch (IllegalAccessException error) {
      throw new IllegalStateException("cannot read " + owner + "." + name, error);
    }
  }

  public void set(Object target, String owner, String name, Object value) {
    try {
      field(owner, name).set(target, value);
    } catch (IllegalAccessException error) {
      throw new IllegalStateException("cannot write " + owner + "." + name, error);
    }
  }

  public Object call(Object target, String owner, String name, String desc, Object... args) {
    try {
      return method(owner, name, desc).invoke(target, args);
    } catch (ReflectiveOperationException error) {
      Throwable cause = error.getCause() != null ? error.getCause() : error;
      throw new IllegalStateException("call failed: " + owner + "." + name + desc, cause);
    }
  }

  private String translate(String desc) {
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < desc.length(); i++) {
      char c = desc.charAt(i);
      out.append(c);
      if (c == 'L') {
        int end = desc.indexOf(';', i);
        String type = desc.substring(i + 1, end);
        out.append(classes.getOrDefault(type, type)).append(';');
        i = end;
      }
    }
    return out.toString();
  }

  private static String descriptor(Method method) {
    StringBuilder out = new StringBuilder("(");
    for (Class<?> type : method.getParameterTypes()) {
      out.append(typeDescriptor(type));
    }
    return out.append(')').append(typeDescriptor(method.getReturnType())).toString();
  }

  private static String typeDescriptor(Class<?> type) {
    if (type.isPrimitive()) {
      if (type == void.class) return "V";
      if (type == boolean.class) return "Z";
      if (type == byte.class) return "B";
      if (type == short.class) return "S";
      if (type == char.class) return "C";
      if (type == int.class) return "I";
      if (type == long.class) return "J";
      if (type == float.class) return "F";
      return "D";
    }
    if (type.isArray()) {
      return type.getName().replace('.', '/');
    }
    return "L" + type.getName().replace('.', '/') + ";";
  }
}
