package worldline.probe.stationapi;

import java.lang.invoke.MethodHandles;
import net.mine_diver.unsafeevents.listener.EventListener;
import net.modificationstation.stationapi.api.mod.entrypoint.EntrypointManager;
import net.modificationstation.stationapi.api.server.event.network.PlayerLoginEvent;

/** Server-only StationAPI probe listener that dispatches 0xFE MessagePacket on login. */
public final class WorldlineProbeServerListener {
    static {
        EntrypointManager.registerLookup(MethodHandles.lookup());
    }

    @EventListener
    public void onPlayerLogin(PlayerLoginEvent event) {
        WorldlineProbeMod.sendProbeMessage(event.player, 0, "login");
    }
}
