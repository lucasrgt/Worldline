import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Material and gate discovery helpers for {@link UnreachablePhase4GroundCoverProofs}.
 */
final class UnreachablePhase4GroundCoverOps {
    private UnreachablePhase4GroundCoverOps() { }

    static boolean isWorldXyzBoolDesc(String desc) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(desc);
        return desc.endsWith(")Z") && pds.size() == 4 && pds.get(0).startsWith("L")
                && "I".equals(pds.get(1)) && "I".equals(pds.get(2)) && "I".equals(pds.get(3));
    }

    static Set<String> findGroundCoverBoolFields(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Set<String> out = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || !isWorldXyzBoolDesc(m.desc())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 3; i < insns.size(); i++) {
                if (insns.get(i).op() == 182 && "()Z".equals(insns.get(i).desc())
                        && insns.get(i - 1).op() == 180 && insns.get(i - 2).op() == 50) {
                    String fk = boolGetterField(insns.get(i), classes);
                    if (fk != null) out.add(fk);
                }
            }
        }
        return out;
    }

    static String boolGetterField(UnreachableClassFile.Insn call,
            Map<String, UnreachableClassFile.Cls> classes) {
        String gk = UnreachableHierarchy.resolveMethod(call.owner(), call.name() + "()Z", classes);
        UnreachableClassFile.Mth gm = gk == null ? null
                : UnreachableFreshInstanceProofs.methodOf(gk, classes);
        if (gm == null || gm.insns().size() != 3 || gm.insns().get(0).op() != 42
                || gm.insns().get(1).op() != 180 || !"Z".equals(gm.insns().get(1).desc())
                || gm.insns().get(2).op() != 172) return null;
        return UnreachableHierarchy.resolveField(
                gm.insns().get(1).owner(), gm.insns().get(1).name(), "Z", classes);
    }

    static Set<String> findGroundCoverMaterials(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> gcFields) {
        Set<String> gcSetters = new HashSet<>(), gcSubs = new HashSet<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Mth m : c.methods()) {
                List<UnreachableClassFile.Insn> insns = m.insns();
                if (insns.size() >= 4 && insns.size() <= 6 && insns.get(0).op() == 42
                        && insns.get(1).op() == 4 && insns.get(2).op() == 181
                        && "Z".equals(insns.get(2).desc()) && gcFields.contains(
                                UnreachableHierarchy.resolveField(
                                        insns.get(2).owner(), insns.get(2).name(), "Z", classes))) {
                    gcSetters.add(c.name() + "#" + m.sig());
                }
            }
        }
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Mth m : c.methods()) {
                if (!"<init>".equals(m.name())) continue;
                for (UnreachableClassFile.Insn ins : m.insns()) {
                    if ((ins.op() == 182 || ins.op() == 183) && gcSetters.contains(
                            UnreachableHierarchy.resolveMethod(ins.owner(), ins.name() + ins.desc(), classes))) {
                        gcSubs.add(c.name());
                    }
                }
            }
        }
        Set<String> out = new HashSet<>();
        for (String mk : reachable) {
            if (!mk.endsWith("#<clinit>()V")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 2; i < insns.size(); i++) {
                if (insns.get(i).op() != 179 || !insns.get(i).desc().startsWith("L")) continue;
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i).owner(), insns.get(i).name(), insns.get(i).desc(), classes);
                if (fk == null) continue;
                for (int j = i - 1; j >= Math.max(0, i - 14); j--) {
                    UnreachableClassFile.Insn p = insns.get(j);
                    if (p.op() == 179) break;
                    if ((p.op() == 187 && gcSubs.contains(p.owner()))
                            || ((p.op() == 182 || p.op() == 183) && gcSetters.contains(
                                    UnreachableHierarchy.resolveMethod(
                                            p.owner(), p.name() + p.desc(), classes)))) {
                        out.add(fk);
                        break;
                    }
                }
            }
        }
        return out;
    }

    static Map<String, String> findBlockStaticMaterials(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, String> staticTypes, String matDesc) {
        Map<String, String> out = new HashMap<>();
        for (String mk : reachable) {
            if (!mk.endsWith("#<clinit>()V")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 2; i < insns.size(); i++) {
                if (insns.get(i).op() != 179 || !insns.get(i).desc().startsWith("L")) continue;
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i).owner(), insns.get(i).name(), insns.get(i).desc(), classes);
                if (fk == null) continue;
                String mat = null;
                for (int j = i - 1; j >= Math.max(0, i - 24); j--) {
                    if (insns.get(j).op() == 179) break;
                    if (insns.get(j).op() == 178 && matDesc.equals(insns.get(j).desc())) {
                        mat = UnreachableHierarchy.resolveField(
                                insns.get(j).owner(), insns.get(j).name(), matDesc, classes);
                        break;
                    }
                }
                if (mat == null && staticTypes.containsKey(fk)) {
                    mat = findCtorStaticMat(staticTypes.get(fk), matDesc, classes);
                }
                if (mat != null) out.put(fk, mat);
            }
        }
        return out;
    }

    private static String findCtorStaticMat(String cls, String matDesc,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Cls c = classes.get(cls);
        if (c == null) return null;
        for (UnreachableClassFile.Mth m : c.methods()) {
            if (!"<init>".equals(m.name())) continue;
            for (int i = 1; i < Math.min(10, m.insns().size()); i++) {
                if (m.insns().get(i).op() == 183 && "<init>".equals(m.insns().get(i).name())
                        && m.insns().get(i - 1).op() == 178
                        && matDesc.equals(m.insns().get(i - 1).desc())) {
                    return UnreachableHierarchy.resolveField(m.insns().get(i - 1).owner(),
                            m.insns().get(i - 1).name(), matDesc, classes);
                }
            }
        }
        return null;
    }

    static Set<String> findGroundCoverGateMethods(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, String> blockMats,
            Set<String> gcMats) {
        Set<String> out = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || !"(IIIIZI)Z".equals(m.desc())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            int nullStore = -1;
            Integer blkSlot = null;
            for (int i = 2; i + 1 < insns.size(); i++) {
                if (insns.get(i).op() == 1 && insns.get(i - 1).op() == 166) {
                    blkSlot = UnreachableFreshInstanceProofs.astoreSlot(insns.get(i + 1));
                    if (blkSlot != null) { nullStore = i; break; }
                }
            }
            if (nullStore < 6 || blkSlot == null) continue;
            int cnt = 0;
            boolean allGc = true, hasNullGuard = false;
            for (int j = nullStore - 1; j >= 0; j--) {
                UnreachableClassFile.Insn ins = insns.get(j);
                if ((ins.op() == 165 || ins.op() == 166) && j >= 2 && insns.get(j - 1).op() == 178
                        && blkSlot.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(j - 2)))) {
                    String bfk = UnreachableHierarchy.resolveField(insns.get(j - 1).owner(),
                            insns.get(j - 1).name(), insns.get(j - 1).desc(), classes);
                    String mat = bfk == null ? null : blockMats.get(bfk);
                    if (mat == null || !gcMats.contains(mat)) { allGc = false; break; }
                    cnt++;
                } else if (ins.op() == 198 || ins.op() == 199) break;
            }
            for (int k = nullStore + 2; k < insns.size(); k++) {
                if (insns.get(k).op() == 199
                        && blkSlot.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(k - 1)))) {
                    hasNullGuard = true;
                    break;
                }
            }
            if (cnt > 0 && allGc && hasNullGuard) out.add(mk);
        }
        return out;
    }

    static Set<String> findIsAirBlockMethods(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Set<String> out = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || !"(III)Z".equals(m.desc()) || m.insns().size() > 11) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            if (insns.size() >= 8 && insns.get(0).op() == 42 && insns.get(4).op() == 182
                    && "(III)I".equals(insns.get(4).desc()) && insns.get(5).op() == 154
                    && insns.get(6).op() == 4 && insns.get(8).op() == 3) out.add(mk);
        }
        return out;
    }
}
