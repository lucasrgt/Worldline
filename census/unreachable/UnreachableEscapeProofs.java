import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound bytecode escape analysis for concrete leaf classes extending {@code java/lang/Object}:
 * proves non-escaping classes unreachable from {@code Object} external overrides/virtual calls,
 * and narrows single-consumer interface implementations to the signatures actually invoked.
 */
final class UnreachableEscapeProofs {
    private UnreachableEscapeProofs() { }

    static EscapeResult analyze(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses,
            Set<Integer> reflectedArities, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs, UnreachableClosedTypeProofs.TypeState ts,
            EscapeResult prev, boolean graphChanged) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)) {
            return EscapeResult.EMPTY;
        }
        Set<String> blocked = new HashSet<>(prev.blockedMethods());
        if (graphChanged) {
            blocked.addAll(UnreachableVirtualGuardProofs.findBlocked(classes, reachable, instantiated));
            blocked.addAll(UnreachableFieldTypeProofs.findBlocked(classes, reachable, instantiated, ldcClasses));
            Set<String> hostLdc = reflectedCtors(classes, ldcClasses, reflectedArities);
            blocked.addAll(UnreachableHostFieldProofs.findBlocked(
                    classes, reachable, instantiated, ldcClasses, hostLdc));
            blocked.addAll(UnreachableShadowedCallerProofs.findBlocked(classes));
        }
        blocked.addAll(UnreachableClosedTypeProofs.findBlocked(
                classes, reachable, instantiated, ldcClasses, reflectedArities, ts, cfgs));
        Set<String> nonEscObj = new HashSet<>();
        Map<String, Set<String>> narrowIface = new HashMap<>();
        UnreachableWrappedIfaceProofs.findNarrowSigs(
                classes, reachable, instantiated, ldcClasses, narrowIface);
        for (String clsName : instantiated) {
            if (UnreachableAnalyzer.isThirdParty(clsName) || ldcClasses.contains(clsName)) continue;
            UnreachableClassFile.Cls c = classes.get(clsName);
            if (c == null || !"java/lang/Object".equals(c.superName())
                    || (c.access() & (UnreachableClassFile.ACC_INTERFACE
                            | UnreachableClassFile.ACC_ABSTRACT)) != 0
                    || hasLiveSubtype(clsName, instantiated, classes)) continue;
            if (c.interfaces().isEmpty()) {
                if (verifyNoEscape(clsName, null, null, classes, reachable, null)) {
                    nonEscObj.add(clsName);
                }
            } else if (c.interfaces().size() == 1) {
                String iface = c.interfaces().get(0);
                UnreachableClassFile.Cls ic = classes.get(iface);
                if (ic == null || !ic.interfaces().isEmpty()) continue;
                Set<String> allowed = findNarrowInterfaceSigs(clsName, iface, classes, reachable);
                if (allowed != null) {
                    nonEscObj.add(clsName);
                    narrowIface.put(clsName, allowed);
                }
            }
        }
        return new EscapeResult(nonEscObj, narrowIface, Set.copyOf(blocked));
    }

    private static Set<String> findNarrowInterfaceSigs(String clsName, String iface,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Set<String> consumers = new HashSet<>();
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null || !mentionsClass(mkey, m, clsName)) continue;
            for (UnreachableClassFile.Insn ins : m.insns()) {
                if (ins.op() == 183 && "<init>".equals(ins.name())
                        && ins.desc().equals("(L" + iface + ";)V")) consumers.add(ins.owner());
            }
        }
        if (consumers.size() != 1) return null;
        String holder = consumers.iterator().next();
        String holderField = soleIfaceFieldInCtor(holder, iface, classes);
        if (holderField == null) return null;
        Set<String> invoked = new HashSet<>();
        if (!verifyNoEscape(clsName, iface, holder, classes, reachable, invoked)) return null;
        return verifyHolderFieldNarrow(holderField, iface, classes, reachable, invoked)
                ? invoked : null;
    }

    private static String soleIfaceFieldInCtor(String holder, String iface,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Mth ctor = UnreachableFreshInstanceProofs.methodOf(
                holder + "#<init>(L" + iface + ";)V", classes);
        if (ctor == null) return null;
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(ctor);
        String fk = null;
        List<UnreachableClassFile.Insn> insns = ctor.insns();
        for (int i = 0; i < insns.size(); i++) {
            Integer as = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i));
            if (as == null || as != 1) continue;
            if (i < 1 || i + 1 >= insns.size()
                    || UnreachableBounds.anyTarget(insns, targets, i, i + 1)
                    || insns.get(i - 1).op() != 42 || insns.get(i + 1).op() != 181
                    || !("L" + iface + ";").equals(insns.get(i + 1).desc())) return null;
            UnreachableClassFile.Insn put = insns.get(i + 1);
            String f = UnreachableHierarchy.resolveField(put.owner(), put.name(), put.desc(), classes);
            if (f == null || (fk != null && !fk.equals(f))) return null;
            fk = f;
        }
        return fk;
    }

    private static boolean verifyHolderFieldNarrow(String holderField, String iface,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> invoked) {
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 0; i < insns.size(); i++) {
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 180 || !holderField.equals(UnreachableHierarchy.resolveField(
                        ins.owner(), ins.name(), ins.desc(), classes))) continue;
                if (!consumedByIfaceCall(insns, i, targets, iface, invoked)) return false;
            }
        }
        return true;
    }

    /** Tracks relative stack depth from 1 after getfield until invokeinterface pops depth to 0. */
    private static boolean consumedByIfaceCall(List<UnreachableClassFile.Insn> insns, int getIdx,
            Set<Integer> targets, String iface, Set<String> invoked) {
        int depth = 1;
        for (int j = getIdx + 1; j < Math.min(insns.size(), getIdx + 24); j++) {
            UnreachableClassFile.Insn nxt = insns.get(j);
            if (targets.contains(nxt.pc())) return false;
            int op = nxt.op();
            if (op == 185 && iface.equals(nxt.owner())) {
                int pops = 1 + paramSlotWidth(nxt.desc());
                if (pops != depth) return false;
                invoked.add(nxt.name() + nxt.desc());
                return true;
            }
            int d = safeArgStep(nxt, op, depth);
            if (d < 1) return false;
            depth = d;
        }
        return false;
    }

    private static int safeArgStep(UnreachableClassFile.Insn ins, int op, int depth) {
        if (op == 0 || (op >= 116 && op <= 119)
                || op == 134 || op == 138 || op == 139 || op == 143 || (op >= 145 && op <= 147)) {
            return depth;
        }
        if (op >= 1 && op <= 20) {
            return depth + ((op == 9 || op == 10 || op == 14 || op == 15 || op == 20) ? 2 : 1);
        }
        if (op >= 21 && op <= 45) {
            boolean w = op == 22 || op == 24 || (op >= 30 && op <= 33) || (op >= 38 && op <= 41);
            return depth + (w ? 2 : 1);
        }
        if (op == 178 || op == 180) {
            int pops = op == 180 ? 1 : 0;
            if (depth - pops < 1) return -1;
            int push = ("J".equals(ins.desc()) || "D".equals(ins.desc())) ? 2 : 1;
            return depth - pops + push;
        }
        if ((op >= 96 && op <= 131) || (op >= 148 && op <= 152)) {
            int d = UnreachableEscapeStepper.arithDelta(op);
            int pops = d >> 4;
            return depth - pops < 1 ? -1 : depth - pops + (d & 15);
        }
        return -1;
    }

    private static int paramSlotWidth(String desc) {
        int slots = 0;
        for (String pd : UnreachableRefFieldProofs.paramDescs(desc)) {
            slots += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        return slots;
    }

    private static boolean verifyNoEscape(String clsName, String iface, String holder,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> invoked) {
        String cDesc = "L" + clsName + ";", aDesc = "[L" + clsName + ";";
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null || (owner.equals(clsName) && isObjectMethod(m.name(), m.desc()))) continue;
            if (!mentionsClass(mkey, m, clsName)) continue;
            if (!UnreachableEscapeStepper.verifyMethod(
                    owner, m, clsName, cDesc, aDesc, iface, holder, invoked)) return false;
        }
        return true;
    }

    private static boolean mentionsClass(String mkey, UnreachableClassFile.Mth m, String clsName) {
        String cDesc = "L" + clsName + ";";
        if (mkey.startsWith(clsName + "#") || m.desc().contains(cDesc)) return true;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (clsName.equals(ins.owner()) || clsName.equals(ins.classConst())) return true;
            if (ins.owner() != null && ins.owner().contains(cDesc)) return true;
            if (ins.desc() != null && ins.desc().contains(cDesc)) return true;
        }
        return false;
    }

    static boolean isObjectMethod(String name, String desc) {
        return ("equals".equals(name) && "(Ljava/lang/Object;)Z".equals(desc))
                || ("hashCode".equals(name) && "()I".equals(desc))
                || ("toString".equals(name) && "()Ljava/lang/String;".equals(desc));
    }

    private static Set<String> reflectedCtors(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> ldcClasses, Set<Integer> reflectedArities) {
        Set<String> out = new HashSet<>();
        for (String name : ldcClasses) {
            UnreachableClassFile.Cls c = classes.get(name);
            if (c == null) continue;
            for (UnreachableClassFile.Mth m : c.methods()) {
                if ("<init>".equals(m.name())
                        && reflectedArities.contains(UnreachableHierarchy.countArgs(m.desc()))) {
                    out.add(name);
                    break;
                }
            }
        }
        return out;
    }

    private static boolean hasLiveSubtype(String cls, Set<String> instantiated,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (String ic : instantiated) {
            if (!ic.equals(cls) && UnreachableHierarchy.isSubtype(ic, cls, classes)) return true;
        }
        return false;
    }

    record EscapeResult(Set<String> nonEscapingObjects, Map<String, Set<String>> narrowIfaceSigs,
            Set<String> blockedMethods) {
        static final EscapeResult EMPTY = new EscapeResult(Set.of(), Map.of(), Set.of());

        boolean allowMethod(String mkey) { return !blockedMethods.contains(mkey); }

        boolean allowExternal(String clsName, String name, String desc) {
            return !(nonEscapingObjects.contains(clsName) && isObjectMethod(name, desc));
        }

        boolean allowVirtual(String ic, String callOwner, String sig) {
            if (nonEscapingObjects.contains(ic) && "java/lang/Object".equals(callOwner)) return false;
            Set<String> allowed = narrowIfaceSigs.get(ic);
            return allowed == null || ic.equals(callOwner) || allowed.contains(sig);
        }
    }
}
