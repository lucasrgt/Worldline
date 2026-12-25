package worldline.b173server;

import worldline.api.RemoteMobSpawn;

/**
 * No creeper, skeleton or zombie stays on a peaceful server. A spawner still makes one, which the server
 * removes in its next tick. That tick is waited for in the server's own time, so a slow host changes nothing.
 */
public final class B173PeacefulWatch {
  /** The server tells its time every 20 ticks: past 40 it has run at least 20 since the mob was seen. */
  private static final int SERVER_TICKS = 40;

  private B173PeacefulWatch() {
  }

  public static void requireAbsent(B173WireClient actor, int ticks) {
    actor.sustainTicks(ticks);
    B173MobTracker mobs = actor.channel().inbound().mobs();
    for (int attempt = 0; attempt < 4; attempt++) {
      RemoteMobSpawn spawned = B173HostileAccess.peekDespawnFamily(actor);
      if (spawned == null)
        return;
      long seen = actor.worldTime();
      while (mobs.containsPending(spawned.entityId())) {
        if (actor.worldTime() - seen > SERVER_TICKS)
          throw new IllegalStateException("peaceful Packet24 " + spawned.legacyType() + " stays at " + spawned.x()
              + "/" + spawned.y() + "/" + spawned.z() + " from world time " + seen + " to " + actor.worldTime());
        actor.sustainTicks(1);
      }
    }
    if (B173HostileAccess.peekDespawnFamily(actor) != null)
      throw new IllegalStateException("peaceful Packet24 50/51/54 present");
  }
}
