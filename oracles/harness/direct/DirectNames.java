package worldline.direct;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The mapped names of the game's classes and members, in the twin that has them and in the official one. */
final class DirectNames {
  private final ClassLoader game;
  /** Mapped class to official class; empty in the mapped twin. */
  private final Map<String, String> classes = new HashMap<>();
  /** Official class, a space, and the official name and descriptor of a member, to its mapped name. */
  private final Map<String, String> members = new HashMap<>();

  DirectNames(ClassLoader game) {
    this.game = game;
    if (has("net.minecraft.src.World"))
      return;
    int column = has("net.minecraft.client.Minecraft") ? 2 : 3;
    try (InputStream in = DirectNames.class.getResourceAsStream("/worldline-names.tiny")) {
      List<String[]> lines = new ArrayList<>();
      BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
      for (String line = reader.readLine(); line != null; line = reader.readLine())
        lines.add(line.split("\t"));
      for (String[] row : lines)
        if (row[0].equals("c") && row.length > column && !row[column].isEmpty())
          classes.put(row[1], row[column]);
      String owner = null;
      for (String[] row : lines)
        if (row[0].equals("c"))
          owner = row.length > column && !row[column].isEmpty() ? row[column] : null;
        else if (owner != null && row.length > column + 2 && row[0].isEmpty() && !row[column + 2].isEmpty())
          members.put(owner + " " + row[column + 2] + official(row[2]), row[3]);
    } catch (IOException error) {
      throw new IllegalStateException("cannot read the names", error);
    }
  }

  private boolean has(String name) {
    try {
      Class.forName(name, false, game);
      return true;
    } catch (ClassNotFoundException absent) {
      return false;
    }
  }

  private String official(String descriptor) {
    StringBuilder out = new StringBuilder();
    for (int at = 0; at < descriptor.length(); at++) {
      out.append(descriptor.charAt(at));
      if (descriptor.charAt(at) == 'L') {
        int end = descriptor.indexOf(';', at);
        String name = descriptor.substring(at + 1, end);
        out.append(classes.getOrDefault(name, name)).append(';');
        at = end;
      }
    }
    return out.toString();
  }

  /** A class by its mapped name; one without a folder is in the game's own package. */
  Class<?> type(String name) {
    String[] plain = {"int", "I", "byte", "B", "short", "S", "char", "C", "long", "J", "float", "F", "double", "D",
        "boolean", "Z"};
    String full = name;
    int arrays = 0;
    for (; full.startsWith("*"); arrays++)
      full = full.substring(1);
    String made = null;
    for (int i = 0; i < plain.length; i += 2)
      if (full.equals(plain[i]))
        made = plain[i + 1];
    try {
      if (made != null)
        return Class.forName("[" + new String(new char[arrays]).replace('\0', '[') + made).getComponentType();
      else {
        full = full.indexOf('/') < 0 ? "net/minecraft/src/" + full : full;
        full = classes.getOrDefault(full, full).replace('/', '.');
        if (arrays == 0)
          return Class.forName(full, true, game);
        made = "L" + full + ";";
      }
      return Class.forName(new String(new char[arrays]).replace('\0', '[') + made, true, game);
    } catch (ClassNotFoundException absent) {
      throw new IllegalStateException("no class " + name, absent);
    }
  }

  Field field(Class<?> type, String name) {
    for (Class<?> up = type; up != null; up = up.getSuperclass())
      for (Field field : up.getDeclaredFields())
        if (name.equals(named(up, field.getName(), DirectCalls.descriptor(field.getType()), field.getName()))) {
          field.setAccessible(true);
          return field;
        }
    throw new IllegalStateException("no field " + name + " in " + type.getName());
  }

  /** The methods of this name and number of arguments that a class has or inherits, the nearest of each kind. */
  List<Executable> methods(Class<?> type, String name, int arguments) {
    Map<String, Executable> found = new java.util.LinkedHashMap<>();
    if (name.equals("<init>"))
      for (Constructor<?> one : type.getDeclaredConstructors())
        found.put(DirectCalls.signature(one), one);
    else
      methods(type, name, found);
    found.values().removeIf(one -> one.getParameterCount() != arguments || one.isSynthetic());
    for (Executable one : found.values())
      one.setAccessible(true);
    return new ArrayList<>(found.values());
  }

  private void methods(Class<?> type, String name, Map<String, Executable> found) {
    if (type == null)
      return;
    for (java.lang.reflect.Method one : type.getDeclaredMethods())
      if (name.equals(mapped(type, one.getName(), DirectCalls.signature(one))))
        found.putIfAbsent(one.getName() + DirectCalls.signature(one), one);
    methods(type.getSuperclass(), name, found);
    for (Class<?> up : type.getInterfaces())
      methods(up, name, found);
  }

  private String mapped(Class<?> type, String name, String signature) {
    String found = above(type, name, signature);
    return found == null ? name : found;
  }

  private String above(Class<?> type, String name, String signature) {
    if (type == null || members.isEmpty())
      return null;
    String found = named(type, name, signature, null);
    found = found == null ? above(type.getSuperclass(), name, signature) : found;
    for (Class<?> up : type.getInterfaces())
      found = found == null ? above(up, name, signature) : found;
    return found;
  }

  private String named(Class<?> type, String name, String descriptor, String otherwise) {
    return members.getOrDefault(type.getName().replace('.', '/') + " " + name + descriptor, otherwise);
  }
}
