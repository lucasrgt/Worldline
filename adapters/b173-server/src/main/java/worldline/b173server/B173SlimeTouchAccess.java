package worldline.b173server;

import java.util.Random;
import worldline.api.PlayerPose;
import worldline.api.RemoteIncomingHit;
import worldline.api.RemoteInventoryView;
import worldline.api.RemoteMobMovement;
import worldline.api.RemoteMobSpawn;
import worldline.api.RemoteWorldView;

/** Reusable Packet24 slime take, metadata size, and AABB-contact boundary. */
public final class B173SlimeTouchAccess {
    public static final int TYPE = 55;

    private static final java.util.WeakHashMap<B173WireClient, long[]> CLOCK =
            new java.util.WeakHashMap<>();

    private B173SlimeTouchAccess() {}

    public static boolean slimeChunk(long seed, int cx, int cz) {
        Random random = new Random(seed + (long) (cx * cx * 0x4c1906) + (long) (cx * 0x5ac0db)
                + (long) (cz * cz) * 0x4307a7L + (long) (cz * 0x5f24f) ^ 987234911L);
        return random.nextInt(10) == 0;
    }

    public static RemoteWorldView waitChunk(B173WireClient client, int cx, int cz) {
        for (int n = 0; n < 60; n++) {
            client.sustainTicks(10);
            if (client.channel().inbound().cache().snapshot().containsChunk(cx, cz))
                return client.channel().inbound().cache().snapshot();
        }
        return client.awaitRemoteChunk(cx, cz);
    }

    public static RemoteMobSpawn huntNear(B173WireClient client, int seconds, double x, double y, double z) {
        for (int n = 0; n < seconds * 20; n++) {
            client.sustainTicks(1);
            RemoteMobSpawn spawn = client.channel().inbound().mobs().take(TYPE);
            if (ok(spawn, client)) {
                double dx = spawn.x() - x, dy = spawn.y() - y, dz = spawn.z() - z;
                if (dx * dx + dy * dy + dz * dz <= 25D) return spawn;
            }
        }
        throw new IllegalStateException("nearby Packet24 type 55 slime absent after " + seconds + "s");
    }

    public static RemoteMobSpawn pollNatural(B173WireClient client) {
        long[] state = CLOCK.computeIfAbsent(client, ignored -> new long[] {worldTime(client), 0L});
        if (state[1] <= 0L) {
            for (int wait = 0; wait < 200; wait++) {
                client.sustainTicks(1);
                RemoteMobSpawn spawn = client.channel().inbound().mobs().take(TYPE);
                if (ok(spawn, client)) return spawn;
                long now = worldTime(client);
                if (now > state[0]) {
                    state[1] += Math.min(now - state[0], 40L);
                    state[0] = now;
                    break;
                }
            }
            if (state[1] <= 0L) state[1] = 1L;
        }
        state[1]--;
        RemoteMobSpawn spawn = client.channel().inbound().mobs().take(TYPE);
        return ok(spawn, client) ? spawn : null;
    }

    private static long worldTime(B173WireClient client) {
        try { return client.channel().inbound().worldTime(); }
        catch (IllegalStateException absent) { return 0L; }
    }

    public static int size(B173WireClient client, RemoteMobSpawn spawn) {
        return client.channel().inbound().mobs().size(spawn.entityId());
    }

    private static boolean ok(RemoteMobSpawn spawn, B173WireClient client) {
        return spawn != null && spawn.legacyType() == TYPE && spawn.entityId() != client.state().entityId()
                && spawn.y() < 16D;
    }

    public static RemoteIncomingHit touch(B173WireClient client, RemoteMobSpawn spawn) {
        int before = client.health();
        if (before <= 0) throw new IllegalStateException("actor died before slime contact");
        double x = spawn.x(), y = spawn.y(), z = spawn.z();
        for (int n = 0; n < 24; n++) {
            close(client, x, y, z);
            client.sustainTicks(4);
            int after = client.health();
            if (after < before) return client.awaitIncomingHit(after);
            RemoteMobMovement move = client.channel().inbound().mobs().takeMovement(spawn.entityId());
            if (move != null) { x = move.toX(); y = move.toY(); z = move.toZ(); }
        }
        return null;
    }

    private static boolean free(RemoteWorldView view, double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        return view.blockAt(bx, by, bz).legacyId() == 0 && view.blockAt(bx, by + 1, bz).legacyId() == 0;
    }

    private static boolean boxFree(RemoteWorldView view, double x, double y, double z) {
        return free(view, x - 0.31D, y, z - 0.31D) && free(view, x + 0.31D, y, z - 0.31D)
                && free(view, x - 0.31D, y, z + 0.31D) && free(view, x + 0.31D, y, z + 0.31D);
    }

    public static void go(B173WireClient client, double x, double y, double z) {
        stepSafe(client, x, y, z, 32, 1.5D, 1);
    }

    private static void close(B173WireClient client, double x, double y, double z) {
        stepSafe(client, x, y, z, 12, 0.6D, 1);
    }

    private static void stepSafe(
            B173WireClient client, double x, double y, double z, int steps, double stopDist, int wait) {
        RemoteWorldView view = client.channel().inbound().cache().snapshot();
        for (int n = 0; n < steps; n++) {
            heal(client);
            PlayerPose here = client.moveAndObserve(0D, 0D, 0D, 1).resulting();
            double dx = x - here.x(), dy = y - here.y(), dz = z - here.z();
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist <= stopDist) return;
            double s = Math.min(1D, 0.65D / dist);
            double mx = dx * s, my = Math.max(-0.5D, Math.min(0.5D, dy * s)), mz = dz * s;
            if (boxFree(view, here.x() + mx, here.y() + my, here.z() + mz)) {
                client.moveAndObserve(mx, my, mz, wait);
            } else if (Math.abs(mx) > 0.05D && boxFree(view, here.x() + mx, here.y(), here.z())) {
                client.moveAndObserve(mx, 0D, 0D, wait);
            } else if (Math.abs(mz) > 0.05D && boxFree(view, here.x(), here.y(), here.z() + mz)) {
                client.moveAndObserve(0D, 0D, mz, wait);
            } else if (boxFree(view, here.x(), here.y(), here.z() + 0.65D)) {
                client.moveAndObserve(0D, 0D, 0.65D, wait);
            } else if (boxFree(view, here.x() + 0.65D, here.y(), here.z())) {
                client.moveAndObserve(0.65D, 0D, 0D, wait);
            } else {
                return;
            }
        }
    }

    private static void heal(B173WireClient client) {
        int health = client.health();
        if (health == 0) throw new IllegalStateException("actor died during slime touch");
        if (health > 16) return;
        int food = find(client.inventory(), 320);
        if (food < 36) return;
        client.selectHeldSlot(food - 36);
        client.useSelectedItemInAir();
        client.sustainTicks(5);
    }

    public static int find(RemoteInventoryView view, int id) {
        for (int slot = 36; slot <= 44; slot++)
            if (!view.slot(slot).empty() && view.slot(slot).item().legacyId() == id) return slot;
        return -1;
    }
}
