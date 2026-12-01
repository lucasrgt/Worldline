import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Class-hierarchy queries, member resolution, and external/JDK override checks over decoded
 * official JAR bytecode.
 */
final class UnreachableHierarchy {
    private static final Map<String, Boolean> EXT_CACHE = new HashMap<>();

    private UnreachableHierarchy() { }

    static String resolveField(String owner, String name, String desc,
            Map<String, UnreachableClassFile.Cls> classes) {
        String cur = owner;
        Set<String> seen = new HashSet<>();
        while (cur != null && seen.add(cur)) {
            UnreachableClassFile.Cls c = classes.get(cur);
            if (c == null) return null;
            for (UnreachableClassFile.Fld f : c.fields()) {
                if (f.name().equals(name) && f.desc().equals(desc)) return cur + "#" + name + ":" + desc;
            }
            cur = c.superName();
        }
        return null;
    }

    static String resolveMethod(String owner, String sig, Map<String, UnreachableClassFile.Cls> classes) {
        String cur = owner;
        Set<String> seen = new HashSet<>();
        while (cur != null && seen.add(cur)) {
            UnreachableClassFile.Cls c = classes.get(cur);
            if (c == null) return null;
            if (c.bySig().containsKey(sig)) return cur + "#" + sig;
            cur = c.superName();
        }
        return null;
    }

    static boolean isSubtype(String sub, String sup, Map<String, UnreachableClassFile.Cls> classes) {
        if (sub.equals(sup)) return true;
        Deque<String> q = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        q.add(sub);
        while (!q.isEmpty()) {
            String cur = q.poll();
            if (!seen.add(cur)) continue;
            if (cur.equals(sup)) return true;
            UnreachableClassFile.Cls c = classes.get(cur);
            if (c != null) {
                if (c.superName() != null) q.add(c.superName());
                q.addAll(c.interfaces());
            }
        }
        return false;
    }

    static boolean hasInstantiatedSubtype(String cls, Set<String> instantiated,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (String ic : instantiated) if (isSubtype(ic, cls, classes)) return true;
        return false;
    }

    static boolean isOverriddenAway(UnreachableClassFile.Cls c, UnreachableClassFile.Mth m,
            Set<String> instantiated, Map<String, UnreachableClassFile.Cls> classes) {
        if ((m.access() & UnreachableClassFile.ACC_STATIC) != 0
                || "<init>".equals(m.name()) || "<clinit>".equals(m.name())) return false;
        if (instantiated.contains(c.name())) return false;
        String sig = m.sig();
        boolean hasSub = false;
        for (String ic : instantiated) {
            if (isSubtype(ic, c.name(), classes)) {
                hasSub = true;
                if ((c.name() + "#" + sig).equals(resolveMethod(ic, sig, classes))) return false;
            }
        }
        return hasSub;
    }

    static boolean isExternalOverride(String clsName, String mName, String mDesc,
            Map<String, UnreachableClassFile.Cls> classes) {
        Deque<String> q = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        UnreachableClassFile.Cls start = classes.get(clsName);
        if (start == null) return false;
        if (start.superName() != null) q.add(start.superName());
        q.addAll(start.interfaces());
        while (!q.isEmpty()) {
            String cur = q.poll();
            if (!seen.add(cur)) continue;
            UnreachableClassFile.Cls c = classes.get(cur);
            if (c != null) {
                if (c.superName() != null) q.add(c.superName());
                q.addAll(c.interfaces());
            } else if (EXT_CACHE.computeIfAbsent(cur + "#" + mName + mDesc,
                    k -> externalHasMethod(cur, mName, mDesc))) return true;
        }
        return false;
    }

    static Integer intConstOf(UnreachableClassFile.Insn ins) {
        if (ins.op() >= 2 && ins.op() <= 8) return ins.op() - 3;
        if (ins.op() == 16 || ins.op() == 17) return ins.intVal();
        if ((ins.op() == 18 || ins.op() == 19) && ins.intLdc()) return ins.intVal();
        return null;
    }

    static Double doubleConstOf(UnreachableClassFile.Insn ins) {
        if (ins.op() == 14) return 0.0;
        if (ins.op() == 15) return 1.0;
        if (ins.op() == 20 && ins.dblLdc()) return ins.dblVal();
        return null;
    }

    static Integer intLoadSlot(UnreachableClassFile.Insn ins) {
        if (ins.op() == 21) return ins.intVal();
        if (ins.op() >= 26 && ins.op() <= 29) return ins.op() - 26;
        return null;
    }

    static Integer intStoreSlot(UnreachableClassFile.Insn ins) {
        if (ins.op() == 54) return ins.intVal();
        if (ins.op() >= 59 && ins.op() <= 62) return ins.op() - 59;
        return null;
    }

    static Integer doubleLoadSlot(UnreachableClassFile.Insn ins) {
        if (ins.op() == 24) return ins.intVal();
        if (ins.op() >= 38 && ins.op() <= 41) return ins.op() - 38;
        return null;
    }

    static Integer doubleStoreSlot(UnreachableClassFile.Insn ins) {
        if (ins.op() == 57) return ins.intVal();
        if (ins.op() >= 71 && ins.op() <= 74) return ins.op() - 71;
        return null;
    }

    static int countArgs(String desc) {
        int n = 0;
        for (int i = 1; desc.charAt(i) != ')'; i++) {
            char ch = desc.charAt(i);
            if (ch == 'L') i = desc.indexOf(';', i);
            else if (ch == '[') continue;
            n++;
        }
        return n;
    }

    static Set<Integer> allBranchTargets(UnreachableClassFile.Mth m) {
        Set<Integer> t = new HashSet<>();
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (ins.branchTargets() != null) for (int pc : ins.branchTargets()) t.add(pc);
        }
        for (UnreachableClassFile.ExEntry ex : m.handlers()) t.add(ex.handlerPc());
        return t;
    }

    private static boolean externalHasMethod(String internalName, String mName, String mDesc) {
        try {
            Class<?> cl = Class.forName(internalName.replace('/', '.'), false,
                    UnreachableHierarchy.class.getClassLoader());
            return classDeclaresMethod(cl, mName, mDesc);
        } catch (Throwable unavailable) {
            return true;
        }
    }

    private static boolean classDeclaresMethod(Class<?> cl, String mName, String mDesc) {
        for (Method m : cl.getDeclaredMethods()) {
            if (m.getName().equals(mName) && methodDesc(m).equals(mDesc)) return true;
        }
        if (cl.getSuperclass() != null && classDeclaresMethod(cl.getSuperclass(), mName, mDesc)) return true;
        for (Class<?> iface : cl.getInterfaces()) {
            if (classDeclaresMethod(iface, mName, mDesc)) return true;
        }
        return false;
    }

    private static String methodDesc(Method m) {
        StringBuilder sb = new StringBuilder("(");
        for (Class<?> p : m.getParameterTypes()) sb.append(typeDesc(p));
        return sb.append(')').append(typeDesc(m.getReturnType())).toString();
    }

    private static String typeDesc(Class<?> c) {
        if (c == void.class) return "V"; if (c == boolean.class) return "Z";
        if (c == byte.class) return "B"; if (c == char.class) return "C";
        if (c == short.class) return "S"; if (c == int.class) return "I";
        if (c == long.class) return "J"; if (c == float.class) return "F";
        if (c == double.class) return "D";
        return c.isArray() ? c.getName().replace('.', '/') : "L" + c.getName().replace('.', '/') + ";";
    }
}
