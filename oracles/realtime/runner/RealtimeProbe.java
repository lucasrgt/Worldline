import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.LockSupport;

/**
 * A Protocol 14 client that stamps every server packet with the {@code System.nanoTime()} of the
 * socket read that delivered its first byte. It frames packets with the wire oracle's decoder and
 * sends only the client packets the real-time scenarios need. Like the official client it leaves
 * Nagle's algorithm on and writes each packet whole. Only the observer turns it off ({@link #sendAtOnce}).
 */
final class RealtimeProbe implements AutoCloseable {
  /** One server packet: arrival time, id and raw bytes (id first). {@code time} is set for UpdateTime. */
  record Arrival(long nanos, int id, byte[] raw, long time) {
    int entity() {
      return ByteBuffer.wrap(raw, 1, 4).getInt();
    }
  }

  final String name;
  final long connectNanos;
  private final Socket socket;
  private final OutputStream out;
  private final List<Arrival> arrivals = new ArrayList<>();
  private final Thread reader;
  private volatile long lastSendNanos;
  private volatile long eofNanos;
  private volatile double[] position;
  private volatile int entityId = -1;

  private RealtimeProbe(String name, int port) throws IOException {
    this.name = name;
    this.socket = new Socket(InetAddress.getLoopbackAddress(), port);
    this.connectNanos = System.nanoTime();
    this.out = socket.getOutputStream();
    this.reader = new Thread(this::read, "realtime-probe-" + name);
    reader.setDaemon(true);
    reader.start();
  }

  static RealtimeProbe connect(String name, int port) throws IOException {
    return new RealtimeProbe(name, port);
  }

  /** Connects, logs in with protocol 14 and echoes the spawn position so the server takes moves. */
  static RealtimeProbe login(String name, int port, long timeoutMillis) throws Exception {
    RealtimeProbe probe = connect(name, port);
    probe.handshake();
    probe.send(packet(0x01).i(14).s(name).l(0).b(0));
    long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
    while (probe.position == null) {
      if (System.nanoTime() > deadline || probe.eofNanos != 0)
        throw new IllegalStateException(name + " got no spawn position");
      LockSupport.parkNanos(1_000_000L);
    }
    double[] p = probe.position;
    probe.send(packet(0x0D).d(p[0]).d(p[1]).d(p[1] + 1.62).d(p[2]).f(0).f(0).b(1));
    return probe;
  }

  void handshake() throws IOException {
    send(packet(0x02).s(name));
  }

  void loginWithProtocol(int protocol) throws IOException {
    send(packet(0x01).i(protocol).s(name).l(0).b(0));
  }

  void flying(boolean onGround) throws IOException {
    send(packet(0x0A).b(onGround ? 1 : 0));
  }

  void moveTo(double x, double y, double z) throws IOException {
    send(packet(0x0B).d(x).d(y).d(y + 1.62).d(z).b(0));
  }

  /** A right click on a block out of reach: the server answers with two BlockChange packets. */
  void place(int x, int y, int z) throws IOException {
    send(packet(0x0F).i(x).b(y).i(z).b(0).sh(-1));
  }

  /**
   * Turns Nagle's algorithm off. With it, small packets wait for the TCP acknowledgement of the one before,
   * and some server ticks get no Place to answer. The burst that marks such a tick is then missing.
   */
  void sendAtOnce() throws IOException {
    socket.setTcpNoDelay(true);
  }

  synchronized void send(Packet packet) throws IOException {
    out.write(packet.bytes.toByteArray());
    out.flush();
    lastSendNanos = System.nanoTime();
  }

  long lastSendNanos() {
    return lastSendNanos;
  }

  /** The time the server closed the connection, or 0 while it is open. */
  long eofNanos() {
    return eofNanos;
  }

  /** The login position: x, feet y, z. */
  double[] position() {
    return position;
  }

  int entityId() {
    return entityId;
  }

  List<Arrival> arrivals() {
    synchronized (arrivals) {
      return new ArrayList<>(arrivals);
    }
  }

  private void read() {
    try {
      TimedInput timed = new TimedInput(socket.getInputStream());
      WireDecoder.RecordingStream recording = new WireDecoder.RecordingStream(timed);
      DataInputStream in = new DataInputStream(recording);
      for (int seq = 0;; seq++) {
        timed.markPacket();
        WireDecoder.FramedPacket framed = WireDecoder.readNext(recording, in, WireDecoder.S2C, seq, seq);
        if (framed == null)
          break;
        if (framed.packet.unknown())
          throw new IOException(name + " read " + framed.packet.rawFields());
        record(new Arrival(timed.packetNanos(), framed.packet.packetId(), framed.rawBytes,
            framed.packet.timeValue()));
      }
    } catch (IOException closed) {
      // a reset or a closed socket ends the session like an end of stream
    } finally {
      eofNanos = System.nanoTime(); // the reader always blocks in read, so this is when the close arrived
    }
  }

  private void record(Arrival arrival) {
    ByteBuffer raw = ByteBuffer.wrap(arrival.raw);
    if (arrival.id == 0x01 && entityId < 0)
      entityId = raw.getInt(1);
    if (arrival.id == 0x0D && position == null)
      position = new double[] {raw.getDouble(1), raw.getDouble(17), raw.getDouble(25)};
    synchronized (arrivals) {
      arrivals.add(arrival);
    }
  }

  @Override
  public void close() throws IOException {
    socket.close();
  }

  void awaitClosed(long millis) throws InterruptedException {
    reader.join(millis);
  }

  static Packet packet(int id) {
    return new Packet(id);
  }

  /** A client packet under construction. */
  static final class Packet {
    final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private final DataOutputStream data = new DataOutputStream(bytes);

    Packet(int id) {
      b(id);
    }

    Packet b(int value) {
      return put(() -> data.writeByte(value));
    }

    Packet sh(int value) {
      return put(() -> data.writeShort(value));
    }

    Packet i(int value) {
      return put(() -> data.writeInt(value));
    }

    Packet l(long value) {
      return put(() -> data.writeLong(value));
    }

    Packet f(float value) {
      return put(() -> data.writeFloat(value));
    }

    Packet d(double value) {
      return put(() -> data.writeDouble(value));
    }

    Packet s(String value) {
      return put(() -> {
        data.writeShort(value.length());
        data.writeChars(value);
      });
    }

    private Packet put(Write write) {
      try {
        write.run();
      } catch (IOException impossible) {
        throw new IllegalStateException(impossible);
      }
      return this;
    }

    private interface Write {
      void run() throws IOException;
    }
  }

  /** A buffered socket stream that remembers when each buffer fill returned. */
  static final class TimedInput extends InputStream {
    private final InputStream in;
    private final byte[] buffer = new byte[65536];
    private int position;
    private int limit;
    private long fillNanos;
    private long packetNanos;
    private boolean pending;

    TimedInput(InputStream in) {
      this.in = in;
    }

    /** The next byte read starts a packet. */
    void markPacket() {
      pending = true;
      if (position < limit) {
        packetNanos = fillNanos;
        pending = false;
      }
    }

    long packetNanos() {
      return packetNanos;
    }

    private boolean fill() throws IOException {
      int count = in.read(buffer, 0, buffer.length);
      if (count <= 0)
        return false;
      fillNanos = System.nanoTime();
      position = 0;
      limit = count;
      return true;
    }

    @Override
    public int read() throws IOException {
      if (position >= limit && !fill())
        return -1;
      if (pending) {
        packetNanos = fillNanos;
        pending = false;
      }
      return buffer[position++] & 0xFF;
    }

    @Override
    public int read(byte[] target, int offset, int length) throws IOException {
      if (length == 0)
        return 0;
      if (position >= limit && !fill())
        return -1;
      if (pending) {
        packetNanos = fillNanos;
        pending = false;
      }
      int count = Math.min(length, limit - position);
      System.arraycopy(buffer, position, target, offset, count);
      position += count;
      return count;
    }
  }
}
