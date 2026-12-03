import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.JumpInsnNode;
import jdk.internal.org.objectweb.asm.tree.LookupSwitchInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.TableSwitchInsnNode;

/**
 * Loads official Beta 1.7.3 client JaCoCo 0.8.12 XML coverage into canonical RetroMCP class and
 * method sets, propagating non-private non-static method execution to supertypes and across
 * synthetic {@code ACC_BRIDGE} delegators.
 */
final class ModSurfaceB173Jacoco {
  final Set<String> coveredClasses = new HashSet<String>();
  final Set<String> coveredMethods = new HashSet<String>();
  int xmlClassesExecuted;
  int xmlMethodsExecuted;

  private ModSurfaceB173Jacoco() {
  }

  static ModSurfaceB173Jacoco load(Path xmlPath, ModSurfaceB173Index index) throws IOException {
    ModSurfaceB173Jacoco out = new ModSurfaceB173Jacoco();
    if (xmlPath == null || !Files.isRegularFile(xmlPath)) {
      return out;
    }
    TinyMappings mappings = index.mappings;
    Map<String, ClassNode> clientJar = index.clientJar;
    String xml = new String(Files.readAllBytes(xmlPath), StandardCharsets.UTF_8);
    int pos = 0;
    while ((pos = xml.indexOf("<class name=\"", pos)) >= 0) {
      int openEnd = xml.indexOf('>', pos);
      if (openEnd < 0) {
        break;
      }
      if (xml.charAt(openEnd - 1) == '/') {
        pos = openEnd + 1;
        continue;
      }
      int end = xml.indexOf("</class>", openEnd);
      if (end < 0) {
        break;
      }
      String body = xml.substring(pos, end);
      String obfCls = attr(body.substring(0, openEnd - pos + 1), "name");
      if (!clientJar.containsKey(obfCls)) {
        pos = end + 8;
        continue;
      }
      String namedCls = ModSurface125Index.mapOrSelf(mappings.clientToNamed, obfCls);
      if (instrCovered(body, true) > 0L) {
        out.xmlClassesExecuted++;
        markHierarchy(obfCls, mappings, clientJar, out.coveredClasses);
      }
      parseClassMethods(body, openEnd - pos + 1, obfCls, namedCls, mappings, clientJar, out);
      pos = end + 8;
    }
    propagateBridgeMethods(mappings, clientJar, out.coveredClasses, out.coveredMethods);
    propagateSyntheticAccessors(mappings, clientJar, out.coveredClasses, out.coveredMethods);
    return out;
  }

  boolean isEmpty() {
    return coveredClasses.isEmpty() && coveredMethods.isEmpty();
  }

  private static void parseClassMethods(
      String body, int startPos, String obfCls, String namedCls,
      TinyMappings mappings, Map<String, ClassNode> clientJar, ModSurfaceB173Jacoco out) {
    ClassNode cn = clientJar.get(obfCls);
    int mpos = startPos;
    while ((mpos = body.indexOf("<method ", mpos)) >= 0) {
      int mOpenEnd = body.indexOf('>', mpos);
      if (mOpenEnd < 0) {
        break;
      }
      if (body.charAt(mOpenEnd - 1) == '/') {
        mpos = mOpenEnd + 1;
        continue;
      }
      int mend = body.indexOf("</method>", mOpenEnd);
      if (mend < 0) {
        break;
      }
      String mbody = body.substring(mpos, mend);
      if (instrCovered(mbody, false) > 0L) {
        out.xmlMethodsExecuted++;
        String header = mbody.substring(0, mOpenEnd - mpos + 1);
        String obfName = attr(header, "name");
        String obfDesc = attr(header, "desc");
        String namedMethod = EraJarIndex.resolveMethodName(
            obfCls, obfName, obfDesc, clientJar, mappings.clientMethodToNamed);
        String namedDesc = TinyMappings.remapDescriptor(obfDesc, mappings.clientToNamed);
        out.coveredMethods.add(namedCls + "#" + namedMethod + ":" + namedDesc);
        if (isOverridable(cn, obfName, obfDesc)) {
          Set<String> seen = new HashSet<String>();
          seen.add(obfCls);
          markSupers(obfCls, obfName, obfDesc, namedDesc,
              mappings, clientJar, seen, out.coveredMethods);
        }
      }
      mpos = mend + 9;
    }
  }

  private static void propagateBridgeMethods(
      TinyMappings mappings,
      Map<String, ClassNode> clientJar,
      Set<String> coveredClasses,
      Set<String> coveredMethods) {
    for (ClassNode node : clientJar.values()) {
      String namedCls = ModSurface125Index.mapOrSelf(mappings.clientToNamed, node.name);
      if (node.methods == null || !coveredClasses.contains(namedCls)) {
        continue;
      }
      for (MethodNode mn : node.methods) {
        if ((mn.access & Opcodes.ACC_BRIDGE) == 0 || mn.instructions == null) {
          continue;
        }
        for (AbstractInsnNode insn = mn.instructions.getFirst();
            insn != null; insn = insn.getNext()) {
          if (!(insn instanceof MethodInsnNode)) {
            continue;
          }
          MethodInsnNode mi = (MethodInsnNode) insn;
          String tNamed = ModSurface125Index.mapOrSelf(mappings.clientToNamed, mi.owner);
          String tMethod = EraJarIndex.resolveMethodName(
              mi.owner, mi.name, mi.desc, clientJar, mappings.clientMethodToNamed);
          String tKey = tNamed + "#" + tMethod + ":"
              + TinyMappings.remapDescriptor(mi.desc, mappings.clientToNamed);
          if (coveredMethods.contains(tKey)) {
            String bMethod = EraJarIndex.resolveMethodName(
                node.name, mn.name, mn.desc, clientJar, mappings.clientMethodToNamed);
            String bDesc = TinyMappings.remapDescriptor(mn.desc, mappings.clientToNamed);
            coveredMethods.add(namedCls + "#" + bMethod + ":" + bDesc);
            Set<String> seen = new HashSet<String>();
            seen.add(node.name);
            markSupers(node.name, mn.name, mn.desc, bDesc,
                mappings, clientJar, seen, coveredMethods);
            break;
          }
        }
      }
    }
  }

  /**
   * Marks {@code ACC_SYNTHETIC | ACC_STATIC} outer-class accessors (omitted from JaCoCo XML) as
   * covered when an executed method invokes them unconditionally in its entry basic block.
   */
  private static void propagateSyntheticAccessors(
      TinyMappings mappings,
      Map<String, ClassNode> clientJar,
      Set<String> coveredClasses,
      Set<String> coveredMethods) {
    for (ClassNode node : clientJar.values()) {
      String namedCls = ModSurface125Index.mapOrSelf(mappings.clientToNamed, node.name);
      if (node.methods == null || !coveredClasses.contains(namedCls)) {
        continue;
      }
      for (MethodNode mn : node.methods) {
        if (mn.instructions == null) {
          continue;
        }
        String cMethod = EraJarIndex.resolveMethodName(
            node.name, mn.name, mn.desc, clientJar, mappings.clientMethodToNamed);
        String cKey = namedCls + "#" + cMethod + ":"
            + TinyMappings.remapDescriptor(mn.desc, mappings.clientToNamed);
        if (!coveredMethods.contains(cKey)) {
          continue;
        }
        for (AbstractInsnNode insn = mn.instructions.getFirst();
            insn != null; insn = insn.getNext()) {
          int op = insn.getOpcode();
          if (insn instanceof JumpInsnNode || insn instanceof TableSwitchInsnNode
              || insn instanceof LookupSwitchInsnNode
              || (op >= Opcodes.IRETURN && op <= Opcodes.RETURN) || op == Opcodes.ATHROW) {
            break;
          }
          if (op == Opcodes.INVOKESTATIC && insn instanceof MethodInsnNode) {
            MethodInsnNode mi = (MethodInsnNode) insn;
            if (isSyntheticStatic(clientJar.get(mi.owner), mi.name, mi.desc)) {
              String tNamed = ModSurface125Index.mapOrSelf(mappings.clientToNamed, mi.owner);
              String tMethod = EraJarIndex.resolveMethodName(
                  mi.owner, mi.name, mi.desc, clientJar, mappings.clientMethodToNamed);
              String tDesc = TinyMappings.remapDescriptor(mi.desc, mappings.clientToNamed);
              coveredMethods.add(tNamed + "#" + tMethod + ":" + tDesc);
            }
          }
        }
      }
    }
  }

  private static boolean isSyntheticStatic(ClassNode cn, String name, String desc) {
    if (cn == null || cn.methods == null) {
      return false;
    }
    int mask = Opcodes.ACC_SYNTHETIC | Opcodes.ACC_STATIC;
    for (MethodNode mn : cn.methods) {
      if (name.equals(mn.name) && desc.equals(mn.desc)) {
        return (mn.access & mask) == mask;
      }
    }
    return false;
  }

  private static boolean isOverridable(ClassNode cn, String obfName, String obfDesc) {
    if ("<init>".equals(obfName) || "<clinit>".equals(obfName)) {
      return false;
    }
    if (cn == null || cn.methods == null) {
      return true;
    }
    for (MethodNode mn : cn.methods) {
      if (obfName.equals(mn.name) && obfDesc.equals(mn.desc)) {
        return (mn.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) == 0;
      }
    }
    return true;
  }

  private static void markHierarchy(
      String obfCls, TinyMappings mappings, Map<String, ClassNode> clientJar,
      Set<String> coveredClasses) {
    String named = ModSurface125Index.mapOrSelf(mappings.clientToNamed, obfCls);
    if (!coveredClasses.add(named)) {
      return;
    }
    ClassNode node = clientJar.get(obfCls);
    if (node == null) {
      return;
    }
    if (node.superName != null && clientJar.containsKey(node.superName)) {
      markHierarchy(node.superName, mappings, clientJar, coveredClasses);
    }
    if (node.interfaces != null) {
      for (String iface : node.interfaces) {
        if (clientJar.containsKey(iface)) {
          markHierarchy(iface, mappings, clientJar, coveredClasses);
        }
      }
    }
  }

  private static void markSupers(
      String obfCls, String obfName, String obfDesc, String namedDesc,
      TinyMappings mappings, Map<String, ClassNode> clientJar,
      Set<String> seen, Set<String> coveredMethods) {
    ClassNode node = clientJar.get(obfCls);
    if (node == null) {
      return;
    }
    if (node.superName != null && clientJar.containsKey(node.superName)
        && seen.add(node.superName)) {
      markAncestor(node.superName, obfName, obfDesc, namedDesc,
          mappings, clientJar, seen, coveredMethods);
    }
    if (node.interfaces != null) {
      for (String iface : node.interfaces) {
        if (clientJar.containsKey(iface) && seen.add(iface)) {
          markAncestor(iface, obfName, obfDesc, namedDesc,
              mappings, clientJar, seen, coveredMethods);
        }
      }
    }
  }

  private static boolean hasOverridableMethod(ClassNode cn, String obfName, String obfDesc) {
    if (cn == null || cn.methods == null) {
      return false;
    }
    for (MethodNode mn : cn.methods) {
      if (obfName.equals(mn.name) && obfDesc.equals(mn.desc)) {
        return (mn.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) == 0;
      }
    }
    return false;
  }

  private static void markAncestor(
      String ancObf, String obfName, String obfDesc, String namedDesc,
      TinyMappings mappings, Map<String, ClassNode> clientJar,
      Set<String> seen, Set<String> coveredMethods) {
    if (hasOverridableMethod(clientJar.get(ancObf), obfName, obfDesc)) {
      String ancNamed = ModSurface125Index.mapOrSelf(mappings.clientToNamed, ancObf);
      String ancMethod = EraJarIndex.resolveMethodName(
          ancObf, obfName, obfDesc, clientJar, mappings.clientMethodToNamed);
      coveredMethods.add(ancNamed + "#" + ancMethod + ":" + namedDesc);
    }
    markSupers(ancObf, obfName, obfDesc, namedDesc, mappings, clientJar, seen, coveredMethods);
  }

  private static long instrCovered(String xml, boolean last) {
    String needle = "<counter type=\"INSTRUCTION\"";
    int at = last ? xml.lastIndexOf(needle) : xml.indexOf(needle);
    if (at < 0) {
      return 0L;
    }
    int close = xml.indexOf("/>", at);
    return Long.parseLong(attr(xml.substring(at, close), "covered"));
  }

  private static String attr(String xmlTag, String name) {
    String key = name + "=\"";
    int start = xmlTag.indexOf(key) + key.length();
    int end = xmlTag.indexOf('"', start);
    return xmlTag.substring(start, end).replace("&lt;", "<").replace("&gt;", ">");
  }
}
