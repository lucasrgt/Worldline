import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.FieldNode;
import jdk.internal.org.objectweb.asm.tree.LocalVariableNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.TypeInsnNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/**
 * Heuristic detector for nondeterministic iteration over unordered hash collections
 * ({@code HashMap}, {@code HashSet}, {@code IdentityHashMap}, {@code WeakHashMap}, and
 * {@code ConcurrentHashMap}). Uses field/local generic signatures when present to suppress
 * value-based JDK keys ({@code String} and boxed primitives) while flagging identity-hashed,
 * non-value-based, and type-erased keys.
 */
final class HashOrderCheck {
  private static final Set<String> ITER_METHODS = Set.of(
      "entrySet", "keySet", "values", "iterator", "forEach", "spliterator");
  private static final Set<String> IDENTITY_OR_WEAK = Set.of(
      "java/util/IdentityHashMap", "java/util/WeakHashMap");
  private static final Set<String> UNORDERED_HASH = Set.of(
      "java/util/HashMap", "java/util/HashSet", "java/util/ConcurrentHashMap",
      "java/util/concurrent/ConcurrentHashMap");
  private static final Set<String> ORDERED_COLLECTIONS = Set.of(
      "java/util/LinkedHashMap", "java/util/LinkedHashSet",
      "java/util/TreeMap", "java/util/TreeSet",
      "java/util/ArrayList", "java/util/LinkedList", "java/util/Vector",
      "java/util/EnumMap", "java/util/EnumSet");
  private static final Set<String> VALUE_KEYS = Set.of(
      "Ljava/lang/String;", "Ljava/lang/Integer;", "Ljava/lang/Long;",
      "Ljava/lang/Short;", "Ljava/lang/Byte;", "Ljava/lang/Character;",
      "Ljava/lang/Boolean;");

  private final Map<String, String> fieldSignatures = new HashMap<>();
  private final Map<String, String> fieldConcreteTypes = new HashMap<>();
  private final Set<String> classHashInstantiations = new HashSet<>();

  HashOrderCheck(ClassNode node) {
    if (node.fields != null) {
      for (FieldNode field : node.fields) {
        if (field.signature != null) {
          fieldSignatures.put(field.name, field.signature);
        }
      }
    }
    if (node.methods != null) {
      for (MethodNode method : node.methods) {
        indexFieldAssignments(node.name, method);
      }
    }
  }

  private void indexFieldAssignments(String owner, MethodNode method) {
    String lastNew = null;
    int sinceNew = 99;
    for (AbstractInsnNode insn = method.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (insn instanceof TypeInsnNode type && insn.getOpcode() == Opcodes.NEW) {
        lastNew = type.desc;
        sinceNew = 0;
        if (UNORDERED_HASH.contains(type.desc) || IDENTITY_OR_WEAK.contains(type.desc)) {
          classHashInstantiations.add(type.desc);
        }
      } else {
        sinceNew++;
        if (insn instanceof FieldInsnNode fi
            && (fi.getOpcode() == Opcodes.PUTFIELD || fi.getOpcode() == Opcodes.PUTSTATIC)
            && fi.owner.equals(owner) && lastNew != null && sinceNew <= 6) {
          fieldConcreteTypes.put(fi.name, lastNew);
        }
      }
    }
  }

  HashFinding check(MethodNode method, MethodInsnNode call) {
    if (!ITER_METHODS.contains(call.name)) {
      return null;
    }
    String owner = call.owner;
    if (IDENTITY_OR_WEAK.contains(owner)) {
      return new HashFinding("BLOCKING", owner + "#" + call.name + call.desc,
          "hash-iter:" + simple(owner) + ":identity-or-gc-order");
    }
    if (UNORDERED_HASH.contains(owner)) {
      return evaluateReceiver(method, call, owner);
    }
    if ("java/util/Map".equals(owner) || "java/util/Set".equals(owner)) {
      ReceiverInfo info = inspectReceiver(method, call);
      String concrete = info.concreteType();
      if (concrete != null) {
        if (ORDERED_COLLECTIONS.contains(concrete)) {
          return null;
        }
        if (IDENTITY_OR_WEAK.contains(concrete)) {
          return new HashFinding("BLOCKING", concrete + "#" + call.name + call.desc,
              "hash-iter:" + simple(concrete) + ":via-" + simple(owner));
        }
        if (UNORDERED_HASH.contains(concrete)) {
          return evaluateKey(concrete, call, info.signature());
        }
      }
      if (!classHashInstantiations.isEmpty()) {
        return evaluateKey(owner, call, info.signature());
      }
    }
    return null;
  }

  private HashFinding evaluateReceiver(MethodNode method, MethodInsnNode call, String owner) {
    ReceiverInfo info = inspectReceiver(method, call);
    return evaluateKey(owner, call, info.signature());
  }

  private HashFinding evaluateKey(String collection, MethodInsnNode call, String genericSig) {
    String keyType = extractKeyType(genericSig);
    if (keyType != null && VALUE_KEYS.contains(keyType)) {
      return null;
    }
    String keyNote = keyType == null ? "key=erased" : "key=" + keyType + "(non-value)";
    String target = collection + "#" + call.name + call.desc;
    return new HashFinding("NEEDS-REVIEW", target,
        "hash-iter:" + simple(collection) + ":" + keyNote);
  }

  private ReceiverInfo inspectReceiver(MethodNode method, MethodInsnNode call) {
    AbstractInsnNode prev = call.getPrevious();
    for (int step = 0; step < 3 && prev != null; step++, prev = prev.getPrevious()) {
      if (prev instanceof FieldInsnNode fi
          && (fi.getOpcode() == Opcodes.GETFIELD || fi.getOpcode() == Opcodes.GETSTATIC)) {
        return new ReceiverInfo(fieldConcreteTypes.get(fi.name), fieldSignatures.get(fi.name));
      }
      if (prev instanceof VarInsnNode vi && vi.getOpcode() == Opcodes.ALOAD) {
        return new ReceiverInfo(null, findLocalSignature(method, vi.var));
      }
    }
    return new ReceiverInfo(null, null);
  }

  private static String findLocalSignature(MethodNode method, int slot) {
    List<LocalVariableNode> locals = method.localVariables;
    if (locals == null) {
      return null;
    }
    for (LocalVariableNode local : locals) {
      if (local.index == slot && local.signature != null) {
        return local.signature;
      }
    }
    return null;
  }

  static String extractKeyType(String signature) {
    if (signature == null) {
      return null;
    }
    int lt = signature.indexOf('<');
    if (lt < 0 || lt + 1 >= signature.length()) {
      return null;
    }
    int start = lt + 1;
    char first = signature.charAt(start);
    if (first == '+' || first == '-') {
      start++;
    }
    if (start >= signature.length() || signature.charAt(start) != 'L') {
      return null;
    }
    int depth = 0;
    for (int i = start; i < signature.length(); i++) {
      char ch = signature.charAt(i);
      if (ch == '<') depth++;
      else if (ch == '>') depth--;
      else if (ch == ';' && depth == 0) {
        return signature.substring(start, i + 1);
      }
    }
    return null;
  }

  private static String simple(String internalName) {
    int idx = internalName.lastIndexOf('/');
    return idx >= 0 ? internalName.substring(idx + 1) : internalName;
  }

  private record ReceiverInfo(String concreteType, String signature) {
  }

  record HashFinding(String severity, String target, String detail) {
  }
}
