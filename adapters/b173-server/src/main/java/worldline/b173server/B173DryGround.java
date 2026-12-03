package worldline.b173server;

import worldline.api.BlockFace;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.MovementOutcome;
import worldline.api.PlayerPose;
import worldline.api.RemoteChunkSnapshot;
import worldline.api.RemoteWorldView;
import worldline.api.ResolvedMovementMultiplayerSession;

/** Deterministic near-origin dry-ground locator and vertical settle helper for /give smokes. */
public final class B173DryGround {
    private static final int[][] CHUNK_OFFSETS = {
        {0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1},
        {1, 1}, {1, -1}, {-1, 1}, {-1, -1},
        {2, 0}, {-2, 0}, {0, 2}, {0, -2}
    };

    private B173DryGround() { }

    /** Moves from a seeded sky spawn onto a dry solid cell near chunk 0:0 with open headroom. */
    public static PlayerPose settle(ResolvedMovementMultiplayerSession client) {
        BlockPosition dry = findDryGround(client);
        PlayerPose here = client.moveAndObserve(0D, 0D, 0D, 1).resulting();
        double tx = dry.x() + 0.5D, tz = dry.z() + 0.5D;
        for (int step = 0; step < 32 && Math.hypot(tx - here.x(), tz - here.z()) > 0.25D; step++) {
            double dx = tx - here.x(), dz = tz - here.z(), d = Math.hypot(dx, dz);
            double scale = Math.min(1D, 3.0D / d);
            here = client.moveAndObserve(dx * scale, 0D, dz * scale, 1).resulting();
        }
        MovementOutcome settled = null;
        for (int step = 0; step < 100; step++) {
            settled = client.moveAndObserve(0D, -1D, 0D, 2);
            if (settled.corrected()) {
                return settled.resulting();
            }
        }
        throw new IllegalStateException("ground settlement correction absent");
    }

    /** Returns a nearby solid support block whose UP neighbor is replaceable around {@code pose}. */
    public static BlockPosition nearbyPlacement(RemoteWorldView view, PlayerPose pose) {
        int x = (int) Math.floor(pose.x()), y = (int) Math.floor(pose.y()), z = (int) Math.floor(pose.z());
        for (int radius = 2; radius <= 5; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == radius) {
                        for (int dy = 3; dy >= -5; dy--) {
                            BlockPosition support = new BlockPosition(x + dx, y + dy, z + dz);
                            BlockPosition target = BlockFace.UP.adjacent(support);
                            try {
                                if (support.y() >= 0 && target.y() < 128
                                        && view.blockAt(support.x(), support.y(), support.z()).legacyId() != 0
                                        && replaceable(view.blockAt(target.x(), target.y(), target.z()))) {
                                    return support;
                                }
                            } catch (IllegalArgumentException absent) {
                            }
                        }
                    }
                }
            }
        }
        throw new IllegalStateException("nearby placement support absent");
    }

    /** Returns true when a remote block state is air, liquid, or snow layer that placement replaces. */
    public static boolean replaceable(BlockState state) {
        int id = state.legacyId();
        return id == 0 || id == 8 || id == 9 || id == 78;
    }

    private static BlockPosition findDryGround(ResolvedMovementMultiplayerSession client) {
        BlockPosition fallback = null;
        for (int[] offset : CHUNK_OFFSETS) {
            RemoteChunkSnapshot chunk = client.awaitRemoteChunk(offset[0], offset[1]).chunkAt(offset[0], offset[1]);
            BlockPosition candidate = dryCell(chunk, offset[0], offset[1], true);
            if (candidate != null) {
                return candidate;
            }
            if (fallback == null) {
                fallback = dryCell(chunk, offset[0], offset[1], false);
            }
        }
        if (fallback != null) {
            return fallback;
        }
        throw new IllegalStateException("dry ground cell near chunk 0:0 absent");
    }

    private static BlockPosition dryCell(RemoteChunkSnapshot chunk, int cx, int cz, boolean requireFlat) {
        for (int x = 2; x <= 13; x++) {
            for (int z = 2; z <= 13; z++) {
                for (int y = 120; y >= 50; y--) {
                    int id = chunk.blockAt(x, y, z).legacyId();
                    if (solid(id) && clearAbove(chunk, x, y, z, 6)) {
                        if (!requireFlat || flatSurface(chunk, x, y, z)) {
                            return new BlockPosition(cx * 16 + x, y, cz * 16 + z);
                        }
                        break;
                    }
                }
            }
        }
        return null;
    }

    private static boolean flatSurface(RemoteChunkSnapshot chunk, int cx, int cy, int cz) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!solid(chunk.blockAt(cx + dx, cy, cz + dz).legacyId())
                        || chunk.blockAt(cx + dx, cy + 1, cz + dz).legacyId() != 0) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean clearAbove(RemoteChunkSnapshot chunk, int x, int y, int z, int height) {
        for (int dy = 1; dy <= height; dy++) {
            if (chunk.blockAt(x, y + dy, z).legacyId() != 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean solid(int id) {
        return id != 0 && id != 6 && id != 8 && id != 9 && id != 10 && id != 11 && id != 18
                && id != 31 && id != 37 && id != 38 && id != 39 && id != 40
                && id != 51 && id != 78 && id != 81 && id != 83;
    }
}
