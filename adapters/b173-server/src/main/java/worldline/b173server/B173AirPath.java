package worldline.b173server;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import worldline.api.BlockPosition;
import worldline.api.PlayerPose;
import worldline.api.RemoteWorldView;

/** Collision-free BFS path stepper over decoded RemoteWorldView air columns. */
final class B173AirPath {
    private static final int[][] DIRS = {
        {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}
    };

    private B173AirPath() { }

    static void moveNear(B173WireClient actor, double tx, double ty, double tz, double reach) {
        PlayerPose here = actor.moveAndObserve(0D, 0D, 0D, 1).resulting();
        if (dist(here, tx, ty, tz) <= reach) return;
        RemoteWorldView world = actor.awaitRemoteChunk(
                Math.floorDiv((int) Math.floor(here.x()), 16),
                Math.floorDiv((int) Math.floor(here.z()), 16));
        BlockPosition start = cell(here), goal = new BlockPosition(
                (int) Math.floor(tx), (int) Math.floor(ty), (int) Math.floor(tz));
        BlockPosition[] path = bfs(world, start, goal, reach);
        if (path == null) {
            directStep(actor, tx, ty, tz, reach);
            return;
        }
        for (int i = 1; i < path.length; i++) {
            here = stepToward(actor, here, path[i].x() + 0.5D, path[i].y(), path[i].z() + 0.5D);
            if (dist(here, tx, ty, tz) <= reach) return;
        }
    }

    private static BlockPosition[] bfs(RemoteWorldView world, BlockPosition start,
            BlockPosition goal, double reach) {
        Map<BlockPosition, BlockPosition> prev = new HashMap<>();
        Queue<BlockPosition> queue = new ArrayDeque<>();
        queue.add(start);
        prev.put(start, null);
        BlockPosition best = null;
        while (!queue.isEmpty() && prev.size() < 2048) {
            BlockPosition cur = queue.poll();
            if (Math.hypot(Math.hypot(cur.x() + 0.5D - (goal.x() + 0.5D), cur.y() - goal.y()),
                    cur.z() + 0.5D - (goal.z() + 0.5D)) <= reach) {
                best = cur;
                break;
            }
            for (int[] d : DIRS) {
                BlockPosition next = new BlockPosition(cur.x() + d[0], cur.y() + d[1], cur.z() + d[2]);
                if (prev.containsKey(next) || !near(start, next) || !standable(world, next)) continue;
                prev.put(next, cur);
                queue.add(next);
            }
        }
        if (best == null) return null;
        int len = 0;
        for (BlockPosition p = best; p != null; p = prev.get(p)) len++;
        BlockPosition[] path = new BlockPosition[len];
        for (BlockPosition p = best; p != null; p = prev.get(p)) path[--len] = p;
        return path;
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

    private static void directStep(B173WireClient actor, double tx, double ty, double tz, double reach) {
        for (int n = 0; n < 16; n++) {
            PlayerPose here = actor.moveAndObserve(0D, 0D, 0D, 1).resulting();
            double dx = tx - here.x(), dy = ty - here.y(), dz = tz - here.z();
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d <= reach) return;
            double scale = Math.min(1D, 1.5D / d);
            actor.moveAndObserve(dx * scale, dy * scale, dz * scale, 1);
        }
    }

    private static boolean standable(RemoteWorldView world, BlockPosition p) {
        if (p.y() < 1 || p.y() > 125) return false;
        try {
            return world.blockAt(p.x(), p.y(), p.z()).legacyId() == 0
                    && world.blockAt(p.x(), p.y() + 1, p.z()).legacyId() == 0;
        } catch (IllegalArgumentException unloaded) {
            return false;
        }
    }

    private static boolean near(BlockPosition s, BlockPosition p) {
        return Math.abs(p.x() - s.x()) <= 10 && Math.abs(p.y() - s.y()) <= 6
                && Math.abs(p.z() - s.z()) <= 10;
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
