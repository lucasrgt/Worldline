package worldline.b173;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.src.Block;
import net.minecraft.src.Chunk;
import net.minecraft.src.IChunkProvider;
import net.minecraft.src.World;
import worldline.api.ItemCensus;

/** Counts loaded non-air block IDs in a chunk window around the player. */
final class B173Blocks {
    private static final int RADIUS = 4;
    private static final int SIDE = 16, HEIGHT = 128;

    private B173Blocks() {}

    static ItemCensus census(World world, int chunkX, int chunkZ) {
        Set<Long> chunks = new HashSet<>();
        for (int x = chunkX - RADIUS; x <= chunkX + RADIUS; x++)
            for (int z = chunkZ - RADIUS; z <= chunkZ + RADIUS; z++) chunks.add((long) x << 32 | z & 0xFFFFFFFFL);
        return inChunks(world, chunks);
    }

    static ItemCensus inChunks(World world, Set<Long> chunks) {
        if (world == null || chunks == null) throw new NullPointerException("chunks");
        int[] counts = new int[Block.blocksList.length];
        IChunkProvider provider = world.getIChunkProvider();
        for (Long packed : chunks) {
            long key = packed.longValue();
            int x = (int) (key >> 32);
            int z = (int) key;
            if (provider.chunkExists(x, z)) count(world.getChunkFromChunkCoords(x, z), counts);
        }
        ItemCensus census = ItemCensus.empty();
        for (int id = 1; id < counts.length; id++) {
            if (counts[id] > 0) census = census.plus(id, counts[id]);
        }
        return census;
    }

    /** The chunks of StationAPI keep no array of bytes: they answer block by block. */
    private static void count(Chunk chunk, int[] counts) {
        if (chunk.blocks != null && chunk.blocks.length > 0) {
            for (int index = 0; index < chunk.blocks.length; index++) counts[chunk.blocks[index] & 255]++;
            return;
        }
        for (int x = 0; x < SIDE; x++)
            for (int z = 0; z < SIDE; z++)
                for (int y = 0; y < HEIGHT; y++) counts[chunk.getBlockID(x, y, z)]++;
    }
}
