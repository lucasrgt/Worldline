package net.minecraft.src;

import java.util.Arrays;
import java.util.Random;

/**
 * {@code @ TICK fault part borders}: the outermost layers and columns of the world, where no script can put
 * its player. It writes past the edge, empties one column of land down to layer 0 and fills another with
 * water, then asks the map, the path finder, the trees and the snow what they make of it.
 */
final class ClientstepPartBorders {
  private static final int HOLLOW = 3; // the emptied chunk; its neighbour to the east holds two layers of water
  private static final int MIDDLE = HOLLOW * 16 + 8;

  private ClientstepPartBorders() {
  }

  static String apply(net.minecraft.client.Minecraft mc) {
    World world = mc.theWorld;
    return edge(world) + " map=" + map(world) + " path=" + path(world, 1) + path(world, 0) + " trees="
        + trees(world) + " snow=" + snow(world);
  }

  private static String edge(World world) {
    int[][] cells = {{-32000001, 64, 0}, {32000001, 64, 0}, {0, 64, -32000001}, {0, 64, 32000001}, {0, -1, 0},
        {0, 128, 0}};
    StringBuilder out = new StringBuilder("edge=");
    for (int[] at : cells) {
      out.append(world.setBlock(at[0], at[1], at[2], 1) ? 1 : 0);
      out.append(world.setBlockMetadata(at[0], at[1], at[2], 1) ? 1 : 0);
      world.setBlockMetadataWithNotify(at[0], at[1], at[2], 1);
    }
    ChunkCache cache = new ChunkCache(world, 0, 0, 0, 1, 127, 1);
    return out.append(cache.getBlockMetadata(0, -1, 0)).append(cache.getBlockMetadata(0, 128, 0)).toString();
  }

  private static String map(World world) {
    Chunk hollow = world.getChunkFromChunkCoords(HOLLOW, HOLLOW);
    Arrays.fill(hollow.blocks, (byte) 0);
    hollow.func_1024_c();
    Chunk pool = world.getChunkFromChunkCoords(HOLLOW + 1, HOLLOW);
    for (int index = 0; index < pool.blocks.length; index++)
      pool.blocks[index] = (byte) ((index & 127) < 2 ? Block.waterStill.blockID : 0);
    pool.func_1024_c();
    MapData map = new MapData("map_part");
    map.field_28180_b = map.field_28179_c = MIDDLE;
    Entity holder = pig(world, 64);
    for (int turn = 0; turn < 16; turn++) // one call draws every sixteenth column
      Item.mapItem.func_28011_a(world, holder, map);
    return Integer.toHexString(Arrays.hashCode(map.field_28176_f));
  }

  private static Entity pig(World world, int y) {
    Entity pig = new EntityPig(world);
    pig.setPosition(MIDDLE + 0.5D, y, MIDDLE + 0.5D);
    return pig;
  }

  private static String path(World world, int y) {
    ChunkCache cache = new ChunkCache(world, MIDDLE - 8, 0, MIDDLE - 8, MIDDLE + 8, 8, MIDDLE + 8);
    PathEntity path = new Pathfinder(cache).createEntityPathTo(pig(world, y), MIDDLE + 3, y, MIDDLE + 3, 16F);
    return path == null ? "-" : Integer.toString(path.pathLength);
  }

  private static String trees(World world) {
    StringBuilder out = new StringBuilder();
    out.append(new WorldGenForest().generate(world, new Random(1L), 8, 0, 8) ? 1 : 0);
    for (int y = 118; y <= 121; y++) // a trunk of 6 to 9 blocks whose crown would touch layer 128
      for (long seed = 1L; seed <= 8L; seed++)
        out.append(new WorldGenTaiga2().generate(world, new Random(seed), 8, y, 8) ? 1 : 0);
    return out.toString();
  }

  /** Stone in the top layer of a cold world: the snow would lie above the world. */
  private static int snow(World world) {
    WorldChunkManager before = world.worldProvider.worldChunkMgr;
    world.worldProvider.worldChunkMgr = new WorldChunkManagerHell(BiomeGenBase.taiga, 0D, 0D);
    top(world, Block.stone.blockID);
    for (int turn = 0; turn < 8; turn++)
      world.updateBlocksAndPlayCaveSounds();
    top(world, 0);
    world.worldProvider.worldChunkMgr = before;
    return world.rand.nextInt(1 << 20);
  }

  private static void top(World world, int block) {
    for (int x = -64; x < 64; x++)
      for (int z = -64; z < 64; z++)
        world.getChunkFromBlockCoords(x, z).blocks[(x & 15) << 11 | (z & 15) << 7 | 127] = (byte) block;
  }
}
