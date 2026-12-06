package worldline.b173server;

import worldline.api.RemoteChunkObservation;
import worldline.api.RemoteChunkSnapshot;

/**
 * Copies a partial Packet51 sub-volume into a cached full chunk. The server sends one when ten or
 * more blocks of one chunk change in one tick; it carries ids, metadata and both light planes.
 */
final class B173ChunkRegionMerge {
    private B173ChunkRegionMerge() {}

    /** True when the region lies inside one 16x128x16 chunk column. */
    static boolean fits(RemoteChunkObservation region) {
        int localX = Math.floorMod(region.x(), 16), localZ = Math.floorMod(region.z(), 16);
        return region.y() >= 0 && region.y() + region.height() <= 128
                && localX + region.width() <= 16 && localZ + region.depth() <= 16;
    }

    static RemoteChunkSnapshot merge(RemoteChunkSnapshot chunk, RemoteChunkSnapshot region) {
        RemoteChunkObservation part = region.observation();
        int baseX = Math.floorMod(part.x(), 16), baseZ = Math.floorMod(part.z(), 16);
        int volume = 16 * 128 * 16;
        byte[] ids = new byte[volume], data = new byte[volume / 2];
        byte[] block = new byte[volume / 2], sky = new byte[volume / 2];
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y < 128; y++) {
                    int rx = x - baseX, ry = y - part.y(), rz = z - baseZ;
                    boolean inside = rx >= 0 && rx < part.width() && ry >= 0 && ry < part.height()
                            && rz >= 0 && rz < part.depth();
                    RemoteChunkSnapshot source = inside ? region : chunk;
                    int sx = inside ? rx : x, sy = inside ? ry : y, sz = inside ? rz : z;
                    int index = (x * 16 + z) * 128 + y;
                    worldline.api.BlockState state = source.blockAt(sx, sy, sz);
                    ids[index] = (byte) state.legacyId();
                    nibble(data, index, state.metadata());
                    nibble(block, index, source.blockLightAt(sx, sy, sz));
                    nibble(sky, index, source.skyLightAt(sx, sy, sz));
                }
        return new RemoteChunkSnapshot(chunk.observation(), ids, data, block, sky);
    }

    private static void nibble(byte[] values, int index, int value) {
        int pair = values[index >> 1] & 255;
        values[index >> 1] = (byte) ((index & 1) == 0 ? pair & 240 | value : pair & 15 | value << 4);
    }
}
