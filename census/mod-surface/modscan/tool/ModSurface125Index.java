import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Official Minecraft 1.2.5 client and server bytecode index and inheritance lookup helpers for
 * {@link ModSurface125Scanner}.
 */
final class ModSurface125Index {
  final TinyMappings mappings;
  final Map<String, ClassNode> clientJar;
  final Map<String, ClassNode> serverJar;
  final Map<String, Set<String>> clientMembers;
  final Map<String, Set<String>> serverMembers;
  final Map<String, Set<String>> serverNamedMembers;
  final ModSurfaceB173Intermediary inter;

  ModSurface125Index(Path clientJarPath, Path serverJarPath, TinyMappings mappings)
      throws IOException {
    this(clientJarPath, serverJarPath, mappings, Collections.<Path>emptyList());
  }

  ModSurface125Index(
      Path clientJarPath, Path serverJarPath, TinyMappings mappings, List<Path> intermediaryJars)
      throws IOException {
    this.mappings = mappings;
    this.clientJar = loadVanillaJar(clientJarPath);
    this.serverJar = loadVanillaJar(serverJarPath);
    this.clientMembers = indexRawMembers(this.clientJar);
    this.serverMembers = indexRawMembers(this.serverJar);
    this.serverNamedMembers = indexNamedMembers(this.serverJar, mappings);
    this.inter = intermediaryJars == null || intermediaryJars.isEmpty()
        ? null
        : new ModSurfaceB173Intermediary(intermediaryJars, mappings,
            this.clientJar, this.serverJar, this.clientMembers, this.serverMembers);
  }

  static String canonicalModGroup(String archiveId) {
    String base = archiveId;
    int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
    if (slash >= 0) {
      base = base.substring(slash + 1);
    }
    int dot = base.lastIndexOf('.');
    if (dot > 0) {
      base = base.substring(0, dot);
    }
    String lower = base.toLowerCase(Locale.ROOT);
    if (lower.startsWith("mod_")) {
      lower = lower.substring(4);
    }
    StringBuilder key = new StringBuilder();
    for (int i = 0; i < lower.length(); i++) {
      char ch = lower.charAt(i);
      if (ch == '-' || ch == '_' || ch == ' ') {
        break;
      }
      if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) {
        key.append(ch);
      }
    }
    return key.length() > 0 ? key.toString() : lower;
  }

  static Map<String, ClassNode> parseModClasses(ScanModels.ArchiveUnit unit) {
    Map<String, ClassNode> nodes = new TreeMap<String, ClassNode>();
    for (byte[] raw : unit.classes().values()) {
      try {
        ClassNode node = new ClassNode();
        new ClassReader(raw).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        nodes.put(node.name, node);
      } catch (Exception ignored) {
        // Ignore malformed entries.
      }
    }
    return nodes;
  }

  static String resolveTarget(
      String owner, String rawKey, Map<String, ClassNode> modNodes, Map<String, ClassNode> jar) {
    if (owner.startsWith("[")) {
      return null;
    }
    if (!modNodes.containsKey(owner)) {
      return jar.containsKey(owner) ? owner : null;
    }
    String cur = owner;
    Set<String> seen = new HashSet<String>();
    while (cur != null && seen.add(cur)) {
      if (jar.containsKey(cur)) {
        return cur;
      }
      ClassNode cn = modNodes.get(cur);
      if (cn == null) {
        return null;
      }
      if (rawKey.startsWith("f:") && cn.fields != null) {
        for (FieldNode f : cn.fields) {
          if (("f:" + f.name + ":" + f.desc).equals(rawKey)) {
            return null;
          }
        }
      } else if (rawKey.startsWith("m:") && cn.methods != null) {
        for (MethodNode m : cn.methods) {
          if (("m:" + m.name + ":" + m.desc).equals(rawKey)) {
            return null;
          }
        }
      }
      cur = cn.superName;
    }
    return null;
  }

  static String findDeclaringVanillaSuper(
      ClassNode node,
      Map<String, ClassNode> modNodes,
      Map<String, ClassNode> jar,
      Map<String, Set<String>> mems,
      String rawKey) {
    Deque<String> queue = new ArrayDeque<String>();
    Set<String> seen = new HashSet<String>();
    if (node.superName != null) {
      queue.add(node.superName);
    }
    if (node.interfaces != null) {
      queue.addAll(node.interfaces);
    }
    while (!queue.isEmpty()) {
      String cur = queue.poll();
      if (!seen.add(cur)) {
        continue;
      }
      ClassNode mod = modNodes.get(cur);
      if (mod != null && !jar.containsKey(cur)) {
        if (mod.superName != null) {
          queue.add(mod.superName);
        }
        if (mod.interfaces != null) {
          queue.addAll(mod.interfaces);
        }
        continue;
      }
      if (jar.containsKey(cur)) {
        String decl = findDeclaring(cur, rawKey, jar, mems);
        if (decl != null) {
          return decl;
        }
      }
    }
    return null;
  }

  static String findDeclaring(
      String start, String rawKey, Map<String, ClassNode> jar, Map<String, Set<String>> mems) {
    Deque<String> queue = new ArrayDeque<String>();
    Set<String> seen = new HashSet<String>();
    queue.add(start);
    while (!queue.isEmpty()) {
      String cur = queue.poll();
      if (!seen.add(cur)) {
        continue;
      }
      Set<String> set = mems.get(cur);
      if (set != null && set.contains(rawKey)) {
        return cur;
      }
      ClassNode cn = jar.get(cur);
      if (cn != null) {
        if (cn.superName != null) {
          queue.add(cn.superName);
        }
        if (cn.interfaces != null) {
          queue.addAll(cn.interfaces);
        }
      }
    }
    return null;
  }

  static String mapOrSelf(Map<String, String> map, String key) {
    String val = map.get(key);
    return val != null ? val : key;
  }

  static String mapOrSelf(Map<String, String> map, String key, String fallback) {
    String val = map.get(key);
    return val != null ? val : fallback;
  }

  private static Map<String, ClassNode> loadVanillaJar(Path jarPath) throws IOException {
    ZipReader.ZipContents contents = ZipReader.readFile(jarPath, false);
    Map<String, ClassNode> map = new HashMap<String, ClassNode>();
    for (byte[] bytes : contents.classes().values()) {
      ClassNode node = new ClassNode();
      new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
      if (!EraJarIndex.isBundledLibrary(node.name)) {
        map.put(node.name, node);
      }
    }
    return map;
  }

  private static Map<String, Set<String>> indexRawMembers(Map<String, ClassNode> jar) {
    Map<String, Set<String>> out = new HashMap<String, Set<String>>();
    for (ClassNode cn : jar.values()) {
      Set<String> set = new HashSet<String>();
      if (cn.fields != null) {
        for (FieldNode f : cn.fields) {
          set.add("f:" + f.name + ":" + f.desc);
        }
      }
      if (cn.methods != null) {
        for (MethodNode m : cn.methods) {
          set.add("m:" + m.name + ":" + m.desc);
        }
      }
      out.put(cn.name, set);
    }
    return out;
  }

  private static Map<String, Set<String>> indexNamedMembers(
      Map<String, ClassNode> serverJar, TinyMappings mappings) {
    Map<String, Set<String>> out = new HashMap<String, Set<String>>();
    for (ClassNode cn : serverJar.values()) {
      String namedCls = mapOrSelf(mappings.serverToNamed, cn.name);
      Set<String> set = out.get(namedCls);
      if (set == null) {
        set = new HashSet<String>();
        out.put(namedCls, set);
      }
      if (cn.fields != null) {
        for (FieldNode f : cn.fields) {
          String nf = mapOrSelf(mappings.serverFieldToNamed,
              cn.name + "#" + f.name + ":" + f.desc, f.name);
          String nd = TinyMappings.remapDescriptor(f.desc, mappings.serverToNamed);
          set.add(nf + ":" + nd);
        }
      }
      if (cn.methods != null) {
        for (MethodNode m : cn.methods) {
          String nm = EraJarIndex.resolveMethodName(
              cn.name, m.name, m.desc, serverJar, mappings.serverMethodToNamed);
          String nd = TinyMappings.remapDescriptor(m.desc, mappings.serverToNamed);
          set.add(nm + ":" + nd);
        }
      }
    }
    return out;
  }
}
