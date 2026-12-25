package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockPosition;

/**
 * A small structure that a test starts with: {@code empty(3, 4, 3).floor(Blocks.STONE)}. Positions count
 * from its lowest corner. Each method returns a new fixture, so one can be the start of several.
 */
public final class Fixture {
    static final int WIDEST = 128, HIGHEST = 62;
    private final int width, height, depth;
    /** By x, then y, then z, which is the order of a fixture file. */
    private final Map<BlockPosition, Cell> cells;

    /** One block that is not air. */
    static final class Cell {
        final BlockType block;
        final Map<String, Object> data;
        final List<Consumer<Container>> contents;
        final String source;

        Cell(BlockType block, Map<String, Object> data, List<Consumer<Container>> contents, String source) {
            this.block = block; this.data = data; this.contents = contents; this.source = source;
        }
    }

    private Fixture(int width, int height, int depth, Map<BlockPosition, Cell> cells) {
        this.width = width; this.height = height; this.depth = depth;
        this.cells = new TreeMap<>(Fixture::order);
        this.cells.putAll(cells);
    }

    /** A box of air. */
    static Fixture empty(int width, int height, int depth) {
        if (width < 1 || height < 1 || depth < 1 || width > WIDEST || height > HIGHEST || depth > WIDEST)
            throw new IllegalArgumentException("a fixture is 1.." + WIDEST + " x 1.." + HIGHEST + " x 1.." + WIDEST
                    + " blocks, not " + width + " x " + height + " x " + depth);
        return new Fixture(width, height, depth, Collections.emptyMap());
    }

    public int width() { return width; }
    public int height() { return height; }
    public int depth() { return depth; }

    /** The bottom layer. */
    public Fixture floor(BlockType block) { return fill(0, 0, 0, width - 1, 0, depth - 1, block); }

    /** The four sides, from the bottom to the top. */
    public Fixture walls(BlockType block) {
        return fill(0, 0, 0, width - 1, height - 1, 0, block)
                .fill(0, 0, depth - 1, width - 1, height - 1, depth - 1, block)
                .fill(0, 0, 0, 0, height - 1, depth - 1, block)
                .fill(width - 1, 0, 0, width - 1, height - 1, depth - 1, block);
    }

    public Fixture set(int x, int y, int z, BlockType block) { return fill(x, y, z, x, y, z, block); }

    /** A box, both corners included. */
    public Fixture fill(int x1, int y1, int z1, int x2, int y2, int z2, BlockType block) {
        if (block == null) throw new NullPointerException("block");
        inside(x1, y1, z1); inside(x2, y2, z2);
        Fixture copy = new Fixture(width, height, depth, cells);
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++)
                    copy.put(new Pos(x, y, z), new Cell(block, null, Collections.emptyList(), null));
        return copy;
    }

    /** Fills the container at a position: {@code c -> c.put(0, Items.COAL, 16)}. */
    public Fixture contents(int x, int y, int z, Consumer<Container> items) {
        if (items == null) throw new NullPointerException("items");
        Pos at = inside(x, y, z);
        Cell cell = cells.get(at);
        if (cell == null) throw new IllegalArgumentException("no block to fill at " + at);
        List<Consumer<Container>> contents = new ArrayList<>(cell.contents);
        contents.add(items);
        return with(at, new Cell(cell.block, cell.data, contents, cell.source));
    }

    /** One block of a fixture file, with the data its block entity saves, from a line it is told by. */
    Fixture with(Pos at, Cell cell) {
        inside(at.x(), at.y(), at.z());
        Fixture copy = new Fixture(width, height, depth, cells);
        copy.put(at, cell);
        return copy;
    }

    /** All blocks of a file at once. */
    Fixture with(Map<Pos, Cell> blocks) {
        Fixture copy = new Fixture(width, height, depth, cells);
        copy.cells.putAll(blocks);
        return copy;
    }

    private void put(Pos at, Cell cell) {
        if (cell.block == Blocks.AIR) cells.remove(at); else cells.put(at, cell);
    }

    Map<BlockPosition, Cell> cells() { return Collections.unmodifiableMap(cells); }

    private Pos inside(int x, int y, int z) {
        if (!holds(x, y, z)) throw new IllegalArgumentException("(" + x + ", " + y + ", " + z + ") is outside " + this);
        return new Pos(x, y, z);
    }

    boolean holds(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < width && y < height && z < depth;
    }

    private static int order(BlockPosition left, BlockPosition right) {
        if (left.x() != right.x()) return Integer.compare(left.x(), right.x());
        return left.y() != right.y() ? Integer.compare(left.y(), right.y()) : Integer.compare(left.z(), right.z());
    }

    @Override public String toString() { return width + " x " + height + " x " + depth; }
}
