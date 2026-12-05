package worldline.b173server;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import worldline.api.BlockFace;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.PlayerPose;
import worldline.api.RemoteInventoryView;
import worldline.api.RemoteMobDeath;
import worldline.api.RemoteMobMovement;
import worldline.api.RemoteMobSpawn;

/** Reusable Nether pigman anger fixture and Packet7/38 pursuit boundary. */
public final class B173PigmanAngerAccess {
    private B173PigmanAngerAccess() {}

    public static B173DedicatedServer server(Path jar, Path directory, int port, long seed, Duration timeout) {
        return B173DedicatedServer.netherMonsters(jar, directory, port, seed, timeout);
    }

    public static void retarget(Path directory, BlockPosition spawner) {
        B173SpawnerSeed.nether(directory, spawner, "PigZombie", false);
        B173SpawnerSeed.nether(directory, spawner, "PigZombie", true);
    }

    public static RemoteMobSpawn near(B173WireClient actor, int type, BlockPosition p) {
        for (int n = 0; n < 32; n++) {
            RemoteMobSpawn spawn = actor.awaitMobSpawn(type);
            double dx = spawn.x() - (p.x() + 0.5D), dz = spawn.z() - (p.z() + 0.5D);
            if (dx * dx + dz * dz <= 100D && Math.abs(spawn.y() - p.y()) <= 6D) return spawn;
        }
        throw new IllegalStateException("nearby type " + type + " absent");
    }

    public static void pad(B173WireClient actor, BlockPosition center) throws Exception {
        extend(actor, center, BlockFace.NORTH, 2);
        extend(actor, center, BlockFace.SOUTH, 2);
        for (int dz = -2; dz <= 2; dz++) {
            BlockPosition row = new BlockPosition(center.x(), center.y(), center.z() + dz);
            extend(actor, row, BlockFace.WEST, 2);
            extend(actor, row, BlockFace.EAST, 2);
        }
    }

    private static void extend(B173WireClient actor, BlockPosition p, BlockFace f, int n) throws Exception {
        for (int i = 0; i < n; i++) p = air(actor, f.adjacent(p)) ? place(actor, p, f, 87) : f.adjacent(p);
    }

    public static BlockPosition place(B173WireClient actor, BlockPosition support, BlockFace face, int id)
            throws Exception {
        BlockPosition target = face.adjacent(support);
        actor.placeHeldBlock(support, face);
        actor.awaitBlock(target, new BlockState(id, 0));
        return target;
    }

    public static BlockPosition second(B173WireClient actor, BlockPosition first) throws Exception {
        BlockFace[] faces = { BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST, BlockFace.NORTH };
        for (int i = 0; i < faces.length; i++) {
            if (air(actor, faces[i].adjacent(first))) return place(actor, first, faces[i], 52);
        }
        throw new IllegalStateException("no adjacent air for second pigman spawner");
    }

    public static void provoke(B173WireClient actor, RemoteMobSpawn struck, RemoteMobSpawn neighbor) {
        int hit = struck.entityId(), other = neighbor.entityId();
        boolean hurt = false;
        for (int attempt = 0; attempt < 3 && !hurt; attempt++) {
            close(actor, struck);
            strike(actor, hit);
            hurt = awaitHurt(actor, hit, attempt == 2);
        }
        if (!hurt) failHurt(actor, hit);
        if (peekDeath(actor, hit) != null || peekDeath(actor, other) != null)
            throw new IllegalStateException("pigman death after single Packet7");
        aggro(actor, other);
        if (peekDeath(actor, hit) != null || peekDeath(actor, other) != null)
            throw new IllegalStateException("pigman death during anger");
    }

    public static RemoteMobDeath peekDeath(B173WireClient client, int entity) {
        return client.channel().inbound().mobs().peekDeath(entity);
    }

    private static void strike(B173WireClient actor, int entity) {
        int health = actor.health();
        if (health == 0) throw new IllegalStateException("actor died during pigman anger");
        int sword = find(actor.inventory(), 276);
        if (sword < 36) throw new IllegalStateException("diamond sword lost");
        actor.selectHeldSlot(sword - 36);
        actor.attackMob(entity);
        actor.sustainTicks(10);
    }

    private static void aggro(B173WireClient actor, int other) {
        B173MobTracker mobs = actor.channel().inbound().mobs();
        for (int n = 0; n < 240; n++) {
            PlayerPose here = actor.moveAndObserve(0D, 0D, 0D, 1).resulting();
            if (actor.health() == 0) throw new IllegalStateException("actor died during pigman anger");
            if (actor.health() < 20) return;
            RemoteMobMovement m = mobs.takeMovement(other);
            if (m != null && dist(m.toX(), m.toZ(), here.x(), here.z()) + 0.15D
                    < dist(m.fromX(), m.fromZ(), here.x(), here.z())) return;
            double[] pos = mobs.position(other);
            if (n % 30 == 25 && pos != null) B173AirPath.moveNear(actor, pos[0], pos[1], pos[2], 3D);
        }
        throw new IllegalStateException("nearby pigman did not pursue or hurt the actor");
    }

    private static void close(B173WireClient actor, RemoteMobSpawn target) {
        B173MobTracker mobs = actor.channel().inbound().mobs();
        for (int attempt = 0; attempt < 3; attempt++) {
            double[] pos = mobs.position(target.entityId());
            double x = pos == null ? target.x() : pos[0];
            double y = pos == null ? target.y() : pos[1];
            double z = pos == null ? target.z() : pos[2];
            B173AirPath.moveNear(actor, x, y, z, 2.2D);
            pos = mobs.position(target.entityId());
            if (pos != null) { x = pos[0]; y = pos[1]; z = pos[2]; }
            PlayerPose here = actor.moveAndObserve(0D, 0D, 0D, 1).resulting();
            double dx = x - here.x(), dy = y - here.y(), dz = z - here.z();
            if (Math.sqrt(dx * dx + dy * dy + dz * dz) <= 5.4D) return;
        }
    }

    private static boolean awaitHurt(B173WireClient client, int entity, boolean fail) {
        B173PlayInbound inbound = client.channel().inbound();
        Thread pulse = inbound.pulse();
        long wait = fail ? inbound.timeoutNanos() : 1_000_000_000L;
        long deadline = System.nanoTime() + wait;
        try {
            for (int count = 0; count < 8192 && System.nanoTime() < deadline; count++) {
                try {
                    if (inbound.mobs().takeHurt(entity)) return true;
                    inbound.pumpOne();
                    if (inbound.mobs().takeHurt(entity)) return true;
                } catch (IOException error) {
                    throw new IllegalStateException("pigman Packet38 status 2 absent before deadline", error);
                }
            }
            if (fail) failHurt(client, entity);
            return false;
        } finally { B173Pulse.stop(pulse); }
    }

    private static void failHurt(B173WireClient client, int entity) {
        double[] pos = client.channel().inbound().mobs().position(entity);
        PlayerPose here = client.moveAndObserve(0D, 0D, 0D, 1).resulting();
        throw new IllegalStateException("pigman Packet38 status 2 absent before deadline"
                + " here=[" + here.x() + "," + here.y() + "," + here.z() + "]"
                + " pos=" + java.util.Arrays.toString(pos));
    }

    private static boolean air(B173WireClient actor, BlockPosition p) {
        return actor.awaitRemoteChunk(p.x() >> 4, p.z() >> 4).blockAt(p.x(), p.y(), p.z()).legacyId() == 0;
    }

    private static int find(RemoteInventoryView view, int id) {
        for (int slot = 36; slot <= 44; slot++)
            if (!view.slot(slot).empty() && view.slot(slot).item().legacyId() == id) return slot;
        return -1;
    }

    private static double dist(double x, double z, double ox, double oz) {
        double dx = x - ox, dz = z - oz;
        return Math.sqrt(dx * dx + dz * dz);
    }
}
