import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Intra-procedural CFG reachability with constant-branch pruning and per-guard dead-branch
 * attribution over official JAR bytecode.
 */
final class UnreachableCfg {
    private UnreachableCfg() { }

    static CfgResult analyzeMethod(String mkey, UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> constFields,
            Set<String> deadTypes, Map<String, Map<Integer, GuardReason>> factoryGuards) {
        return analyzeMethod(mkey, m, classes, constFields, deadTypes, factoryGuards, Set.of());
    }

    static CfgResult analyzeMethod(String mkey, UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> constFields,
            Set<String> deadTypes, Map<String, Map<Integer, GuardReason>> factoryGuards,
            Set<Integer> deadHandlers) {
        Map<Integer, GuardReason> extra = mergeGuards(
                factoryGuards.getOrDefault(mkey, Map.of()), methodGuards(m, classes));
        return runCfg(m, classes, constFields, deadTypes, extra, deadHandlers, -1);
    }

    /** The guards one method proves on its own; the older rules give their reason first. */
    private static Map<Integer, GuardReason> methodGuards(UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes) {
        return mergeGuards(UnreachableBounds.analyzeMethod(m), UnreachableMemo.of(classes).withinMethod(m));
    }

    static Map<Integer, Integer> attributeDeadBranches(UnreachableClassFile.Mth m, CfgResult full,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> constFields,
            Set<String> deadTypes, Map<Integer, GuardReason> extraFactory) {
        return attributeDeadBranches(m, full, classes, constFields, deadTypes, extraFactory, Set.of());
    }

    static Map<Integer, Integer> attributeDeadBranches(UnreachableClassFile.Mth m, CfgResult full,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> constFields,
            Set<String> deadTypes, Map<Integer, GuardReason> extraFactory,
            Set<Integer> deadHandlers) {
        Map<Integer, GuardReason> extra = mergeGuards(extraFactory, methodGuards(m, classes));
        Map<Integer, Integer> result = new LinkedHashMap<>();
        List<Integer> guards = new ArrayList<>(full.guardReasons().keySet());
        if (guards.isEmpty()) return result;
        int n = m.insns().size();
        if (guards.size() == 1 && deadHandlers.isEmpty()) {
            int g = guards.get(0), nested = 0;
            for (int i = 0; i < n; i++) {
                if (!full.live().get(i)) nested += UnreachableClassFile.branchOutcomes(m.insns().get(i));
            }
            result.put(g, 1 + nested);
            return result;
        }
        BitSet claimed = new BitSet(n);
        if (!deadHandlers.isEmpty()) {
            CfgResult withHandlers = runCfg(m, classes, constFields, deadTypes, extra, Set.of(), -1);
            for (int i = 0; i < n; i++) {
                if (!full.live().get(i) && withHandlers.live().get(i)) claimed.set(i);
            }
        }
        for (int g : guards) {
            CfgResult without = runCfg(m, classes, constFields, deadTypes, extra, deadHandlers, g);
            int owned = 0;
            for (int i = 0; i < n; i++) {
                if (!full.live().get(i) && without.live().get(i) && !claimed.get(i)) {
                    claimed.set(i);
                    owned += UnreachableClassFile.branchOutcomes(m.insns().get(i));
                }
            }
            result.put(g, 1 + owned);
        }
        int leftover = 0;
        for (int i = 0; i < n; i++) {
            if (!full.live().get(i) && !claimed.get(i)) {
                leftover += UnreachableClassFile.branchOutcomes(m.insns().get(i));
            }
        }
        if (leftover > 0) result.merge(guards.get(0), leftover, Integer::sum);
        return result;
    }

    private static CfgResult runCfg(UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> constFields,
            Set<String> deadTypes, Map<Integer, GuardReason> extraFactory,
            Set<Integer> deadHandlers, int ignoreGuardIdx) {
        int n = m.insns().size();
        BitSet live = new BitSet(n);
        Set<Integer> liveTargets = new HashSet<>();
        Map<Integer, GuardReason> guards = new LinkedHashMap<>();
        if (n == 0) return new CfgResult(live, liveTargets, guards);
        Map<Integer, Integer> pcToIdx = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) pcToIdx.put(m.insns().get(i).pc(), i);
        Set<Integer> allTargets = UnreachableHierarchy.allBranchTargets(m);
        Deque<Integer> queue = new ArrayDeque<>();
        live.set(0);
        queue.add(0);
        while (!queue.isEmpty()) {
            int i = queue.poll();
            UnreachableClassFile.Insn ins = m.insns().get(i);
            for (int hi = 0; hi < m.handlers().size(); hi++) {
                if (deadHandlers.contains(hi)) continue;
                UnreachableClassFile.ExEntry ex = m.handlers().get(hi);
                if (ins.pc() >= ex.startPc() && ins.pc() < ex.endPc()) {
                    liveTargets.add(ex.handlerPc());
                    enqueue(pcToIdx.get(ex.handlerPc()), live, queue);
                }
            }
            int op = ins.op();
            if ((op >= 172 && op <= 177) || op == 191 || op == 169) continue;
            if (op == 167 || op == 200) {
                liveTargets.add(ins.branchTargets()[0]);
                enqueue(pcToIdx.get(ins.branchTargets()[0]), live, queue);
                continue;
            }
            if (op == 170 || op == 171) {
                GuardReason sw = (op == 170 && i != ignoreGuardIdx) ? extraFactory.get(i) : null;
                int start = (sw != null && "bitmask-switch".equals(sw.kind())) ? 1 : 0;
                if (start == 1) guards.put(i, sw);
                int[] bt = ins.branchTargets();
                for (int k = start; k < bt.length; k++) {
                    liveTargets.add(bt[k]);
                    enqueue(pcToIdx.get(bt[k]), live, queue);
                }
                continue;
            }
            if ((op >= 153 && op <= 166) || op == 198 || op == 199) {
                GuardReason reason = i == ignoreGuardIdx ? null
                        : evalGuard(m, i, allTargets, classes, constFields, deadTypes, extraFactory);
                if (reason != null) {
                    guards.put(i, reason);
                    if (reason.taken()) {
                        liveTargets.add(ins.branchTargets()[0]);
                        enqueue(pcToIdx.get(ins.branchTargets()[0]), live, queue);
                    } else if (i + 1 < n) {
                        enqueue(i + 1, live, queue);
                    }
                    continue;
                }
                liveTargets.add(ins.branchTargets()[0]);
                enqueue(pcToIdx.get(ins.branchTargets()[0]), live, queue);
                if (i + 1 < n) enqueue(i + 1, live, queue);
                continue;
            }
            if (i + 1 < n) enqueue(i + 1, live, queue);
        }
        return new CfgResult(live, liveTargets, guards);
    }

    private static GuardReason evalGuard(UnreachableClassFile.Mth m, int i, Set<Integer> targets,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> constFields,
            Set<String> deadTypes, Map<Integer, GuardReason> extraFactory) {
        GuardReason given = extraFactory.get(i);
        if (given != null && !"one-path".equals(given.kind())) return given;
        GuardReason own = constantGuard(m, i, targets, classes, constFields, deadTypes);
        return own != null ? own : given; // the older rules give their reason first
    }

    private static GuardReason constantGuard(UnreachableClassFile.Mth m, int i, Set<Integer> targets,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> constFields,
            Set<String> deadTypes) {
        UnreachableClassFile.Insn br = m.insns().get(i);
        if (i == 0 || targets.contains(br.pc())) return null;
        int op = br.op();
        if (op >= 153 && op <= 158) {
            UnreachableClassFile.Insn prev = m.insns().get(i - 1);
            if (prev.op() == 178 || prev.op() == 180) {
                String fk = UnreachableHierarchy.resolveField(prev.owner(), prev.name(), prev.desc(), classes);
                Integer val = fk != null ? constFields.get(fk) : null;
                if (val != null) return new GuardReason("field", fk, evalUnary(op, val));
            } else if (prev.op() == 193 && deadTypes.contains(prev.owner()) && (op == 153 || op == 154)) {
                return new GuardReason("instanceof", prev.owner(), evalUnary(op, 0));
            } else if (prev.op() == 182 && "java/util/Random".equals(prev.owner())
                    && "nextInt".equals(prev.name()) && "(I)I".equals(prev.desc())) {
                if (i >= 2 && !targets.contains(prev.pc())) {
                    Integer arg = UnreachableHierarchy.intConstOf(m.insns().get(i - 2));
                    if (arg != null && arg == 1) return new GuardReason("nextint1", "1", evalUnary(op, 0));
                }
            } else {
                Integer val = UnreachableHierarchy.intConstOf(prev);
                if (val != null) return new GuardReason("literal", Integer.toString(val), evalUnary(op, val));
            }
        } else if (op >= 159 && op <= 164 && i >= 2) {
            UnreachableClassFile.Insn p1 = m.insns().get(i - 1), p2 = m.insns().get(i - 2);
            if (!targets.contains(p1.pc())) {
                Integer rhs = UnreachableHierarchy.intConstOf(p1);
                if (rhs != null && (p2.op() == 178 || p2.op() == 180)) {
                    String fk = UnreachableHierarchy.resolveField(p2.owner(), p2.name(), p2.desc(), classes);
                    Integer lhs = fk != null ? constFields.get(fk) : null;
                    if (lhs != null) return new GuardReason("field", fk, evalBinary(op, lhs, rhs));
                }
            }
        }
        return null;
    }

    private static void enqueue(Integer idx, BitSet live, Deque<Integer> q) {
        if (idx != null && !live.get(idx)) { live.set(idx); q.add(idx); }
    }

    private static boolean evalUnary(int op, int v) {
        return switch (op) {
            case 153 -> v == 0; case 154 -> v != 0; case 155 -> v < 0;
            case 156 -> v >= 0; case 157 -> v > 0; case 158 -> v <= 0;
            default -> false;
        };
    }

    private static boolean evalBinary(int op, int a, int b) {
        return switch (op) {
            case 159 -> a == b; case 160 -> a != b; case 161 -> a < b;
            case 162 -> a >= b; case 163 -> a > b; case 164 -> a <= b;
            default -> false;
        };
    }

    private static Map<Integer, GuardReason> mergeGuards(
            Map<Integer, GuardReason> primary, Map<Integer, GuardReason> secondary) {
        if (secondary.isEmpty()) return primary;
        if (primary.isEmpty()) return secondary;
        Map<Integer, GuardReason> merged = new LinkedHashMap<>(secondary);
        merged.putAll(primary);
        return merged;
    }

    record GuardReason(String kind, String detail, boolean taken) {
        String proof(Map<String, String> fieldProofs) {
            String side = taken ? "always-taken" : "never-taken";
            return switch (kind) {
                case "field" -> "dead-branch:" + fieldProofs.get(detail) + ":" + side;
                case "instanceof" -> "dead-branch:dead-instanceof:" + detail + ":" + side;
                case "nextint1" -> "dead-branch:const-nextint1:" + side;
                case "nextint-range" -> "dead-branch:const-nextint-range:" + detail + ":" + side;
                case "int-range" -> "dead-branch:int-range:" + detail + ":" + side;
                case "one-path" -> "dead-branch:one-path:" + side;
                case "double-bound" -> "dead-branch:double-bound:" + detail + ":" + side;
                case "call-arg" -> "dead-branch:const-call-arg:" + detail + ":" + side;
                case "call-arg-range" -> "dead-branch:call-arg-range:" + detail + ":" + side;
                case "fresh-zero" -> "dead-branch:fresh-single-use-zero:" + detail + ":" + side;
                case "const-size-buffer" -> "dead-branch:const-size-buffer:" + detail + ":" + side;
                case "implied-can-place" -> "dead-branch:implied-can-place:" + detail + ":" + side;
                case "byte-array-value-set" -> "dead-branch:byte-array-value-set:" + detail + ":" + side;
                case "int-field-range" -> "dead-branch:int-field-range:" + detail + ":" + side;
                case "const-ref-field" -> "dead-branch:const-ref-field:" + detail + ":" + side;
                case "arg-type" -> "dead-branch:arg-type:" + detail + ":" + side;
                case "bitmask-range" -> "dead-branch:bitmask-range:" + detail + ":" + side;
                case "bitmask-switch" -> "dead-branch:bitmask-switch:" + detail + ":dead-default";
                case "nonnull-field" -> "dead-branch:nonnull-field:" + detail + ":" + side;
                case "nonnull-ref" -> "dead-branch:nonnull-ref:" + detail + ":" + side;
                case "local-null" -> "dead-branch:local-null:" + detail + ":" + side;
                case "enum-exhaustive" -> "dead-branch:enum-exhaustive:" + detail + ":" + side;
                case "const-null-arg" -> "dead-branch:const-null-arg:" + detail + ":" + side;
                case "always-instanceof" -> "dead-branch:always-instanceof:" + detail + ":" + side;
                case "subclass-only-field" -> "dead-branch:subclass-only-field:" + detail + ":" + side;
                case "const-call-ret" -> "dead-branch:const-call-ret:" + detail + ":" + side;
                case "string-prefix" -> "dead-branch:string-prefix:" + detail + ":" + side;
                case "list-elem-id" -> "dead-branch:list-elem-id:" + detail + ":" + side;
                case "load-excl-field" -> "dead-branch:load-excl-field:" + detail + ":" + side;
                case "const-list-id" -> "dead-branch:const-list-id:" + detail + ":" + side;
                case "factory" -> "dead-branch:const-factory-arg:" + detail + ":" + side;
                default -> "dead-branch:const-literal:" + detail + ":" + side;
            };
        }
    }

    record CfgResult(BitSet live, Set<Integer> liveTargets, Map<Integer, GuardReason> guardReasons) { }
}
