import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Resolves inheritance chains from mod bytecode classes into official Minecraft 1.2.5 vanilla
 * classes and Forge/FML/ModLoader supertypes.
 */
final class EraDeltaHierarchy {
  private EraDeltaHierarchy() {
  }

  static boolean declaresInMod(String owner, Map<String, ClassNode> mods, String rawKey) {
    String cur = owner;
    Set<String> seen = new HashSet<>();
    while (cur != null && seen.add(cur)) {
      ClassNode cn = mods.get(cur);
      if (cn == null) return false;
      if (rawKey.startsWith("f:") && cn.fields != null) {
        for (FieldNode f : cn.fields) {
          if (("f:" + f.name + ":" + f.desc).equals(rawKey)) return true;
        }
      } else if (rawKey.startsWith("m:") && cn.methods != null) {
        for (MethodNode m : cn.methods) {
          if (("m:" + m.name + ":" + m.desc).equals(rawKey)) return true;
        }
      }
      cur = cn.superName;
    }
    return false;
  }

  static String findExternalSuper(
      String owner, Map<String, ClassNode> mods, EraJarIndex mc125) {
    String cur = owner;
    Set<String> seen = new HashSet<>();
    while (cur != null && seen.add(cur)) {
      if (mc125.clientRawMembers.containsKey(cur)
          || EraDeltaLoaderHooks.loaderSurfaceOf(cur) != null) {
        return cur;
      }
      ClassNode cn = mods.get(cur);
      cur = cn != null ? cn.superName : null;
    }
    return null;
  }

  static String findNearestVanillaSuper(
      ClassNode node, Map<String, ClassNode> mods, EraJarIndex mc125) {
    String cur = node.superName;
    Set<String> seen = new HashSet<>();
    while (cur != null && seen.add(cur)) {
      if (mc125.clientRawMembers.containsKey(cur)) return cur;
      ClassNode cn = mods.get(cur);
      cur = cn != null ? cn.superName : null;
    }
    return null;
  }

  static Set<String> collectLoaderParents(ClassNode node, Map<String, ClassNode> mods) {
    Set<String> result = new HashSet<>();
    Deque<String> queue = new ArrayDeque<>();
    Set<String> seen = new HashSet<>();
    if (node.superName != null) queue.add(node.superName);
    if (node.interfaces != null) queue.addAll(node.interfaces);
    while (!queue.isEmpty()) {
      String cur = queue.poll();
      if (!seen.add(cur)) continue;
      if (EraDeltaLoaderHooks.loaderSurfaceOf(cur) != null) result.add(cur);
      ClassNode cn = mods.get(cur);
      if (cn != null) {
        if (cn.superName != null) queue.add(cn.superName);
        if (cn.interfaces != null) queue.addAll(cn.interfaces);
      }
    }
    return result;
  }

  static String findDeclaringVanillaSuper(
      ClassNode node, Map<String, ClassNode> mods, EraJarIndex mc125, String rawKey) {
    Deque<String> queue = new ArrayDeque<>();
    Set<String> seen = new HashSet<>();
    if (node.superName != null) queue.add(node.superName);
    if (node.interfaces != null) queue.addAll(node.interfaces);
    while (!queue.isEmpty()) {
      String cur = queue.poll();
      if (!seen.add(cur)) continue;
      ClassNode mod = mods.get(cur);
      if (mod != null) {
        if (mod.superName != null) queue.add(mod.superName);
        if (mod.interfaces != null) queue.addAll(mod.interfaces);
        continue;
      }
      if (mc125.clientRawMembers.containsKey(cur)) {
        String decl = mc125.findClientDeclaringClass(cur, rawKey);
        if (decl != null) return decl;
      }
    }
    return null;
  }
}
