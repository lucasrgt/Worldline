package org.lazuria.playtest.vanilla;

import java.util.Locale;
import worldline.api.BlockState;
import org.lazuria.playtest.BlockType;
import org.lazuria.playtest.ItemType;

/**
 * The vanilla Beta 1.7.3 blocks, by the names of the block census
 * ({@code census/functional/b1.7.3/subjects.tsv}); {@code WATER} and {@code LAVA} are the still ones.
 * Every block is also the item with its id.
 */
public enum Blocks implements BlockType, ItemType {
    AIR(0), STONE(1), GRASS(2), DIRT(3), COBBLESTONE(4), WOOD_PLANKS(5), SAPLING(6), BEDROCK(7),
    FLOWING_WATER(8), WATER(9), FLOWING_LAVA(10), LAVA(11), SAND(12), GRAVEL(13), GOLD_ORE(14), IRON_ORE(15),
    COAL_ORE(16), LOG(17), LEAVES(18), SPONGE(19), GLASS(20), LAPIS_ORE(21), LAPIS_BLOCK(22), DISPENSER(23),
    SANDSTONE(24), NOTE_BLOCK(25), BED(26), POWERED_RAIL(27), DETECTOR_RAIL(28), STICKY_PISTON(29),
    COBWEB(30), TALL_GRASS(31), DEAD_BUSH(32), PISTON(33), PISTON_HEAD(34), WOOL(35), MOVING_PISTON(36),
    DANDELION(37), ROSE(38), BROWN_MUSHROOM(39), RED_MUSHROOM(40), GOLD_BLOCK(41), IRON_BLOCK(42),
    DOUBLE_SLAB(43), SLAB(44), BRICKS(45), TNT(46), BOOKSHELF(47), MOSSY_COBBLESTONE(48), OBSIDIAN(49),
    TORCH(50), FIRE(51), MOB_SPAWNER(52), WOOD_STAIRS(53), CHEST(54), REDSTONE_WIRE(55), DIAMOND_ORE(56),
    DIAMOND_BLOCK(57), CRAFTING_TABLE(58), CROPS(59), FARMLAND(60), FURNACE(61), LIT_FURNACE(62),
    STANDING_SIGN(63), WOODEN_DOOR(64), LADDER(65), RAIL(66), COBBLESTONE_STAIRS(67), WALL_SIGN(68),
    LEVER(69), STONE_PRESSURE_PLATE(70), IRON_DOOR(71), WOODEN_PRESSURE_PLATE(72), REDSTONE_ORE(73),
    GLOWING_REDSTONE_ORE(74), REDSTONE_TORCH_OFF(75), REDSTONE_TORCH_ON(76), STONE_BUTTON(77), SNOW_LAYER(78),
    ICE(79), SNOW_BLOCK(80), CACTUS(81), CLAY(82), SUGAR_CANE(83), JUKEBOX(84), FENCE(85), PUMPKIN(86),
    NETHERRACK(87), SOUL_SAND(88), GLOWSTONE(89), PORTAL(90), JACK_O_LANTERN(91), CAKE(92), REPEATER_OFF(93),
    REPEATER_ON(94), LOCKED_CHEST(95), TRAPDOOR(96);

    /** Block ids are contiguous from air. */
    private static final Blocks[] BY_ID = values();
    /** What the keys of the vanilla game start with. */
    public static final String NAMESPACE = "b1.7.3:";
    private final int legacyId;

    Blocks(int legacyId) { this.legacyId = legacyId; }

    @Override public String key() { return NAMESPACE + name().toLowerCase(Locale.ROOT); }
    @Override public int legacyId() { return legacyId; }
    @Override public String toString() { return key(); }

    /** The vanilla block with this id, or null. */
    public static Blocks byId(int legacyId) {
        return legacyId >= 0 && legacyId < BY_ID.length ? BY_ID[legacyId] : null;
    }

    /** The vanilla block with this key, such as {@code b1.7.3:chest}, or null. */
    public static Blocks find(String key) {
        for (Blocks block : BY_ID) if (block.key().equals(key)) return block;
        return null;
    }

    /** The key of a vanilla block, such as {@code b1.7.3:stone}, or the ids of any other. */
    public static String keyOf(BlockState state) {
        Blocks known = state == null ? null : byId(state.legacyId());
        return known == null ? describe(state) : known.key();
    }

    /** A block state as {@code b1.7.3:lit_furnace [62:3]}, or {@code [62:3]} for any other id. */
    public static String describe(BlockState state) {
        if (state == null) return "null";
        Blocks known = byId(state.legacyId());
        String ids = "[" + state.legacyId() + ":" + state.metadata() + "]";
        return known == null ? ids : known.key() + " " + ids;
    }
}
