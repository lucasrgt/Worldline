package worldline.b173server;

import worldline.api.BlockPosition;
import worldline.api.PlayerPose;
import worldline.api.RemoteIncomingHit;
import worldline.api.RemoteInventoryView;
import worldline.api.RemoteMobMovement;
import worldline.api.RemoteMobSpawn;

/** Reusable Packet24 spider take, leap-toward-actor, and Packet8 touch boundary. */
public final class B173SpiderLeapAccess {
    public static final int TYPE = 52, GOLDEN = 322, CAP = 9;

    private B173SpiderLeapAccess() {}

    public static RemoteMobSpawn near(B173WireClient actor, BlockPosition spawner) {
        for (int n = 0; n < 32; n++) {
            RemoteMobSpawn spawn = actor.awaitMobSpawn(TYPE);
            double dx = spawn.x() - (spawner.x() + 0.5D), dz = spawn.z() - (spawner.z() + 0.5D);
            if (Math.abs(dx) <= 3.2D && Math.abs(dz) <= 3.2D && Math.abs(spawn.y() - spawner.y()) <= 2.5D
                    && spawn.legacyType() == TYPE && spawn.entityId() != actor.state().entityId())
                return spawn;
        }
        throw new IllegalStateException("nearby spider type 52 absent");
    }

    public static void step(B173WireClient actor, double x, double y, double z, double reach) {
        for (int n = 0; n < 16; n++) {
            PlayerPose here = actor.moveAndObserve(0D, 0D, 0D, 1).resulting();
            double dx = x - here.x(), dy = y - here.y(), dz = z - here.z();
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist <= reach) return;
            double scale = Math.min(1D, CAP / dist);
            actor.moveAndObserve(dx * scale, dy * scale, dz * scale, 2);
        }
    }

    public static RemoteIncomingHit leapAndHurt(B173WireClient actor, RemoteMobSpawn spider, BlockPosition spawner) {
        int entity = spider.entityId();
        double x = spider.x(), z = spider.z();
        boolean leaped = false;
        RemoteIncomingHit hit = null;
        B173MobTracker mobs = actor.channel().inbound().mobs();
        for (int n = 0; n < 320; n++) {
            PlayerPose here = actor.moveAndObserve(0D, 0D, 0D, 1).resulting();
            RemoteMobMovement move;
            while ((move = mobs.takeMovement(entity)) != null) {
                x = move.toX(); z = move.toZ();
                double before = hypot(move.fromX() - here.x(), move.fromZ() - here.z());
                double after = hypot(move.toX() - here.x(), move.toZ() - here.z());
                int rise = move.toFixedY() - move.fromFixedY();
                if (rise >= 4 && after + 0.05D < before && (move.packetId() == 31 || move.packetId() == 33))
                    leaped = true;
            }
            int health = actor.health();
            if (health == 0) throw new IllegalStateException("actor died during spider leap");
            if (hit == null && health >= 1 && health < 20) hit = takeHit(actor, health);
            if (leaped && hit != null) return hit;
            if (hit != null && health <= 14) heal(actor);
            if (!leaped) hold(actor, here, spawner, x, z);
            else if (hit == null && hypot(x - here.x(), z - here.z()) > 1.2D)
                stepOne(actor, here, spawner, clamp(x, spawner.x() - 1.8D, spawner.x() + 2.8D),
                        clamp(z, spawner.z() - 1.8D, spawner.z() + 2.8D));
        }
        if (!leaped) throw new IllegalStateException("spider leap toward actor absent");
        if (hit != null) return hit;
        for (int n = 0; n < 40; n++) {
            int health = actor.health();
            if (health == 0) throw new IllegalStateException("actor died during spider leap");
            if (health < 20) return takeHit(actor, health);
            actor.sustainTicks(1);
        }
        throw new IllegalStateException("spider Packet8 touch absent after leap");
    }

    public static void heal(B173WireClient actor) {
        if (actor.health() == 0) throw new IllegalStateException("actor died during spider leap");
        for (int step = 0; step < 7; step++) actor.moveAndObserve(0D, 0.8D, 0D, 1);
        int health = actor.health();
        if (health == 0) throw new IllegalStateException("actor died during spider leap");
        if (health >= 20) return;
        int food = find(actor.inventory(), GOLDEN);
        if (food < 36) throw new IllegalStateException("golden apple 322 lost");
        actor.selectHeldSlot(food - 36);
        actor.useSelectedItemInAir();
        if (actor.awaitHealth(20) != 20) throw new IllegalStateException("golden apple 322 heal drift");
    }

    private static RemoteIncomingHit takeHit(B173WireClient actor, int expected) {
        RemoteIncomingHit hit = actor.awaitIncomingHit(expected);
        if (hit.healthBefore() <= hit.healthAfter() || hit.damage() < 1)
            throw new IllegalStateException("spider Packet8 touch drift");
        return hit;
    }

    private static void hold(B173WireClient actor, PlayerPose here, BlockPosition spawner, double sx, double sz) {
        double dx = here.x() - sx, dz = here.z() - sz, dist = Math.sqrt(dx * dx + dz * dz);
        if (dist >= 2.6D && dist <= 5.2D) return;
        double minX = spawner.x() - 1.8D, maxX = spawner.x() + 2.8D;
        double minZ = spawner.z() - 1.8D, maxZ = spawner.z() + 2.8D;
        double tx = sx < spawner.x() + 0.5D ? maxX : minX;
        double tz = sz < spawner.z() + 0.5D ? maxZ : minZ;
        if (dist > 5.2D) {
            double scale = 4.0D / dist;
            tx = clamp(sx + dx * scale, minX, maxX);
            tz = clamp(sz + dz * scale, minZ, maxZ);
        }
        stepOne(actor, here, spawner, tx, tz);
    }

    private static void stepOne(B173WireClient actor, PlayerPose here, BlockPosition spawner, double tx, double tz) {
        double dx = tx - here.x(), dy = spawner.y() - here.y(), dz = tz - here.z(), dist = hypot(dx, dz);
        double my = Math.abs(dy) > 0.05D ? Math.max(-0.5D, Math.min(0.5D, dy)) : 0D;
        if (dist <= 0.4D) { if (my != 0D) actor.moveAndObserve(0D, my, 0D, 1); return; }
        double s = Math.min(1D, 0.7D / dist), mx = dx * s, mz = dz * s;
        double nx = here.x() + mx, nz = here.z() + mz;
        boolean hitSpawner = nx >= spawner.x() - 0.35D && nx <= spawner.x() + 1.35D
                && nz >= spawner.z() - 0.35D && nz <= spawner.z() + 1.35D;
        if (!hitSpawner) actor.moveAndObserve(mx, my, mz, 1);
        else if (Math.abs(dx) >= Math.abs(dz))
            actor.moveAndObserve(0D, my, here.z() < spawner.z() + 0.5D ? -0.7D : 0.7D, 1);
        else actor.moveAndObserve(here.x() < spawner.x() + 0.5D ? -0.7D : 0.7D, my, 0D, 1);
    }

    private static int find(RemoteInventoryView view, int id) {
        for (int slot = 36; slot <= 44; slot++)
            if (!view.slot(slot).empty() && view.slot(slot).item().legacyId() == id) return slot;
        return -1;
    }

    private static double hypot(double x, double z) { return Math.sqrt(x * x + z * z); }
    private static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }
}
