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

/** Socketless 1.2.5 official NetworkManager (qq) stand-in with 1000-packet tick budget. */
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
    // queued after networkShutdown: the writer thread has stopped (isRunning) and the socket is
    // closed, so the packet never reaches the client
    if (connection.serverTerminating || !connection.running)
      return;
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      lx.a(packet, out);
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
    connection.outbox.add(bytes.toByteArray());
  }

  @Override
  public void b() {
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
    if (connection.terminating && readPackets.isEmpty())
      handler.a(connection.reason, connection.reasonArguments);
  }

  @Override
  public void a(String reason, Object... arguments) {
    connection.shutdown(reason, arguments);
  }

  @Override
  public void d() {
    connection.serverTerminating = true;
  }

  @Override
  public int e() {
    return 0;
  }

  @Override
  public void a() {
  }

  @Override
  public SocketAddress c() {
    return address;
  }
}
