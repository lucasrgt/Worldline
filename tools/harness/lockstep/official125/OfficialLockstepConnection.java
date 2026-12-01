import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * Socketless 1.2.5 official NetworkManager (qq) stand-in with the 1000-packet tick budget. Sending
 * is NetworkManager's over the send queues of LockstepConnection, on the 1.2.5 writer loop.
 */
final class OfficialLockstepConnection extends qq {
  private LockstepConnection connection;
  private uq handler;
  private List<lx> readPackets;
  private SocketAddress address;

  private OfficialLockstepConnection() throws IOException {
    super(null, null, null);
  }

  static OfficialLockstepConnection create(LockstepConnection connection) {
    OfficialLockstepConnection manager = LockstepSeeds.allocate(OfficialLockstepConnection.class);
    manager.connection = connection;
    manager.readPackets = new ArrayList<>();
    connection.attach(new LockstepConnection.Codec() {
      @Override
      public int size(Object packet) {
        return ((lx) packet).a();
      }

      @Override
      public void write(Object packet, DataOutputStream out) throws IOException {
        lx.a((lx) packet, out);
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

  uq handler() {
    return handler;
  }

  @Override
  public void a(uq value) {
    handler = value;
    LockstepSeeds.write(this, qq.class, "p", value);
  }

  @Override
  public void a(lx packet) {
    connection.queue(packet, packet.p);
  }

  @Override
  public void b() {
    if (connection.overflowing())
      a("disconnect.overflow", new Object[0]);
    for (byte[] wire : connection.inbox)
      readPackets.add(lx.a(new DataInputStream(new ByteArrayInputStream(wire)), true));
    connection.inbox.clear();
    if (readPackets.isEmpty()) {
      if (connection.timeSinceLastRead++ == 1200)
        a("disconnect.timeout", new Object[0]);
    } else {
      connection.timeSinceLastRead = 0;
    }
    int budget = 1000;
    while (!readPackets.isEmpty() && budget-- >= 0)
      readPackets.remove(0).a(handler);
    a(); // wakeThreads
    if (connection.terminating && readPackets.isEmpty())
      handler.a(connection.reason, connection.reasonArguments);
  }

  @Override
  public void a(String reason, Object... arguments) {
    connection.shutdown(reason, arguments);
  }

  @Override
  public void d() {
    connection.serverShutdown(true);
  }

  @Override
  public int e() {
    return connection.chunkPackets();
  }

  @Override
  public void a() {
    connection.wake();
  }

  @Override
  public SocketAddress c() {
    return address;
  }
}
