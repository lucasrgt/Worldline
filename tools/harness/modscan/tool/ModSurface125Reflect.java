import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldNode;
import jdk.internal.org.objectweb.asm.tree.IntInsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Extracts static reflection targets into official Minecraft 1.2.5 vanilla classes from mod
 * bytecode ({@code ModLoader}, {@code ReflectionHelper}, {@code ReflectionManager}, and
 * {@code Class.getDeclaredField}/{@code getField}/{@code getDeclaredMethod}/{@code getMethod}).
 */
final class ModSurface125Reflect {
  private ModSurface125Reflect() {
  }

  static List<String> extract(
      ClassNode modClass,
      MethodNode method,
      Map<String, ClassNode> vanillaJar,
      Map<String, String> classToNamed,
      Map<String, String> fieldToNamed,
      Map<String, String> methodToNamed) {
    List<String> hits = new ArrayList<String>();
    if (method.instructions == null) {
      return hits;
    }
    for (AbstractInsnNode insn = method.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (!(insn instanceof MethodInsnNode)) {
        continue;
      }
      MethodInsnNode mi = (MethodInsnNode) insn;
      if (isIndexFieldReflect(mi)) {
        String hit = resolveIndexedField(insn, vanillaJar, classToNamed, fieldToNamed);
        if (hit != null) {
          hits.add(hit);
        }
      } else if (isNamedFieldReflect(mi)) {
        String hit = resolveNamedField(insn, vanillaJar, classToNamed, fieldToNamed);
        if (hit != null) {
          hits.add(hit);
        }
      } else if (isReflectManagerMethod(mi, modClass.name)) {
        String hit = resolveReflectManagerMethod(
            insn, vanillaJar, classToNamed, methodToNamed);
        if (hit != null) {
          hits.add(hit);
        }
      }
    }
    return hits;
  }

  private static boolean isIndexFieldReflect(MethodInsnNode mi) {
    if ("ModLoader".equals(mi.owner)
        || "cpw/mods/fml/common/ReflectionHelper".equals(mi.owner)) {
      if ("getPrivateValue".equals(mi.name)
          && "(Ljava/lang/Class;Ljava/lang/Object;I)Ljava/lang/Object;".equals(mi.desc)) {
        return true;
      }
      if ("setPrivateValue".equals(mi.name)
          && "(Ljava/lang/Class;Ljava/lang/Object;ILjava/lang/Object;)V".equals(mi.desc)) {
        return true;
      }
    }
    if (mi.owner.endsWith("/ReflectionManager") || "ReflectionManager".equals(mi.owner)) {
      if ("getField".equals(mi.name) && mi.desc.endsWith("I)Ljava/lang/Object;")) {
        return true;
      }
      if ("setField".equals(mi.name) && mi.desc.contains(";I")) {
        return true;
      }
    }
    return false;
  }

  private static boolean isNamedFieldReflect(MethodInsnNode mi) {
    if ("java/lang/Class".equals(mi.owner)
        && ("getDeclaredField".equals(mi.name) || "getField".equals(mi.name))
        && "(Ljava/lang/String;)Ljava/lang/reflect/Field;".equals(mi.desc)) {
      return true;
    }
    if (("ModLoader".equals(mi.owner)
        || "cpw/mods/fml/common/ReflectionHelper".equals(mi.owner))
        && ("getPrivateValue".equals(mi.name) || "setPrivateValue".equals(mi.name))
        && mi.desc.contains("Ljava/lang/String;")) {
      return true;
    }
    return false;
  }

  private static boolean isReflectManagerMethod(MethodInsnNode mi, String callerClass) {
    return (mi.owner.endsWith("/ReflectionManager") || "ReflectionManager".equals(mi.owner))
        && !mi.owner.equals(callerClass)
        && "callMethod".equals(mi.name);
  }

  private static String resolveIndexedField(
      AbstractInsnNode call,
      Map<String, ClassNode> vanillaJar,
      Map<String, String> classToNamed,
      Map<String, String> fieldToNamed) {
    List<String> types = new ArrayList<String>();
    Integer fieldIdx = null;
    AbstractInsnNode p = call.getPrevious();
    for (int step = 0; step < 12 && p != null; step++, p = p.getPrevious()) {
      if (p instanceof LdcInsnNode) {
        Object cst = ((LdcInsnNode) p).cst;
        if (cst instanceof Type) {
          types.add(((Type) cst).getInternalName());
        }
      } else if (fieldIdx == null) {
        Integer iv = constInt(p);
        if (iv != null && iv.intValue() >= 0) {
          fieldIdx = iv;
        }
      }
    }
    if (fieldIdx == null) {
      return null;
    }
    String targetObf = firstVanillaType(types, vanillaJar);
    if (targetObf == null) {
      return null;
    }
    ClassNode cn = vanillaJar.get(targetObf);
    if (cn == null || cn.fields == null || fieldIdx.intValue() >= cn.fields.size()) {
      return null;
    }
    FieldNode fn = cn.fields.get(fieldIdx.intValue());
    String namedCls = ModSurface125Index.mapOrSelf(classToNamed, targetObf);
    String namedField = ModSurface125Index.mapOrSelf(
        fieldToNamed, targetObf + "#" + fn.name + ":" + fn.desc, fn.name);
    String namedDesc = TinyMappings.remapDescriptor(fn.desc, classToNamed);
    return namedCls + "#" + namedField + ":" + namedDesc;
  }

  private static String resolveNamedField(
      AbstractInsnNode call,
      Map<String, ClassNode> vanillaJar,
      Map<String, String> classToNamed,
      Map<String, String> fieldToNamed) {
    String fieldName = null;
    String targetObf = null;
    AbstractInsnNode p = call.getPrevious();
    for (int step = 0; step < 8 && p != null; step++, p = p.getPrevious()) {
      if (p instanceof LdcInsnNode) {
        Object cst = ((LdcInsnNode) p).cst;
        if (cst instanceof String && fieldName == null) {
          fieldName = (String) cst;
        } else if (cst instanceof Type && targetObf == null) {
          String internal = ((Type) cst).getInternalName();
          if (vanillaJar.containsKey(internal)) {
            targetObf = internal;
          }
        }
      }
    }
    if (targetObf == null || fieldName == null) {
      return null;
    }
    ClassNode cn = vanillaJar.get(targetObf);
    if (cn == null || cn.fields == null) {
      return null;
    }
    String namedCls = ModSurface125Index.mapOrSelf(classToNamed, targetObf);
    for (FieldNode fn : cn.fields) {
      String mapped = ModSurface125Index.mapOrSelf(
          fieldToNamed, targetObf + "#" + fn.name + ":" + fn.desc, fn.name);
      if (fieldName.equals(fn.name) || fieldName.equals(mapped)) {
        String namedDesc = TinyMappings.remapDescriptor(fn.desc, classToNamed);
        return namedCls + "#" + mapped + ":" + namedDesc;
      }
    }
    return null;
  }

  private static String resolveReflectManagerMethod(
      AbstractInsnNode call,
      Map<String, ClassNode> vanillaJar,
      Map<String, String> classToNamed,
      Map<String, String> methodToNamed) {
    List<String> names = new ArrayList<String>();
    String targetObf = null;
    AbstractInsnNode p = call.getPrevious();
    for (int step = 0; step < 24 && p != null; step++, p = p.getPrevious()) {
      if (p instanceof LdcInsnNode) {
        Object cst = ((LdcInsnNode) p).cst;
        if (cst instanceof String) {
          names.add((String) cst);
        } else if (cst instanceof Type && targetObf == null) {
          String internal = ((Type) cst).getInternalName();
          if (vanillaJar.containsKey(internal)) {
            targetObf = internal;
          }
        }
      }
    }
    if (targetObf == null || names.isEmpty()) {
      return null;
    }
    ClassNode cn = vanillaJar.get(targetObf);
    if (cn == null || cn.methods == null) {
      return null;
    }
    String namedCls = ModSurface125Index.mapOrSelf(classToNamed, targetObf);
    for (MethodNode mn : cn.methods) {
      String mapped = EraJarIndex.resolveMethodName(
          targetObf, mn.name, mn.desc, vanillaJar, methodToNamed);
      if (names.contains(mn.name) || names.contains(mapped)) {
        String namedDesc = TinyMappings.remapDescriptor(mn.desc, classToNamed);
        return namedCls + "#" + mapped + ":" + namedDesc;
      }
    }
    return null;
  }

  private static String firstVanillaType(List<String> reversedTypes, Map<String, ClassNode> jar) {
    for (int i = reversedTypes.size() - 1; i >= 0; i--) {
      String candidate = reversedTypes.get(i);
      if (jar.containsKey(candidate)) {
        return candidate;
      }
    }
    return null;
  }

  private static Integer constInt(AbstractInsnNode insn) {
    int op = insn.getOpcode();
    if (op >= Opcodes.ICONST_M1 && op <= Opcodes.ICONST_5) {
      return Integer.valueOf(op - Opcodes.ICONST_0);
    }
    if (insn instanceof IntInsnNode && (op == Opcodes.BIPUSH || op == Opcodes.SIPUSH)) {
      return Integer.valueOf(((IntInsnNode) insn).operand);
    }
    if (insn instanceof LdcInsnNode && ((LdcInsnNode) insn).cst instanceof Integer) {
      return (Integer) ((LdcInsnNode) insn).cst;
    }
    return null;
  }
}
