import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

/**
 * Tree-bin probe for 1.2.5 World.scheduledTickSet, a plain HashSet of NextTickListEntry. The agent
 * routes every add to that field through {@link #add}, which performs the same add on the same set
 * and then inspects the bin that took the entry. A bin becomes a tree only inside such an add, so
 * this sees every treeification. While no bin is a tree, iteration order follows the computed
 * hashCode alone; in a tree bin equal hashes fall back to System.identityHashCode. At exit it
 * prints {@code LOCKSTEP_TICKSET adds=N treeified=T maxbin=M} to the twin log, never the trace:
 * T counts the adds that landed in a tree bin and M is the longest bin any add landed in.
 */
public final class LockstepTickProbe {
  private static final Field MAP = field(HashSet.class, "map");
  private static final Field TABLE = field(HashMap.class, "table");
  private static final Field NEXT = field(node(), "next");
  private static long adds, treeified;
  private static int maxBin;

  static {
    Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println(
        "LOCKSTEP_TICKSET adds=" + adds + " treeified=" + treeified + " maxbin=" + maxBin)));
  }

  private LockstepTickProbe() {
  }

  public static boolean add(Set<Object> set, Object entry) {
    boolean added = set.add(entry);
    if (added && set.getClass() == HashSet.class)
      inspect((HashSet<?>) set, entry);
    return added;
  }

  private static void inspect(HashSet<?> set, Object entry) {
    try {
      Object[] table = (Object[]) TABLE.get(MAP.get(set));
      int hash = entry.hashCode();
      Object node = table[(table.length - 1) & (hash ^ hash >>> 16)];
      adds++;
      if (node.getClass().getName().equals("java.util.HashMap$TreeNode"))
        treeified++;
      int length = 0;
      for (Object at = node; at != null; at = NEXT.get(at))
        length++;
      maxBin = Math.max(maxBin, length);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("scheduledTickSet probe failed", error);
    }
  }

  private static Class<?> node() {
    try {
      return Class.forName("java.util.HashMap$Node");
    } catch (ClassNotFoundException error) {
      throw new IllegalStateException("java.util.HashMap$Node is missing", error);
    }
  }

  private static Field field(Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field;
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("scheduledTickSet probe needs java.util opened", error);
    }
  }
}
