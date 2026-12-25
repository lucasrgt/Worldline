package org.lazuria.playtest;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockState;
import worldline.api.GameWorld;

/** One chunk of this test's world, 16 by 16 blocks, with its trees, ores and lakes. */
public final class ChunkAt {
    private static final int SIZE = 16, HEIGHT = 128;
    private final GameWorld world;
    private final int x, z;

    ChunkAt(GameWorld world, int x, int z) {
        this.world = world; this.x = x; this.z = z;
        world.loadChunk(x, z);
    }

    public int x() { return x; }
    public int z() { return z; }

    /** How many blocks of each kind the chunk holds now, by key; air is left out. */
    public Map<String, Integer> blocks() {
        Map<String, Integer> counts = new TreeMap<>();
        each((block, y) -> { if (block.legacyId() != 0) counts.merge(Blocks.keyOf(block), 1, Integer::sum); });
        return Collections.unmodifiableMap(counts);
    }

    public int count(BlockType type) { return count(type, 0, HEIGHT - 1); }

    /** How many blocks of a kind lie between two heights, both included. */
    public int count(BlockType type, int lowest, int highest) {
        if (type == null) throw new NullPointerException("type");
        int[] total = new int[1];
        each((block, y) -> { if (y >= lowest && y <= highest && type.matches(block)) total[0]++; });
        return total[0];
    }

    /** The biome of the chunk's middle, such as {@code Forest}. */
    public String biome() { return world.biome(x * SIZE + SIZE / 2, z * SIZE + SIZE / 2); }

    private interface Visitor { void visit(BlockState block, int y); }

    private void each(Visitor visitor) {
        for (int dx = 0; dx < SIZE; dx++) for (int dz = 0; dz < SIZE; dz++) for (int y = 0; y < HEIGHT; y++)
            visitor.visit(world.block(new Pos(x * SIZE + dx, y, z * SIZE + dz)), y);
    }

    @Override public String toString() { return "chunk (" + x + ", " + z + ")"; }
}
