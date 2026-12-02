package net.minecraft.src;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Cross-JDK call-stack matcher for {@link ClientstepPerception} and {@link ClientstepStats}.
 * Uses {@code java.lang.StackWalker} reflectively on JDK 9+ (exact declaring class, method name
 * and descriptor) and falls back on JDK 8 to {@code StackTraceElement} disambiguated against each
 * class's own bytecode {@code LineNumberTable} so overloaded obfuscated methods stay distinct.
 */
final class ClientstepStack {
  private static final Object WALKER;
  private static final Method WALK;
  private static final Method DECLARING_CLASS;
  private static final Method METHOD_NAME;
  private static final Method DESCRIPTOR;
  private static final Map<String, Set<Integer>> LINE_CACHE = new HashMap<>();

  static {
    Object walker = null;
    Method walk = null, decl = null, name = null, desc = null;
    try {
      Class<?> sw = Class.forName("java.lang.StackWalker");
      Class<?> opt = Class.forName("java.lang.StackWalker$Option");
      Class<?> sf = Class.forName("java.lang.StackWalker$StackFrame");
      Object retain = opt.getField("RETAIN_CLASS_REFERENCE").get(null);
      walker = sw.getMethod("getInstance", opt).invoke(null, retain);
      walk = sw.getMethod("walk", Function.class);
      decl = sf.getMethod("getDeclaringClass");
      name = sf.getMethod("getMethodName");
      desc = sf.getMethod("getDescriptor");
    } catch (Throwable unavailable) {
      walker = null;
    }
    WALKER = walker;
    WALK = walk;
    DECLARING_CLASS = decl;
    METHOD_NAME = name;
    DESCRIPTOR = desc;
  }

  private ClientstepStack() {
  }

  static boolean called(Class<?> owner, String[] member) {
    if (WALKER != null) {
      Function<Stream<?>, Boolean> fn = frames -> Boolean.valueOf(
          frames.anyMatch(frame -> matchesWalker(frame, owner, member)));
      return Boolean.TRUE.equals(invokeWalk(fn));
    }
    for (StackTraceElement frame : new Throwable().getStackTrace()) {
      if (matchesTrace(frame, owner, member)) return true;
    }
    return false;
  }

  static String triggerSite(Class<?> addStatOwner, String[] addStat, Class<?> triggerOwner,
      String[] trigger, Object[][] sites) {
    if (WALKER != null) {
      Function<Stream<?>, String> fn = frames -> {
        boolean inside = false;
        Iterator<?> it = frames.iterator();
        while (it.hasNext()) {
          Object frame = it.next();
          if (matchesWalker(frame, addStatOwner, addStat)
              || matchesWalker(frame, triggerOwner, trigger)) {
            inside = true;
            continue;
          }
          if (!inside) continue;
          for (Object[] row : sites) {
            if (matchesWalker(frame, (Class<?>) row[0], (String[]) row[1])) {
              return (String) row[2];
            }
          }
          return "?";
        }
        return null;
      };
      return (String) invokeWalk(fn);
    }
    boolean inside = false;
    for (StackTraceElement frame : new Throwable().getStackTrace()) {
      if (matchesTrace(frame, addStatOwner, addStat)
          || matchesTrace(frame, triggerOwner, trigger)) {
        inside = true;
        continue;
      }
      if (!inside) continue;
      for (Object[] row : sites) {
        if (matchesTrace(frame, (Class<?>) row[0], (String[]) row[1])) {
          return (String) row[2];
        }
      }
      return "?";
    }
    return null;
  }

  private static Object invokeWalk(Function<Stream<?>, ?> fn) {
    try {
      return WALK.invoke(WALKER, fn);
    } catch (Exception error) {
      throw new IllegalStateException("StackWalker failed", error);
    }
  }

  private static boolean matchesWalker(Object frame, Class<?> owner, String[] member) {
    try {
      return DECLARING_CLASS.invoke(frame) == owner
          && member[0].equals(METHOD_NAME.invoke(frame))
          && member[1].equals(DESCRIPTOR.invoke(frame));
    } catch (Exception error) {
      throw new IllegalStateException("StackFrame inspection failed", error);
    }
  }

  private static boolean matchesTrace(StackTraceElement frame, Class<?> owner, String[] member) {
    if (!owner.getName().equals(frame.getClassName()) || !member[0].equals(frame.getMethodName())) {
      return false;
    }
    Set<Integer> lines = methodLines(owner, member[0], member[1]);
    return lines.isEmpty() || lines.contains(Integer.valueOf(frame.getLineNumber()));
  }

  private static synchronized Set<Integer> methodLines(Class<?> owner, String name, String desc) {
    String key = owner.getName() + "#" + name + desc;
    Set<Integer> cached = LINE_CACHE.get(key);
    if (cached != null) return cached;
    Set<Integer> parsed = readLines(owner, name, desc);
    LINE_CACHE.put(key, parsed);
    return parsed;
  }

  private static Set<Integer> readLines(Class<?> owner, String targetName, String targetDesc) {
    Set<Integer> out = new HashSet<>();
    String resource = "/" + owner.getName().replace('.', '/') + ".class";
    try (InputStream raw = owner.getResourceAsStream(resource)) {
      if (raw == null) return out;
      DataInputStream in = new DataInputStream(raw);
      if (in.readInt() != 0xCAFEBABE) return out;
      in.readUnsignedShort();
      in.readUnsignedShort();
      int cpCount = in.readUnsignedShort();
      String[] utf8 = new String[cpCount];
      for (int i = 1; i < cpCount; i++) {
        int tag = in.readUnsignedByte();
        if (tag == 1) {
          utf8[i] = in.readUTF();
        } else if (tag == 3 || tag == 4 || tag == 9 || tag == 10 || tag == 11 || tag == 12
            || tag == 18) {
          skipFully(in, 4);
        } else if (tag == 5 || tag == 6) {
          skipFully(in, 8);
          i++;
        } else if (tag == 7 || tag == 8 || tag == 16) {
          skipFully(in, 2);
        } else if (tag == 15) {
          skipFully(in, 3);
        } else {
          return out;
        }
      }
      skipFully(in, 6);
      skipFully(in, in.readUnsignedShort() * 2);
      int fields = in.readUnsignedShort();
      for (int i = 0; i < fields; i++) {
        skipFully(in, 6);
        skipAttributes(in);
      }
      int methods = in.readUnsignedShort();
      for (int i = 0; i < methods; i++) {
        in.readUnsignedShort();
        String mName = utf8[in.readUnsignedShort()];
        String mDesc = utf8[in.readUnsignedShort()];
        int attrs = in.readUnsignedShort();
        boolean match = targetName.equals(mName) && targetDesc.equals(mDesc);
        for (int a = 0; a < attrs; a++) {
          String aName = utf8[in.readUnsignedShort()];
          int len = in.readInt();
          if (match && "Code".equals(aName)) {
            readCodeLines(in, utf8, out);
          } else {
            skipFully(in, len);
          }
        }
      }
    } catch (IOException ignored) {
    }
    return out;
  }

  private static void readCodeLines(DataInputStream in, String[] utf8, Set<Integer> out)
      throws IOException {
    skipFully(in, 4);
    skipFully(in, in.readInt());
    skipFully(in, in.readUnsignedShort() * 8);
    int attrs = in.readUnsignedShort();
    for (int i = 0; i < attrs; i++) {
      String aName = utf8[in.readUnsignedShort()];
      int len = in.readInt();
      if ("LineNumberTable".equals(aName)) {
        int count = in.readUnsignedShort();
        for (int j = 0; j < count; j++) {
          in.readUnsignedShort();
          out.add(Integer.valueOf(in.readUnsignedShort()));
        }
      } else {
        skipFully(in, len);
      }
    }
  }

  private static void skipAttributes(DataInputStream in) throws IOException {
    int attrs = in.readUnsignedShort();
    for (int i = 0; i < attrs; i++) {
      in.readUnsignedShort();
      skipFully(in, in.readInt());
    }
  }

  private static void skipFully(DataInputStream in, int bytes) throws IOException {
    int remaining = bytes;
    while (remaining > 0) {
      int skipped = in.skipBytes(remaining);
      if (skipped <= 0) throw new IOException("unexpected EOF");
      remaining -= skipped;
    }
  }
}
