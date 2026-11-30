import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.AnnotationNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.FieldNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/** Extracts Sponge {@code @Mixin} targets and ModLoader {@code @MLProp} default ID claims. */
final class AnnotationExtractor {
  private static final String MIXIN_DESC = "Lorg/spongepowered/asm/mixin/Mixin;";
  private static final String MLPROP_DESC = "LMLProp;";

  private AnnotationExtractor() {
  }

  static boolean isMixin(ClassNode node) {
    return hasAnnotation(node.invisibleAnnotations, MIXIN_DESC)
        || hasAnnotation(node.visibleAnnotations, MIXIN_DESC);
  }

  static void extractMixinTargets(ClassNode node, Set<String> targets) {
    collectMixinTargets(node.invisibleAnnotations, targets);
    collectMixinTargets(node.visibleAnnotations, targets);
  }

  private static void collectMixinTargets(List<AnnotationNode> anns, Set<String> targets) {
    if (anns == null) return;
    for (AnnotationNode ann : anns) {
      if (!MIXIN_DESC.equals(ann.desc) || ann.values == null) continue;
      for (int i = 0; i + 1 < ann.values.size(); i += 2) {
        String key = ann.values.get(i).toString();
        Object val = ann.values.get(i + 1);
        if (("value".equals(key) || "targets".equals(key)) && val instanceof List<?> list) {
          for (Object elem : list) {
            if (elem instanceof Type type) targets.add(type.getInternalName());
            else if (elem instanceof String str) targets.add(str.replace('.', '/'));
          }
        }
      }
    }
  }

  static void extractMlProps(
      ScanModels.ArchiveUnit unit,
      String ownerMod,
      ClassNode node,
      List<ScanModels.IdClaim> claims) {
    if (node.fields == null) return;
    Map<String, String> mlFields = new HashMap<>();
    for (FieldNode field : node.fields) {
      if (hasAnnotation(field.visibleAnnotations, MLPROP_DESC)
          || hasAnnotation(field.invisibleAnnotations, MLPROP_DESC)) {
        mlFields.put(field.name, field.desc);
        if (field.value instanceof Integer val) {
          addMlClaim(unit, ownerMod, field.name, val, claims);
        }
      }
    }
    if (mlFields.isEmpty() || node.methods == null) return;
    for (MethodNode method : node.methods) {
      if (!"<clinit>".equals(method.name) || method.instructions == null) continue;
      Integer lastInt = null;
      for (AbstractInsnNode insn = method.instructions.getFirst();
          insn != null; insn = insn.getNext()) {
        Integer iv = BytecodeCallExtractor.constInt(insn);
        if (iv != null) {
          lastInt = iv;
        } else if (insn instanceof FieldInsnNode fi && insn.getOpcode() == Opcodes.PUTSTATIC
            && fi.owner.equals(node.name) && mlFields.containsKey(fi.name) && lastInt != null) {
          addMlClaim(unit, ownerMod, fi.name, lastInt, claims);
          lastInt = null;
        }
      }
    }
  }

  private static void addMlClaim(
      ScanModels.ArchiveUnit unit, String ownerMod, String fieldName, int value,
      List<ScanModels.IdClaim> claims) {
    String kind = ConfigParser.inferIdKind(fieldName, "", value);
    if (kind != null) {
      claims.add(new ScanModels.IdClaim(unit.archiveId(), unit.displayName(), ownerMod,
          kind, fieldName, Integer.toString(value), "mlprop"));
    }
  }

  private static boolean hasAnnotation(List<AnnotationNode> list, String desc) {
    if (list == null) return false;
    for (AnnotationNode ann : list) if (desc.equals(ann.desc)) return true;
    return false;
  }
}
