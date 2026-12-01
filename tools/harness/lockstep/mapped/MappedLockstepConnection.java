import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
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
 * NetworkManager without a socket or threads, allocated without its constructor. The reader
 * thread's work (Packet.readPacket on the bytes the client sent) happens at the start of
 * processReadPackets, whose remaining body is NetworkManager's own; queued packets are written
 * with Packet.writePacket straight to the client instead of a writer thread, so no chunk data is
 * ever pending (getNumChunkDataPackets is 0) and the 1 MB send-queue overflow cannot occur.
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
    // queued after networkShutdown: the writer thread has stopped (isRunning) and the socket is
    // closed, so the packet never reaches the client
    if (connection.serverTerminating || !connection.running)
      return;
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      Packet.writePacket(packet, out);
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
    connection.outbox.add(bytes.toByteArray());
  }

  @Override
  public void processReadPackets() {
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
    int budget = 100;
    while (!readPackets.isEmpty() && budget-- >= 0)
      readPackets.remove(0).processPacket(handler);
    if (connection.terminating && readPackets.isEmpty())
      handler.handleErrorMessage(connection.reason, connection.reasonArguments);
  }

  @Override
  public void networkShutdown(String reason, Object... arguments) {
    connection.shutdown(reason, arguments);
  }

  @Override
  public void serverShutdown() {
    connection.serverTerminating = true;
  }

  @Override
  public int getNumChunkDataPackets() {
    return 0;
  }

  @Override
  public void func_28138_a() {
  }

  @Override
  public SocketAddress getRemoteAddress() {
    return address;
  }
}
