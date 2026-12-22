import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Answers that depend on one JAR's class map only. Each thread analyses one JAR at a time, so each
 * keeps the answers for the map it last asked about; another map starts empty.
 */
final class UnreachableMemo {
    private static final ThreadLocal<UnreachableMemo> CURRENT = new ThreadLocal<>();

    private final Map<String, UnreachableClassFile.Cls> classes;
    private final Map<String, Set<String>> ancestors = new HashMap<>();
    final Map<String, Boolean> checkedExceptions = new HashMap<>();
    private Set<String> shadowedCallers;

    private UnreachableMemo(Map<String, UnreachableClassFile.Cls> classes) {
        this.classes = classes;
    }

    static UnreachableMemo of(Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableMemo memo = CURRENT.get();
        if (memo == null || memo.classes != classes) {
            memo = new UnreachableMemo(classes);
            CURRENT.set(memo);
        }
        return memo;
    }

    /** The class itself and every superclass and interface above it, with the external ones it names. */
    Set<String> ancestors(String name) {
        Set<String> known = ancestors.get(name);
        if (known != null) return known;
        Set<String> seen = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.add(name);
        while (!queue.isEmpty()) {
            String current = queue.poll();
            if (!seen.add(current)) continue;
            UnreachableClassFile.Cls type = classes.get(current);
            if (type == null) continue;
            if (type.superName() != null) queue.add(type.superName());
            queue.addAll(type.interfaces());
        }
        ancestors.put(name, seen);
        return seen;
    }

    Set<String> shadowedCallers(Supplier<Set<String>> compute) {
        if (shadowedCallers == null) shadowedCallers = compute.get();
        return shadowedCallers;
    }
}
