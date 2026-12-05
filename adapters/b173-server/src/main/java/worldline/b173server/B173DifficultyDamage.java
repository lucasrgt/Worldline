package worldline.b173server;

import worldline.api.BlockPosition;
import worldline.api.PlayerPose;
import worldline.api.RemoteIncomingHit;
import worldline.api.RemoteMobSpawn;

/** Reusable nearby-zombie and bounded melee Packet8 observation. */
public final class B173DifficultyDamage {
    private B173DifficultyDamage() {}

    public static RemoteMobSpawn near(B173WireClient actor, BlockPosition spawner) {
        for (int count = 0; count < 32; count++) {
            RemoteMobSpawn spawn = actor.awaitMobSpawn(54);
            double dx = spawn.x() - (spawner.x() + 0.5D), dz = spawn.z() - (spawner.z() + 0.5D);
            if (dx * dx + dz * dz <= 36D && Math.abs(spawn.y() - spawner.y()) <= 3D) return spawn;
        }
        throw new IllegalStateException("nearby zombie type 54 absent");
    }

    public static RemoteIncomingHit strike(B173WireClient actor, RemoteMobSpawn zombie, BlockPosition station) {
        if (zombie.legacyType() != 54 || zombie.entityId() == actor.state().entityId())
            throw new IllegalArgumentException("invalid zombie strike subject");
        for (int tick = 0; tick < 1200; tick++) {
            if (actor.health() < 20) return actor.awaitIncomingHit(actor.health());
            PlayerPose here = actor.moveAndObserve(0D, 0D, 0D, 1).resulting();
            if (actor.health() < 20) return actor.awaitIncomingHit(actor.health());
            double dx = station.x() + 0.5D - here.x(), dy = station.y() + 1.1D - here.y(),
                    dz = station.z() - 1.5D - here.z();
            double dist = Math.hypot(dx, Math.hypot(dy, dz));
            if (dist > 0.25D) {
                double scale = Math.min(1D, 0.25D / dist);
                actor.moveAndObserve(dx * scale, dy * scale, dz * scale, 1);
            } else {
                actor.sustainTicks(1);
            }
            if (actor.health() < 20) return actor.awaitIncomingHit(actor.health());
        }
        throw new IllegalStateException("zombie melee Packet8 absent");
    }

    public static void station(B173WireClient actor, BlockPosition top) {
        PlayerPose here = actor.moveAndObserve(0D, 0D, 0D, 1).resulting();
        actor.moveAndObserve(top.x() + 0.5D - here.x(), top.y() + 1.1D - here.y(),
                top.z() - 1.5D - here.z(), 9);
    }
}
