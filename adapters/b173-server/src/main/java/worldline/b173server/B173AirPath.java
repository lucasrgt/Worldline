package worldline.b173server;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import worldline.api.BlockPosition;
import worldline.api.PlayerPose;
import worldline.api.RemoteWorldView;

/** Collision-free BFS path stepper with eye line-of-sight verification over RemoteWorldView. */
final class B173AirPath {
    private static final int[][] DIRS = {
        {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}
    };

    private B173AirPath() { }

    static void moveNear(B173WireClient actor, double tx, double ty, double tz, double reach) {
        PlayerPose here = actor.moveAndObserve(0D, 0D, 0D, 1).resulting();
        RemoteWorldView world = actor.awaitRemoteChunk(
                Math.floorDiv((int) Math.floor(here.x()), 16),
                Math.floorDiv((int) Math.floor(here.z()), 16));
        if (dist(here, tx, ty, tz) <= reach
                && clearSight(world, here.x(), here.y() + 1.62D, here.z(), tx, ty + 1.53D, tz)) {
            return;
        }
        BlockPosition[] path = bfs(world, cell(here), tx, ty, tz, reach);
        if (path == null) {
            return;
        }
        for (int i = 1; i < path.length; i++) {
            here = stepToward(actor, here, path[i].x() + 0.5D, path[i].y(), path[i].z() + 0.5D);
        }
    }

    private static int id(RemoteWorldView w, int x, int y, int z) {
        try { return w.blockAt(x, y, z).legacyId(); }
        catch (IllegalArgumentException e) { return -1; }
    }

    private static BlockPosition[] bfs(RemoteWorldView world, BlockPosition start,
            double tx, double ty, double tz, double reach) {
        Map<BlockPosition, BlockPosition> prev = new HashMap<>();
        Queue<BlockPosition> queue = new ArrayDeque<>();
        queue.add(start);
        prev.put(start, null);
        BlockPosition bestClear = null;
        double bestClearDist = 5.4D;
        while (!queue.isEmpty() && prev.size() < 4096) {
            BlockPosition cur = queue.poll();
            double cx = cur.x() + 0.5D, cy = cur.y(), cz = cur.z() + 0.5D;
            double d = Math.hypot(Math.hypot(cx - tx, cy - ty), cz - tz);
            if (d < bestClearDist && clearSight(world, cx, cy + 1.62D, cz, tx, ty + 1.53D, tz)) {
                bestClear = cur;
                bestClearDist = d;
                if (d <= reach) break;
            }
            for (int[] dir : DIRS) {
                BlockPosition next = new BlockPosition(
                        cur.x() + dir[0], cur.y() + dir[1], cur.z() + dir[2]);
                if (prev.containsKey(next) || !near(start, next) || !standable(world, next)) {
                    continue;
                }
                prev.put(next, cur);
                queue.add(next);
            }
        }
        if (bestClear == null) return null;
        int len = 0;
        for (BlockPosition p = bestClear; p != null; p = prev.get(p)) len++;
        BlockPosition[] path = new BlockPosition[len];
        for (BlockPosition p = bestClear; p != null; p = prev.get(p)) path[--len] = p;
        return path;
    }

    private static boolean clearSight(RemoteWorldView world,
            double x0, double y0, double z0, double x1, double y1, double z1) {
        for (int step = 1; step <= 11; step++) {
            double t = step / 12.0D;
            int bx = (int) Math.floor(x0 + (x1 - x0) * t);
            int by = (int) Math.floor(y0 + (y1 - y0) * t);
            int bz = (int) Math.floor(z0 + (z1 - z0) * t);
            if (id(world, bx, by, bz) != 0) return false;
        }
        return true;
    }

    private static PlayerPose stepToward(B173WireClient actor, PlayerPose here,
            double tx, double ty, double tz) {
        for (int s = 0; s < 3 && dist(here, tx, ty, tz) > 0.05D; s++) {
            double dx = tx - here.x(), dy = ty - here.y(), dz = tz - here.z();
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double scale = Math.min(1D, 0.8D / d);
            here = actor.moveAndObserve(dx * scale, dy * scale, dz * scale, 1).resulting();
        }
        return here;
    }

    private static boolean standable(RemoteWorldView world, BlockPosition p) {
        return p.y() >= 1 && p.y() <= 125
                && id(world, p.x(), p.y(), p.z()) == 0
                && id(world, p.x(), p.y() + 1, p.z()) == 0;
    }

    private static boolean near(BlockPosition s, BlockPosition p) {
        return Math.abs(p.x() - s.x()) <= 14 && Math.abs(p.y() - s.y()) <= 14
                && Math.abs(p.z() - s.z()) <= 14;
    }

    private static BlockPosition cell(PlayerPose pose) {
        return new BlockPosition((int) Math.floor(pose.x()),
                (int) Math.floor(pose.y()), (int) Math.floor(pose.z()));
    }

    private static double dist(PlayerPose a, double tx, double ty, double tz) {
        double dx = tx - a.x(), dy = ty - a.y(), dz = tz - a.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
