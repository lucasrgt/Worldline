package worldline.b173;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.minecraft.src.Block;
import net.minecraft.src.Chunk;
import net.minecraft.src.World;
import worldline.api.BlockPosition;
import worldline.api.BlockState;

/** Writes a structure as a save would hold it, and finds blocks outside a box. */
final class B173Structures {
    /** A block on a block on a wall needs three rounds; more never helps. */
    private static final int ROUNDS = 4, SIDE = 16, HEIGHT = 128;
    private static final int BUTTON = 77, STONE_PLATE = 70, WOODEN_PLATE = 72, DETECTOR_RAIL = 28, ACTIVE = 8;

    private B173Structures() {}

    static List<BlockPosition> build(World world, Map<BlockPosition, BlockState> blocks) {
        boolean remote = world.multiplayerWorld, editing = world.editingBlocks;
        world.multiplayerWorld = true; world.editingBlocks = true; // the game leaves such a world's blocks alone
        try {
            for (int round = 0; round < ROUNDS; round++)
                for (Map.Entry<BlockPosition, BlockState> block : blocks.entrySet())
                    put(world, block.getKey(), block.getValue(), round);
        } finally { world.multiplayerWorld = remote; world.editingBlocks = editing; }
        List<BlockPosition> refused = new ArrayList<>();
        for (Map.Entry<BlockPosition, BlockState> block : blocks.entrySet())
            if (!holds(world, block.getKey(), block.getValue())) refused.add(block.getKey());
        for (Map.Entry<BlockPosition, BlockState> block : blocks.entrySet())
            wake(world, block.getKey(), block.getValue());
        while (world.updatingLighting()) continue;
        return Collections.unmodifiableList(refused);
    }

    /** Full cubes in the first round, then what hangs on them; the block may have turned itself. */
    private static void put(World world, BlockPosition at, BlockState state, int round) {
        Block block = Block.blocksList[state.legacyId()];
        if (block == null && state.legacyId() != 0)
            throw new IllegalArgumentException("no block has the id " + state.legacyId());
        if (round == 0 && block != null && !block.renderAsNormalBlock()) return;
        if (world.getBlockId(at.x(), at.y(), at.z()) != state.legacyId())
            world.setBlockAndMetadata(at.x(), at.y(), at.z(), state.legacyId(), state.metadata());
        if (block == null) return;
        world.getBlockTileEntity(at.x(), at.y(), at.z());
        if (world.getBlockId(at.x(), at.y(), at.z()) == state.legacyId())
            world.setBlockMetadata(at.x(), at.y(), at.z(), state.metadata());
    }

    private static boolean holds(World world, BlockPosition at, BlockState state) {
        return world.getBlockId(at.x(), at.y(), at.z()) == state.legacyId()
                && world.getBlockMetadata(at.x(), at.y(), at.z()) == state.metadata();
    }

    /** Water flows, sand falls and wires carry power from the first tick on; a pressed button comes out. */
    private static void wake(World world, BlockPosition at, BlockState state) {
        int id = state.legacyId(), now = world.getBlockId(at.x(), at.y(), at.z());
        world.notifyBlocksOfNeighborChange(at.x(), at.y(), at.z(), id);
        if (now != 0) Block.blocksList[now].onNeighborBlockChange(world, at.x(), at.y(), at.z(), now);
        world.markBlockNeedsUpdate(at.x(), at.y(), at.z());
        boolean pressed = (id == STONE_PLATE || id == WOODEN_PLATE) && state.metadata() != 0
                || (id == BUTTON || id == DETECTOR_RAIL) && (state.metadata() & ACTIVE) != 0;
        if (pressed) world.scheduleBlockUpdate(at.x(), at.y(), at.z(), id, Block.blocksList[id].tickRate());
    }

    static List<BlockPosition> outside(World world, BlockPosition low, BlockPosition high) {
        List<BlockPosition> found = new ArrayList<>();
        for (long key : B173Chunks.loaded(world)) {
            Chunk chunk = world.getChunkFromChunkCoords((int) (key >> 32), (int) key);
            for (int column = 0; column < SIDE * SIDE; column++) for (int y = 0; y < HEIGHT; y++) {
                if (id(chunk, column, y) == 0) continue;
                int x = chunk.xPosition * SIDE + (column >> 4), z = chunk.zPosition * SIDE + (column & SIDE - 1);
                if (x < low.x() || x > high.x() || y < low.y() || y > high.y() || z < low.z() || z > high.z())
                    found.add(new BlockPosition(x, y, z));
            }
        }
        return found;
    }

    /** The chunks of StationAPI keep no array of bytes: they answer block by block. */
    private static int id(Chunk chunk, int column, int y) {
        return chunk.blocks != null && chunk.blocks.length > 0 ? chunk.blocks[column << 7 | y]
                : chunk.getBlockID(column >> 4, y, column & SIDE - 1);
    }
}
