package org.lazuria.playtest.vanilla;

import java.util.EnumMap;
import java.util.Map;

/** What the metadata of each vanilla block that faces a direction becomes when the block turns. */
public final class Turns {
    /** The metadata after a quarter turn clockwise, by the metadata before it. */
    private static final int[] STAIRS = {2, 3, 1, 0}, ON_WALL = {0, 3, 4, 2, 1, 5}, LEVER = {0, 3, 4, 2, 1, 6, 5},
            FACE = {0, 1, 5, 4, 2, 3}, RAIL = {1, 0, 5, 4, 2, 3, 7, 8, 9, 6}, STRAIGHT_RAIL = {1, 0, 5, 4, 2, 3},
            TRAPDOOR = {3, 2, 0, 1}, QUARTERS = {1, 2, 3, 0};
    private static final int[] SIGN = {4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 0, 1, 2, 3};
    private static final Map<Blocks, int[]> TABLES = new EnumMap<>(Blocks.class);

    static {
        add(STAIRS, Blocks.WOOD_STAIRS, Blocks.COBBLESTONE_STAIRS);
        add(ON_WALL, Blocks.TORCH, Blocks.REDSTONE_TORCH_OFF, Blocks.REDSTONE_TORCH_ON, Blocks.STONE_BUTTON);
        add(LEVER, Blocks.LEVER);
        add(FACE, Blocks.LADDER, Blocks.WALL_SIGN, Blocks.FURNACE, Blocks.LIT_FURNACE, Blocks.DISPENSER,
                Blocks.PISTON, Blocks.STICKY_PISTON, Blocks.PISTON_HEAD, Blocks.MOVING_PISTON);
        add(RAIL, Blocks.RAIL);
        add(STRAIGHT_RAIL, Blocks.POWERED_RAIL, Blocks.DETECTOR_RAIL);
        add(TRAPDOOR, Blocks.TRAPDOOR);
        add(QUARTERS, Blocks.WOODEN_DOOR, Blocks.IRON_DOOR, Blocks.REPEATER_OFF, Blocks.REPEATER_ON, Blocks.BED,
                Blocks.PUMPKIN, Blocks.JACK_O_LANTERN);
        add(SIGN, Blocks.STANDING_SIGN);
    }

    private Turns() {}

    private static void add(int[] table, Blocks... blocks) { for (Blocks block : blocks) TABLES.put(block, table); }

    /**
     * The metadata of a block after {@code quarters} quarter turns clockwise. The bits that do not say a
     * direction stay, such as open, powered or the delay of a repeater; so does any other block.
     */
    public static int metadata(int legacyId, int metadata, int quarters) {
        Blocks block = Blocks.byId(legacyId);
        int[] table = block == null ? null : TABLES.get(block);
        if (table == null) return metadata;
        int mask = table.length <= 4 ? 3 : table.length <= 8 ? 7 : 15;
        int direction = metadata & mask;
        for (int turn = 0; turn < (quarters & 3); turn++) if (direction < table.length) direction = table[direction];
        return metadata & ~mask | direction;
    }
}
