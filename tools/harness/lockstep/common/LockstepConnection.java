import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Transport state of one socketless client connection. The twin's NetworkManager stand-in
 * (MappedLockstepConnection / OfficialLockstepConnection) reads the client's wire packets from
 * {@link #inbox} with the game's own Packet.readPacket and runs NetworkManager.processReadPackets
 * over them. Sending is NetworkManager's: {@code addToSendQueue} puts each packet on the data or the
 * chunk-data queue ({@link #queue}), and the writer thread's loop ({@link #sendPacket}, run on
 * {@link NetworkWriterSchedule}, the schedule the wire oracle runs) writes them with
 * Packet.writePacket into a JDK {@code BufferedOutputStream} of the game's size over a socket that
 * the client reads at the end of the tick ({@link #receive}). So a packet reaches the client when
 * the real writer flushes it, MapChunk waits behind the 50-call warm-up, and
 * {@code getNumChunkDataPackets} counts the chunk packets still queued.
 */
final class LockstepConnection {
  /** The game's socket buffer size and NetworkManager.processReadPackets' overflow limit. */
  static final int BUFFER = 5120, OVERFLOW = 1048576;

  /** Name-dependent packet access of the twin. */
  interface Codec {
    /** Packet.getPacketSize. */
    int size(Object packet);

    /** Packet.writePacket. */
    void write(Object packet, DataOutputStream out) throws IOException;
  }

  final int index;
  final String name;
  /** Client-to-server wire packets (id byte + payload) not yet decoded by the server. */
  final List<byte[]> inbox = new ArrayList<>();
  /** NetworkManager.isRunning, isTerminating, isServerTerminating, terminationReason. */
  boolean running = true, terminating, serverTerminating;
  String reason = "";
  Object[] reasonArguments = new Object[0];
  int timeSinceLastRead;
  /** NetworkManager.dataPackets and chunkDataPackets. */
  private final List<Object> data = new ArrayList<>(), chunks = new ArrayList<>();
  /** NetworkManager.sendQueueByteLength and field_20175_w. */
  private int sendQueueBytes, warmUp = NetworkWriterSchedule.WARM_UP_AFTER_START;
  private final Socket socket = new Socket();
  private final Counter counter = new Counter(new BufferedOutputStream(socket, BUFFER));
  private final DataOutputStream out = new DataOutputStream(counter);
  /** Stream offset after each written packet the client has not read yet. */
  private final ArrayDeque<Long> ends = new ArrayDeque<>();
  private Codec codec;
  private NetworkWriterSchedule writer;
  private int closeTimer;

  LockstepConnection(int index, String name) {
    this.index = index;
    this.name = name;
  }

  /** The NetworkManager constructor's writer: a server writer, b1.7.3 or 1.2.5 loop. */
  void attach(Codec packets, boolean sleepWriter) {
    codec = packets;
    writer = new NetworkWriterSchedule(new NetworkWriterSchedule.Loop() {
      @Override
      public boolean running() {
        return running;
      }

      @Override
      public void flush() throws IOException {
        out.flush();
      }

      @Override
      public void drain() {
        while (sendPacket()) {
          // NetworkManager.sendPacket sends at most one data and one chunk packet per call
        }
      }
    }, sleepWriter, true);
  }

  /** NetworkManager.addToSendQueue. */
  void queue(Object packet, boolean chunkData) {
    if (serverTerminating)
      return;
    sendQueueBytes += codec.size(packet) + 1;
    (chunkData ? chunks : data).add(packet);
  }

  /** NetworkManager.getNumChunkDataPackets. */
  int chunkPackets() {
    return chunks.size();
  }

  /** The overflow check at the start of NetworkManager.processReadPackets. */
  boolean overflowing() {
    return sendQueueBytes > OVERFLOW;
  }

  /**
   * NetworkManager.sendPacket with {@code chunkDataSendCounter} 0, the only value a server sets
   * (NetLoginHandler), so the creation-time conditions always hold.
   */
  private boolean sendPacket() {
    boolean sent = false;
    try {
      if (!data.isEmpty()) {
        write(data.remove(0));
        sent = true;
      }
      if (warmUp-- <= 0 && !chunks.isEmpty()) {
        write(chunks.remove(0));
        warmUp = 0;
        sent = true;
      }
      return sent;
    } catch (Exception error) {
      if (!terminating) {
        error.printStackTrace();
        shutdown("disconnect.genericReason", new Object[] {"Internal exception: " + error});
      }
      return false;
    }
  }

  private void write(Object packet) throws IOException {
    sendQueueBytes -= codec.size(packet) + 1;
    codec.write(packet, out);
    ends.add(counter.count);
  }

  /** wakeThreads / func_28138_a: interrupts the writer's sleep. */
  void wake() {
    try {
      writer.wake();
    } catch (IOException error) {
      throw new IllegalStateException(error);
    }
  }

  /**
   * NetworkManager.serverShutdown: wakes the writer, refuses further packets and starts the 2 s
   * ThreadMonitorConnection. {@code once} is 1.2.5's guard on isServerTerminating.
   */
  void serverShutdown(boolean once) {
    if (once && serverTerminating)
      return;
    wake();
    serverTerminating = true;
    if (closeTimer == 0)
      closeTimer = NetworkWriterSchedule.CLOSE_TIMER_TICKS;
  }

  /** NetworkManager.networkShutdown without NetworkMasterThread: closing the stream flushes it. */
  void shutdown(String why, Object[] arguments) {
    if (!running)
      return;
    terminating = true;
    reason = why;
    reasonArguments = arguments;
    running = false;
    try {
      out.close();
    } catch (IOException error) {
      throw new IllegalStateException(error);
    }
  }

  void newTick() {
    if (writer != null)
      writer.newTick();
  }

  /**
   * After the tick: the writer's loops of this tick, and ThreadMonitorConnection, which wakes the
   * writer and shuts the connection down 2 s after serverShutdown if it is still running.
   */
  void endTick() {
    if (writer == null)
      return;
    try {
      if (closeTimer > 0 && --closeTimer == 0 && running)
        writer.closeTimer(() -> shutdown("disconnect.closed", new Object[0]));
      writer.endTick();
    } catch (IOException error) {
      throw new IllegalStateException(error);
    }
  }

  /** Server-to-client packets whose last byte has reached the socket since the last call. */
  List<byte[]> receive() {
    List<byte[]> packets = new ArrayList<>();
    while (!ends.isEmpty() && ends.peek() <= socket.end())
      packets.add(socket.take(ends.poll()));
    return packets;
  }

  /** Counts the bytes written into the game's stream; passes blocks on as blocks. */
  private static final class Counter extends FilterOutputStream {
    long count;

    Counter(OutputStream buffer) {
      super(buffer);
    }

    @Override
    public void write(int b) throws IOException {
      out.write(b);
      count++;
    }

    @Override
    public void write(byte[] b, int off, int len) throws IOException {
      out.write(b, off, len);
      count += len;
    }
  }

  /** The client end of the socket: bytes the server's stream has flushed and the client not read. */
  private static final class Socket extends OutputStream {
    private byte[] bytes = new byte[BUFFER];
    private int length;
    /** Stream offset of {@code bytes[0]}. */
    private long base;

    @Override
    public void write(int b) {
      write(new byte[] {(byte) b}, 0, 1);
    }

    @Override
    public void write(byte[] b, int off, int len) {
      if (length + len > bytes.length)
        bytes = Arrays.copyOf(bytes, Math.max(bytes.length * 2, length + len));
      System.arraycopy(b, off, bytes, length, len);
      length += len;
    }

    long end() {
      return base + length;
    }

    /** The bytes up to stream offset {@code end}. */
    byte[] take(long end) {
      int count = (int) (end - base);
      byte[] packet = Arrays.copyOf(bytes, count);
      System.arraycopy(bytes, count, bytes, 0, length - count);
      length -= count;
      base = end;
      return packet;
    }
  }
}
