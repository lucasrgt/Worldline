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
 * Nondeterminism hazards in a loader or mod class, in the categories of docs/reference/mod-scan.md that the
 * lockstep does not neutralize itself: wall clock, threads, identity hashing and hash-ordered
 * iteration, ThreadLocalRandom, SecureRandom and SplittableRandom. {@code new Random()} and
 * {@code Math.random()} are not hazards: the rewriter and the math seed neutralize them.
 * Each hazard is {@code CLASS#METHODDESC KIND:OWNER.NAME}; a run refuses a class with any hazard
 * its variant PIN does not list.
 */
final class LockstepHazards {
  private static final Set<String> HASHED = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
      "java/util/HashMap", "java/util/HashSet", "java/util/IdentityHashMap", "java/util/WeakHashMap",
      "java/util/Hashtable", "java/util/Map", "java/util/Set", "java/util/concurrent/ConcurrentHashMap")));
  private static final Set<String> ITERATION = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
      "entrySet", "keySet", "values", "iterator", "forEach", "spliterator", "stream", "elements", "keys")));

  private LockstepHazards() {
  }

  static Set<String> scan(ClassNode node) {
    Set<String> found = new TreeSet<>();
    if ("java/lang/Thread".equals(node.superName))
      found.add(node.name + "#<class> thread:java/lang/Thread.extends");
    for (MethodNode method : node.methods)
      for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
        if (!(insn instanceof MethodInsnNode))
          continue;
        MethodInsnNode call = (MethodInsnNode) insn;
        String kind = kind(call);
        if (kind != null)
          found.add(node.name + "#" + stable(method.name) + method.desc + " " + kind + ":" + call.owner + "."
              + call.name);
      }
    return found;
  }

  /**
   * Mixin names a lambda it merges into a target class {@code md<6 hex>$<mixin name>}, with hex
   * digits that change from one process to the next; a hazard names it {@code md*$<mixin name>}.
   */
  static String stable(String method) {
    return method.matches("md[0-9a-f]{6}\\$.*") ? "md*" + method.substring(8) : method;
  }

  private static String kind(MethodInsnNode call) {
    String owner = call.owner, name = call.name;
    if (owner.equals("java/lang/System"))
      return name.equals("currentTimeMillis") || name.equals("nanoTime") ? "clock"
          : name.equals("identityHashCode") ? "identity-hash" : null;
    if (owner.equals("java/util/Date") && name.equals("<init>") && call.desc.equals("()V")
        || owner.equals("java/util/Calendar") && name.startsWith("getInstance")
        || owner.equals("java/util/GregorianCalendar") && name.equals("<init>")
        || owner.startsWith("java/time/") && (name.equals("now") || name.startsWith("system")))
      return "clock";
    if (owner.equals("java/lang/Thread") && (name.equals("<init>") || name.equals("start"))
        || owner.equals("java/util/Timer") && name.equals("<init>")
        || owner.equals("java/util/concurrent/Executors") || owner.equals("java/util/concurrent/ForkJoinPool")
        || owner.equals("java/util/concurrent/CompletableFuture") && name.endsWith("Async")
        || name.equals("parallelStream") || name.equals("parallel") && owner.startsWith("java/util/stream/"))
      return "thread";
    if (owner.equals("java/util/concurrent/ThreadLocalRandom") || owner.equals("java/security/SecureRandom")
        || owner.equals("java/util/SplittableRandom") && name.equals("<init>") && call.desc.equals("()V"))
      return "random";
    if (owner.equals("java/lang/Object") && name.equals("hashCode"))
      return "identity-hash";
    if (HASHED.contains(owner) && ITERATION.contains(name))
      return "hash-iteration";
    return null;
  }
}
