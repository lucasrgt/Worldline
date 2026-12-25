import java.util.List;
import java.util.TreeSet;

/**
 * What {@link UnreachablePathProofs} knows of one value: the range of a number, whether a reference is null,
 * the least length or the text of a string. Ranges only ever grow by rounding outwards.
 */
record UnreachablePathFact(char kind, long lo, long hi, boolean nonZero, float from, float to, boolean nan,
        String text) {
    static final UnreachablePathFact ANY = new UnreachablePathFact('?', Integer.MIN_VALUE, Integer.MAX_VALUE,
            false, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, true, null);
    static final UnreachablePathFact NULL = ref('0', 0, null), REF = ref('r', 0, null);
    static final int LT = 1, EQ = 2, GT = 4, NAN = 8;

    /** A number between two others; anything beyond an int may have wrapped, so it is any number. */
    static UnreachablePathFact ints(long lo, long hi) {
        return lo < Integer.MIN_VALUE || hi > Integer.MAX_VALUE ? new UnreachablePathFact('i',
                Integer.MIN_VALUE, Integer.MAX_VALUE, false, 0, 0, false, null)
                : new UnreachablePathFact('i', lo, hi, lo > 0 || hi < 0, 0, 0, false, null);
    }

    /** A reference that is not null; of a string, {@code least} characters or more, or this very text. */
    static UnreachablePathFact ref(char kind, int least, String text) {
        return new UnreachablePathFact(kind, least, 0, false, 0, 0, false, text);
    }

    static UnreachablePathFact floats(float from, float to, boolean nan) {
        return new UnreachablePathFact('f', 0, 0, false, from, to, nan, null);
    }

    boolean isConst() { return isInt() && lo == hi; }

    boolean isInt() { return kind == 'i' || kind == '?'; }

    UnreachablePathFact without0() {
        return new UnreachablePathFact('i', lo == 0 ? 1 : lo, hi == 0 ? -1 : hi, true, 0, 0, false, null);
    }

    /** The orders two numbers can have: a set of LT, EQ and GT. */
    static int orders(UnreachablePathFact a, UnreachablePathFact b) {
        int out = (a.lo < b.hi ? LT : 0) | (a.hi > b.lo ? GT : 0) | (a.lo <= b.hi && a.hi >= b.lo ? EQ : 0);
        return a.nonZero && b.lo == 0 && b.hi == 0 || b.nonZero && a.lo == 0 && a.hi == 0 ? out & ~EQ : out;
    }

    /** This number, knowing that its order to the other is one of these. */
    UnreachablePathFact within(int orders, UnreachablePathFact b) {
        long low = lo, high = hi;
        if ((orders & GT) == 0) high = Math.min(high, (orders & EQ) != 0 ? b.hi : b.hi - 1);
        if ((orders & LT) == 0) low = Math.max(low, (orders & EQ) != 0 ? b.lo : b.lo + 1);
        if ((orders & EQ) == 0 && b.lo == b.hi) {
            if (low == b.lo) low++;
            if (high == b.lo) high--;
        }
        UnreachablePathFact out = ints(low, high);
        boolean not0 = nonZero || (orders & EQ) == 0 && b.lo == 0 && b.hi == 0;
        return not0 ? out.without0() : out;
    }

    static UnreachablePathFact math(int op, UnreachablePathFact a, UnreachablePathFact b) {
        if (op == 98 || op == 102 || op == 106 || op == 110) return floatMath(op, a, b);
        if (op == 96) return ints(a.lo + b.lo, a.hi + b.hi);
        if (op == 100) return ints(a.lo - b.hi, a.hi - b.lo);
        if (op == 104) {
            long p = a.lo * b.lo, q = a.lo * b.hi, r = a.hi * b.lo, s = a.hi * b.hi;
            return ints(Math.min(Math.min(p, q), Math.min(r, s)), Math.max(Math.max(p, q), Math.max(r, s)));
        }
        if (op == 126 && b.lo >= 0) return ints(0, a.lo >= 0 ? Math.min(a.hi, b.hi) : b.hi);
        return ints(Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    /** Sums, differences, and products and quotients by one positive number keep their order when rounded. */
    private static UnreachablePathFact floatMath(int op, UnreachablePathFact a, UnreachablePathFact b) {
        boolean wide = Float.isInfinite(a.from) || Float.isInfinite(a.to);
        boolean wideB = Float.isInfinite(b.from) || Float.isInfinite(b.to);
        boolean nan = a.nan || b.nan || wide && wideB;
        if (op == 98 && !(wide && wideB)) return floats(a.from + b.from, a.to + b.to, nan);
        if (op == 102 && !(wide && wideB)) return floats(a.from - b.to, a.to - b.from, nan);
        if ((op == 106 || op == 110) && b.from == b.to && b.from > 0 && !wideB) {
            return op == 106 ? floats(a.from * b.from, a.to * b.from, nan)
                    : floats(a.from / b.from, a.to / b.from, nan);
        }
        return floats(Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, true);
    }

    /** The orders two floats can have, NAN when either may be no number. */
    static int floatOrders(UnreachablePathFact a, UnreachablePathFact b) {
        return (a.from < b.to ? LT : 0) | (a.to > b.from ? GT : 0)
                | (a.from <= b.to && a.to >= b.from ? EQ : 0) | (a.nan || b.nan ? NAN : 0);
    }

    UnreachablePathFact floatWithin(int orders, UnreachablePathFact b) {
        float low = from, high = to;
        if (!b.nan) {
            if ((orders & GT) == 0) high = Math.min(high, (orders & EQ) != 0 ? b.to : Math.nextDown(b.to));
            if ((orders & LT) == 0) low = Math.max(low, (orders & EQ) != 0 ? b.from : Math.nextUp(b.from));
        }
        return floats(low, high, nan && (orders & NAN) != 0);
    }

    /** The same with the ends moved outwards to the marks, so that a loop meets few ranges. */
    UnreachablePathFact rounded(TreeSet<Long> marks, TreeSet<Float> floatMarks) {
        if (kind == 'i') {
            Long low = marks.floor(lo), high = marks.ceiling(hi);
            UnreachablePathFact out = ints(low == null ? Integer.MIN_VALUE : low,
                    high == null ? Integer.MAX_VALUE : high);
            return nonZero && !out.nonZero ? new UnreachablePathFact('i', out.lo, out.hi, true, 0, 0, false, null)
                    : out;
        }
        if (kind != 'f') return this;
        Float low = floatMarks.floor(from), high = floatMarks.ceiling(to);
        return floats(low == null ? Float.NEGATIVE_INFINITY : low,
                high == null ? Float.POSITIVE_INFINITY : high, nan);
    }

    static void marks(List<UnreachableClassFile.Insn> insns, TreeSet<Long> marks, TreeSet<Float> floatMarks) {
        for (long small = -1; small <= 4; small++) marks.add(small);
        floatMarks.add(0F);
        for (UnreachableClassFile.Insn ins : insns) {
            Integer constant = UnreachableHierarchy.intConstOf(ins);
            if (constant != null) for (long near = -1; near <= 1; near++) marks.add(constant + near);
            if (ins.op() >= 11 && ins.op() <= 13) floatMarks.add(ins.op() - 11F);
            if (ins.op() == 18 || ins.op() == 19) if (ins.aux() == 4) floatMarks.add((float) ins.dblVal());
        }
        for (Float one : List.copyOf(floatMarks)) floatMarks.add(-one);
    }
}
