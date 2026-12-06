import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR static-initializer object-type/ID resolver, {@code byte} field value-set
 * analyzer, and exact instance-field dynamic-type resolver over official bytecode.
 */
final class UnreachableStaticIds {
    private UnreachableStaticIds() { }

    static Map<String, String> resolveStaticFieldTypes(
            Map<String, UnreachableClassFile.Cls> classes) {
        Map<String, String> types = new HashMap<>();
        scanClinitStatics(classes, types, new HashMap<>());
        return types;
    }

    static Map<String, Integer> resolveStaticFieldIds(
            Map<String, UnreachableClassFile.Cls> classes) {
        Map<String, String> types = new HashMap<>();
        Map<String, Integer> rawIds = new HashMap<>();
        scanClinitStatics(classes, types, rawIds);
        Map<String, String> baseToIdField = findCtorArg0IdFields(classes);
        Map<String, Integer> resolved = new HashMap<>();
        for (Map.Entry<String, Integer> e : rawIds.entrySet()) {
            String sfk = e.getKey();
            String cls = types.get(sfk);
            String idField = cls != null ? findInheritedIdField(cls, baseToIdField, classes) : null;
            if (idField != null) resolved.put(sfk + "->" + idField, e.getValue());
        }
        return resolved;
    }

    static Map<String, Set<Integer>> resolveByteFieldValues(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, Integer> staticIds) {
        Map<String, Set<Integer>> vals = new HashMap<>();
        Set<String> unknown = new HashSet<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 181 || !"B".equals(ins.desc())) continue;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), "B", classes);
                if (fk == null) continue;
                Integer v = matchByteConstBefore(insns, i, classes, staticIds);
                if (v != null) {
                    vals.computeIfAbsent(fk, k -> new HashSet<>()).add((int) (byte) v.intValue());
                } else {
                    unknown.add(fk);
                }
            }
        }
        vals.keySet().removeAll(unknown);
        return vals;
    }

    static Map<String, String> findExactFieldTypes(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, Set<String>> types = new HashMap<>();
        Set<String> bad = new HashSet<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181
                        || !insns.get(i).desc().startsWith("L")) continue;
                String fk = UnreachableHierarchy.resolveField(insns.get(i).owner(),
                        insns.get(i).name(), insns.get(i).desc(), classes);
                if (fk == null) continue;
                String newCls = matchNewInitBeforePutfield(insns, i);
                if (newCls != null) {
                    types.computeIfAbsent(fk, k -> new HashSet<>()).add(newCls);
                } else {
                    bad.add(fk);
                }
            }
        }
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, Set<String>> e : types.entrySet()) {
            if (!bad.contains(e.getKey()) && e.getValue().size() == 1) {
                out.put(e.getKey(), e.getValue().iterator().next());
            }
        }
        return out;
    }

    private static String matchNewInitBeforePutfield(List<UnreachableClassFile.Insn> insns, int putIdx) {
        if (putIdx < 3) return null;
        UnreachableClassFile.Insn initCall = insns.get(putIdx - 1);
        if (initCall.op() != 183 || !"<init>".equals(initCall.name())) return null;
        String owner = initCall.owner();
        for (int k = putIdx - 2; k >= Math.max(1, putIdx - 10); k--) {
            int op = insns.get(k).op();
            if (op == 89 && insns.get(k - 1).op() == 187 && owner.equals(insns.get(k - 1).owner())) {
                return owner;
            }
            if ((op >= 153 && op <= 177) || (op >= 179 && op <= 187) || op == 191 || op == 198 || op == 199) {
                return null;
            }
        }
        return null;
    }

    static Integer resolveStaticIdLoad(List<UnreachableClassFile.Insn> insns, int start,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> staticIds) {
        if (start + 1 >= insns.size()) return null;
        return resolveStaticIdLoadEndingAt(insns, start + 1, classes, staticIds);
    }

    static Integer resolveStaticIdLoadEndingAt(List<UnreachableClassFile.Insn> insns, int end,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> staticIds) {
        if (end < 1) return null;
        UnreachableClassFile.Insn gs = insns.get(end - 1), gf = insns.get(end);
        if (gs.op() != 178 || gf.op() != 180 || !"I".equals(gf.desc())) return null;
        String sfk = gs.owner() + "#" + gs.name() + ":" + gs.desc();
        String fk = UnreachableHierarchy.resolveField(gf.owner(), gf.name(), "I", classes);
        return fk != null ? staticIds.get(sfk + "->" + fk) : null;
    }

    private static Integer matchByteConstBefore(List<UnreachableClassFile.Insn> insns, int idx,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> staticIds) {
        int p = idx - 1;
        if (p >= 1 && insns.get(p).op() == 181 && insns.get(p - 1).op() == 90) p -= 2;
        else if (p >= 0 && insns.get(p).op() == 90) p--;
        if (p >= 0 && insns.get(p).op() == 145) p--;
        if (p < 0) return null;
        Integer cv = UnreachableHierarchy.intConstOf(insns.get(p));
        return cv != null ? cv : resolveStaticIdLoadEndingAt(insns, p, classes, staticIds);
    }

    private static void scanClinitStatics(Map<String, UnreachableClassFile.Cls> classes,
            Map<String, String> typesOut, Map<String, Integer> firstIntOut) {
        for (UnreachableClassFile.Cls c : classes.values()) {
            UnreachableClassFile.Mth clinit = c.bySig().get("<clinit>()V");
            if (clinit == null) continue;
            List<UnreachableClassFile.Insn> insns = clinit.insns();
            for (int i = 0; i < insns.size(); i++) {
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 179 || !ins.desc().startsWith("L")) continue;
                String sfk = c.name() + "#" + ins.name() + ":" + ins.desc();
                int cur = i - 1;
                if (cur >= 0 && insns.get(cur).op() == 192) cur--;
                int guard = 0;
                String newType = null;
                Integer firstInt = null;
                while (cur >= 0 && guard++ < 40) {
                    UnreachableClassFile.Insn p = insns.get(cur);
                    if (p.op() == 187) {
                        newType = p.owner();
                        if (cur + 2 < i && insns.get(cur + 1).op() == 89) {
                            firstInt = UnreachableHierarchy.intConstOf(insns.get(cur + 2));
                        }
                        break;
                    }
                    if (p.op() == 179 || p.op() == 181 || p.op() == 177) break;
                    cur--;
                }
                if (newType != null) {
                    typesOut.put(sfk, newType);
                    if (firstInt != null) firstIntOut.put(sfk, firstInt);
                }
            }
        }
    }

    private static Map<String, String> findCtorArg0IdFields(
            Map<String, UnreachableClassFile.Cls> classes) {
        Map<String, String> result = new HashMap<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Mth m : c.methods()) {
                if (!"<init>".equals(m.name()) || !m.desc().startsWith("(I")) continue;
                List<UnreachableClassFile.Insn> insns = m.insns();
                for (int i = 2; i < insns.size(); i++) {
                    if (insns.get(i).op() == 181 && "I".equals(insns.get(i).desc())
                            && insns.get(i - 2).op() == 42
                            && Integer.valueOf(1).equals(
                                    UnreachableHierarchy.intLoadSlot(insns.get(i - 1)))) {
                        String fk = UnreachableHierarchy.resolveField(
                                insns.get(i).owner(), insns.get(i).name(), "I", classes);
                        if (fk != null && fk.startsWith(c.name() + "#")
                                && onlyWrittenInOwnCtors(fk, classes)) {
                            result.put(c.name(), fk);
                        }
                    }
                }
            }
        }
        return result;
    }

    private static boolean onlyWrittenInOwnCtors(String fk,
            Map<String, UnreachableClassFile.Cls> classes) {
        String decl = fk.substring(0, fk.indexOf('#'));
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Mth m : c.methods()) {
                for (UnreachableClassFile.Insn ins : m.insns()) {
                    if (ins.op() == 181 && fk.equals(UnreachableHierarchy.resolveField(
                            ins.owner(), ins.name(), ins.desc(), classes))) {
                        if (!c.name().equals(decl) || !"<init>".equals(m.name())) return false;
                    }
                }
            }
        }
        return true;
    }

    private static String findInheritedIdField(String cls, Map<String, String> baseToIdField,
            Map<String, UnreachableClassFile.Cls> classes) {
        String cur = cls;
        Set<String> seen = new HashSet<>();
        while (cur != null && seen.add(cur)) {
            if (baseToIdField.containsKey(cur)) return baseToIdField.get(cur);
            UnreachableClassFile.Cls c = classes.get(cur);
            cur = c == null ? null : c.superName();
        }
        return null;
    }

    static boolean hasBackEdge(List<UnreachableClassFile.Insn> insns, int from) {
        for (int k = from; k < insns.size(); k++) {
            int[] bt = insns.get(k).branchTargets();
            if (bt != null) for (int tpc : bt) if (tpc <= insns.get(k).pc()) return true;
        }
        return false;
    }

    static boolean passesSlotInCall(List<UnreachableClassFile.Insn> insns, int callIdx, int slot) {
        for (int k = callIdx - 1; k >= Math.max(0, callIdx - 48); k--) {
            int op = insns.get(k).op();
            if (op == 84 || op == 177 || op == 176 || op == 167 || (op >= 153 && op <= 166)) break;
            if (Integer.valueOf(slot).equals(
                    UnreachableFreshInstanceProofs.aloadSlot(insns.get(k)))) return true;
        }
        return false;
    }

    static int byteArrayParamSlot(UnreachableClassFile.Mth m) {
        int slot = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        String d = m.desc();
        for (int i = 1; d.charAt(i) != ')'; i++) {
            char ch = d.charAt(i);
            if (ch == '[' && i + 1 < d.length() && d.charAt(i + 1) == 'B') return slot;
            if (ch == 'L') i = d.indexOf(';', i);
            else if (ch == '[') {
                while (d.charAt(i) == '[') i++;
                if (d.charAt(i) == 'L') i = d.indexOf(';', i);
            }
            slot += (ch == 'J' || ch == 'D') ? 2 : 1;
        }
        return -1;
    }

    static boolean ctorNeverWritesOrEscapesByteArray(String owner, String desc,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(owner + "#<init>" + desc, classes);
        if (m == null || UnreachableBounds.hasWide(m.insns())) return false;
        boolean simple = true;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            int op = ins.op();
            if (op == 84 || op == 182 || op == 184 || op == 185 || op == 186
                    || (op == 183 && (!"<init>".equals(ins.name()) || couldAcceptByteArray(ins.desc())))) {
                simple = false;
                break;
            }
        }
        if (simple) return true;
        int arrSlot = byteArrayParamSlot(m);
        if (arrSlot < 1) return false;
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 0; i < insns.size(); i++) {
            int op = insns.get(i).op();
            if (op == 58 || (op >= 75 && op <= 78) || op == 186) return false;
            if (!Integer.valueOf(arrSlot).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(i)))) continue;
            if (i + 1 < insns.size() && insns.get(i + 1).op() == 190) continue;
            boolean ok = false;
            for (int k = i + 1; k < insns.size() && k <= i + 16; k++) {
                int kop = insns.get(k).op();
                if (kop == 51) { ok = true; break; }
                if (!((kop >= 2 && kop <= 8) || kop == 16 || kop == 17 || kop == 18
                        || kop == 21 || (kop >= 26 && kop <= 29) || (kop >= 96 && kop <= 131))) break;
            }
            if (!ok) return false;
        }
        return true;
    }

    private static boolean couldAcceptByteArray(String desc) {
        return desc.contains("[B") || desc.contains("Ljava/lang/Object;")
                || desc.contains("Ljava/lang/Cloneable;") || desc.contains("Ljava/io/Serializable;");
    }
}
