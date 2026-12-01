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

/**
 * Official twin of MappedLockstepConnection (NetworkManager jl, NetHandler me, Packet gt).
 * NetworkManager without a socket or threads, allocated without its constructor. The reader
 * thread's work (Packet.readPacket on the bytes the client sent) happens at the start of
 * processReadPackets, whose remaining body is NetworkManager's own; queued packets are written
 * with Packet.writePacket straight to the client instead of a writer thread, so no chunk data is
 * ever pending (getNumChunkDataPackets is 0) and the 1 MB send-queue overflow cannot occur.
 */
final class OfficialLockstepConnection extends jl {
  private LockstepConnection connection;
  private me handler;
  private List<gt> readPackets;
  private SocketAddress address;

  private OfficialLockstepConnection() throws IOException {
    super(null, null, null);
  }

  static OfficialLockstepConnection create(LockstepConnection connection) {
    OfficialLockstepConnection manager = LockstepSeeds.allocate(OfficialLockstepConnection.class);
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

  me handler() {
    return handler;
  }

  @Override
  public void a(me value) { // setNetHandler
    handler = value;
  }

  @Override
  public void a(gt packet) { // addToSendQueue
    // queued after networkShutdown: the writer thread has stopped (isRunning) and the socket is
    // closed, so the packet never reaches the client
    if (connection.serverTerminating || !connection.running)
      return;
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      gt.a(packet, out); // writePacket
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
    connection.outbox.add(bytes.toByteArray());
  }

  @Override
  public void b() { // processReadPackets
    for (byte[] wire : connection.inbox) // the official JAR's readPacket declares no IOException
      readPackets.add(gt.a(new DataInputStream(new ByteArrayInputStream(wire)), true)); // readPacket
    connection.inbox.clear();
    if (readPackets.isEmpty()) {
      if (connection.timeSinceLastRead++ == 1200)
        a("disconnect.timeout", new Object[0]);
    } else {
      connection.timeSinceLastRead = 0;
    }
    int budget = 100;
    while (!readPackets.isEmpty() && budget-- >= 0)
      readPackets.remove(0).a(handler); // processPacket
    if (connection.terminating && readPackets.isEmpty())
      handler.a(connection.reason, connection.reasonArguments); // handleErrorMessage
  }

  @Override
  public void a(String reason, Object... arguments) { // networkShutdown
    connection.shutdown(reason, arguments);
  }

  @Override
  public void d() { // serverShutdown
    connection.serverTerminating = true;
  }

  @Override
  public int e() { // getNumChunkDataPackets
    return 0;
  }

  @Override
  public void a() { // func_28138_a
  }

  @Override
  public SocketAddress c() { // getRemoteAddress
    return address;
  }
}
