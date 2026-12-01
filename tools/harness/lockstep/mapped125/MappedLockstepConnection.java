import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.src.NetHandler;
import net.minecraft.src.NetworkManager;
import net.minecraft.src.Packet;

/**
 * Socketless 1.2.5 NetworkManager stand-in (packet budget 1000 per tick, matching 1.2.5). Sending
 * is NetworkManager's over the send queues of LockstepConnection, on the 1.2.5 writer loop.
 */
final class MappedLockstepConnection extends NetworkManager {
  private LockstepConnection connection;
  private NetHandler handler;
  private List<Packet> readPackets;
  private SocketAddress address;

  private MappedLockstepConnection() throws IOException {
    super(null, null, null);
  }

  static MappedLockstepConnection create(LockstepConnection connection) {
    MappedLockstepConnection manager = LockstepSeeds.allocate(MappedLockstepConnection.class);
    manager.connection = connection;
    manager.readPackets = new ArrayList<>();
    connection.attach(new LockstepConnection.Codec() {
      @Override
      public int size(Object packet) {
        return ((Packet) packet).getPacketSize();
      }

      @Override
      public void write(Object packet, DataOutputStream out) throws IOException {
        Packet.writePacket((Packet) packet, out);
      }
    }, false);
    try {
      manager.address = new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}),
          50000 + connection.index);
    } catch (java.net.UnknownHostException error) {
      throw new IllegalStateException(error);
    }
    return manager;
  }

  NetHandler handler() {
    return handler;
  }

  @Override
  public void setNetHandler(NetHandler value) {
    handler = value;
  }

  @Override
  public void addToSendQueue(Packet packet) {
    connection.queue(packet, packet.isChunkDataPacket);
  }

  @Override
  public void processReadPackets() {
    if (connection.overflowing())
      networkShutdown("disconnect.overflow", new Object[0]);
    try {
      for (byte[] wire : connection.inbox)
        readPackets.add(Packet.readPacket(new DataInputStream(new ByteArrayInputStream(wire)), true));
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
    connection.inbox.clear();
    if (readPackets.isEmpty()) {
      if (connection.timeSinceLastRead++ == 1200)
        networkShutdown("disconnect.timeout", new Object[0]);
    } else {
      connection.timeSinceLastRead = 0;
    }
    int budget = 1000;
    while (!readPackets.isEmpty() && budget-- >= 0)
      readPackets.remove(0).processPacket(handler);
    wakeThreads();
    if (connection.terminating && readPackets.isEmpty())
      handler.handleErrorMessage(connection.reason, connection.reasonArguments);
  }

  @Override
  public void networkShutdown(String reason, Object... arguments) {
    connection.shutdown(reason, arguments);
  }

  @Override
  public void serverShutdown() {
    connection.serverShutdown(true);
  }

  @Override
  public int getNumChunkDataPackets() {
    return connection.chunkPackets();
  }

  @Override
  public void wakeThreads() {
    connection.wake();
  }

  @Override
  public SocketAddress getRemoteAddress() {
    return address;
  }
}
