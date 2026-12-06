import java.util.ArrayList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.NetServerHandler;
import net.minecraft.src.NetworkListenThread;
import net.minecraft.src.Packet;

/**
 * Socketless network sinks for the mapped twin. Allocates NetServerHandler and
 * NetworkListenThread without running constructors so no sockets or listener threads are opened.
 */
final class MappedSavesNet extends NetServerHandler {
  private MappedSavesNet() {
    super(null, null, null);
  }

  static MappedSavesNet create() {
    return SavesSeeds.allocate(MappedSavesNet.class);
  }

  static NetworkListenThread createListenSink(MinecraftServer server) {
    NetworkListenThread listen = SavesSeeds.allocate(NetworkListenThread.class);
    listen.mcServer = server;
    SavesSeeds.writeObject(listen, NetworkListenThread.class, "pendingConnections",
        new ArrayList<Object>());
    SavesSeeds.writeObject(listen, NetworkListenThread.class, "playerList",
        new ArrayList<Object>());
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
