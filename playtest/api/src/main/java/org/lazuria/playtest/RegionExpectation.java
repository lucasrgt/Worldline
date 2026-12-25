package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.List;
import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockState;

/** Assertions on a box of blocks. */
public final class RegionExpectation extends LiveChecks<RegionExpectation> {
    private static final int LISTED = 10;
    private final Region actual;

    RegionExpectation(Region actual) {
        if (actual == null) throw new NullPointerException("actual");
        this.actual = actual;
    }

    @Override RegionExpectation self() { return this; }
    @Override String subject() { return "region"; }

    public RegionExpectation isAll(BlockState block) { return isAll(StateBlock.of(block)); }

    /** Passes when every block of the box is of this kind. */
    public RegionExpectation isAll(BlockType type) {
        if (type == null) throw new NullPointerException("type");
        return check(() -> {
            String other = list(type, false);
            if (other != null) throw new WorldlineAssertionError(
                    actual + " is not all " + type, type.toString(), other);
        });
    }

    public RegionExpectation contains(BlockState block) { return contains(StateBlock.of(block)); }

    /** Passes when at least one block of the box is of this kind. */
    public RegionExpectation contains(BlockType type) {
        if (type == null) throw new NullPointerException("type");
        return check(() -> {
            if (actual.count(type) == 0) throw new WorldlineAssertionError(actual + " does not contain " + type,
                    "at least 1 " + type, "none of " + actual.size() + " blocks");
        });
    }

    public RegionExpectation doesNotContain(BlockState block) { return doesNotContain(StateBlock.of(block)); }

    public RegionExpectation doesNotContain(BlockType type) {
        if (type == null) throw new NullPointerException("type");
        return checkNot(() -> {
            String found = list(type, true);
            if (found != null) throw new WorldlineAssertionError(actual + " contains " + type, "no " + type, found);
        });
    }

    /** The blocks that match, or do not, up to ten of them by name; null when there is none. */
    private String list(BlockType type, boolean matching) {
        List<String> names = new ArrayList<>();
        int[] total = new int[1];
        actual.each((pos, block) -> {
            if (type.matches(block) == matching && ++total[0] <= LISTED) names.add(pos + " " + Blocks.describe(block));
        });
        return total[0] == 0 ? null : total[0] + " of " + actual.size() + " blocks " + (matching ? "match" : "differ")
                + ": " + String.join(", ", names) + (total[0] > LISTED ? ", ..." : "");
    }
}
