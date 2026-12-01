import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Loads official 1.2.5 client JaCoCo XML coverage into named class/method sets, propagating
 * execution to declared supertypes and across synthetic {@code ACC_BRIDGE} delegators.
 */
final class ModSurface125Jacoco {
  private ModSurface125Jacoco() {
  }

  static void load(
      Path xmlPath,
      TinyMappings mappings,
      Map<String, ClassNode> clientJar,
      Set<String> coveredClasses,
      Set<String> coveredMethods) throws IOException {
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
      String namedCls = mappings.clientToNamed.get(obfCls);
      if (namedCls == null) {
        namedCls = obfCls;
      }
      if (instrCovered(body, true) > 0) {
        markHierarchy(obfCls, mappings, clientJar, coveredClasses);
      }
      int mpos = openEnd - pos + 1;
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
        if (instrCovered(mbody, false) > 0) {
          String mHeader = mbody.substring(0, mOpenEnd - mpos + 1);
          String obfName = attr(mHeader, "name");
          String obfDesc = attr(mHeader, "desc");
          String namedMethod = EraJarIndex.resolveMethodName(
              obfCls, obfName, obfDesc, clientJar, mappings.clientMethodToNamed);
          String namedDesc = TinyMappings.remapDescriptor(obfDesc, mappings.clientToNamed);
          markMethodHierarchy(obfCls, namedCls, namedMethod, namedDesc,
              mappings, clientJar, coveredMethods);
        }
        mpos = mend + 9;
      }
      pos = end + 8;
    }
    propagateBridgeMethods(mappings, clientJar, coveredClasses, coveredMethods);
  }

  private static void propagateBridgeMethods(
      TinyMappings mappings,
      Map<String, ClassNode> clientJar,
      Set<String> coveredClasses,
      Set<String> coveredMethods) {
    for (ClassNode node : clientJar.values()) {
      String namedCls = mappings.clientToNamed.get(node.name);
      if (namedCls == null) {
        namedCls = node.name;
      }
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
          String tNamed = mappings.clientToNamed.get(mi.owner);
          String tMethod = EraJarIndex.resolveMethodName(
              mi.owner, mi.name, mi.desc, clientJar, mappings.clientMethodToNamed);
          String tKey = (tNamed != null ? tNamed : mi.owner) + "#" + tMethod + ":"
              + TinyMappings.remapDescriptor(mi.desc, mappings.clientToNamed);
          if (coveredMethods.contains(tKey)) {
            String bMethod = EraJarIndex.resolveMethodName(
                node.name, mn.name, mn.desc, clientJar, mappings.clientMethodToNamed);
            String bDesc = TinyMappings.remapDescriptor(mn.desc, mappings.clientToNamed);
            markMethodHierarchy(node.name, namedCls, bMethod, bDesc,
                mappings, clientJar, coveredMethods);
            break;
          }
        }
      }
    }
  }

  private static void markHierarchy(
      String obfCls, TinyMappings mappings, Map<String, ClassNode> clientJar,
      Set<String> coveredClasses) {
    String named = mappings.clientToNamed.get(obfCls);
    coveredClasses.add(named != null ? named : obfCls);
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

  private static void markMethodHierarchy(
      String obfCls, String namedCls, String namedMethod, String namedDesc,
      TinyMappings mappings, Map<String, ClassNode> clientJar, Set<String> coveredMethods) {
    coveredMethods.add(namedCls + "#" + namedMethod + ":" + namedDesc);
    if ("<init>".equals(namedMethod) || "<clinit>".equals(namedMethod)) {
      return;
    }
    ClassNode node = clientJar.get(obfCls);
    if (node == null) {
      return;
    }
    if (node.superName != null && clientJar.containsKey(node.superName)) {
      String superNamed = mappings.clientToNamed.get(node.superName);
      markMethodHierarchy(node.superName, superNamed != null ? superNamed : node.superName,
          namedMethod, namedDesc, mappings, clientJar, coveredMethods);
    }
    if (node.interfaces != null) {
      for (String iface : node.interfaces) {
        if (clientJar.containsKey(iface)) {
          String ifaceNamed = mappings.clientToNamed.get(iface);
          markMethodHierarchy(iface, ifaceNamed != null ? ifaceNamed : iface,
              namedMethod, namedDesc, mappings, clientJar, coveredMethods);
        }
      }
    }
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
