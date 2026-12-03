import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Nondeterminism hazard scanner for client loader and mod bytecode: wall clocks, threads,
 * identity hashing, hash-ordered iteration and non-Random generators.
 */
final class ClientstepHazards {
  private static final Set<String> HASHED = Collections.unmodifiableSet(new HashSet<String>(
      Arrays.asList("java/util/HashMap", "java/util/HashSet", "java/util/IdentityHashMap",
          "java/util/WeakHashMap", "java/util/Hashtable", "java/util/Map", "java/util/Set",
          "java/util/concurrent/ConcurrentHashMap")));
  private static final Set<String> ITERATION = Collections.unmodifiableSet(new HashSet<String>(
      Arrays.asList("entrySet", "keySet", "values", "iterator", "forEach", "spliterator",
          "stream", "elements", "keys")));

  private ClientstepHazards() {
  }

  static Set<String> scan(ClassNode node) {
    Set<String> found = new TreeSet<String>();
    if ("java/lang/Thread".equals(node.superName))
      found.add(node.name + "#<class> thread:java/lang/Thread.extends");
    for (int i = 0; i < node.methods.size(); i++) {
      MethodNode method = node.methods.get(i);
      for (AbstractInsnNode insn = method.instructions.getFirst();
          insn != null; insn = insn.getNext()) {
        if (!(insn instanceof MethodInsnNode))
          continue;
        MethodInsnNode call = (MethodInsnNode) insn;
        String kind = kind(call);
        if (kind != null)
          found.add(node.name + "#" + stable(method.name) + method.desc + " " + kind + ":"
              + call.owner + "." + call.name);
      }
    }
    return found;
  }

  static String stable(String method) {
    return method.matches("md[0-9a-f]{6}\\$.*") ? "md*" + method.substring(8) : method;
  }

  private static String kind(MethodInsnNode call) {
    String owner = call.owner, name = call.name;
    if (owner.equals("java/lang/System")) {
      if (name.equals("currentTimeMillis") || name.equals("nanoTime"))
        return "clock";
      return name.equals("identityHashCode") ? "identity-hash" : null;
    }
    if (owner.equals("java/util/Date") && name.equals("<init>") && call.desc.equals("()V")
        || owner.equals("java/util/Calendar") && name.startsWith("getInstance")
        || owner.equals("java/util/GregorianCalendar") && name.equals("<init>")
        || owner.startsWith("java/time/") && (name.equals("now") || name.startsWith("system")))
      return "clock";
    if (owner.equals("java/lang/Thread") && (name.equals("<init>") || name.equals("start"))
        || owner.equals("java/util/Timer") && name.equals("<init>")
        || owner.equals("java/util/concurrent/Executors")
        || owner.equals("java/util/concurrent/ForkJoinPool")
        || owner.equals("java/util/concurrent/CompletableFuture") && name.endsWith("Async")
        || name.equals("parallelStream")
        || name.equals("parallel") && owner.startsWith("java/util/stream/"))
      return "thread";
    if (owner.equals("java/util/concurrent/ThreadLocalRandom")
        || owner.equals("java/security/SecureRandom")
        || owner.equals("java/util/SplittableRandom")
            && name.equals("<init>") && call.desc.equals("()V"))
      return "random";
    if (owner.equals("java/lang/Object") && name.equals("hashCode"))
      return "identity-hash";
    if (HASHED.contains(owner) && ITERATION.contains(name))
      return "hash-iteration";
    return null;
  }
}
