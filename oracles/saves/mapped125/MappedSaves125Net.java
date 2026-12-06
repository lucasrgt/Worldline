import java.util.ArrayList;
import java.util.HashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.NetServerHandler;
import net.minecraft.src.NetworkListenThread;
import net.minecraft.src.Packet;

/**
 * Socketless network sinks for the mapped Minecraft 1.2.5 twin. Allocates NetServerHandler and
 * NetworkListenThread without running constructors so no sockets or listener threads are opened.
 */
final class MappedSaves125Net extends NetServerHandler {
  private MappedSaves125Net() {
    super(null, null, null);
  }

  static MappedSaves125Net create() {
    return SavesSeeds.allocate(MappedSaves125Net.class);
  }

  static NetworkListenThread createListenSink(MinecraftServer server) {
    NetworkListenThread listen = SavesSeeds.allocate(NetworkListenThread.class);
    listen.mcServer = server;
    SavesSeeds.writeObject(listen, NetworkListenThread.class, "pendingConnections",
        new ArrayList<Object>());
    SavesSeeds.writeObject(listen, NetworkListenThread.class, "playerList",
        new ArrayList<Object>());
    SavesSeeds.writeObject(listen, NetworkListenThread.class, "field_35506_i",
        new HashMap<Object, Object>());
    return listen;
  }

  @Override
  public void sendPacket(Packet packet) {
  }

  @Override
  public int getNumChunkDataPackets() {
    return 0;
  }

  @Override
  public void teleportTo(double x, double y, double z, float yaw, float pitch) {
  }
}
