import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import worldline.direct.DirectCalls;
import worldline.direct.DirectSearch;

/**
 * {@code @ TICK part NAME} (Beta 1.7.3) for the server's network code whose branch depends on which
 * thread is first. A part holds a NetworkManager in the exact state each order leaves and runs the
 * body of the game's own thread on the calling thread, so every order is played and none is left to
 * chance. {@link LockstepPartRuns} has the parts of the server process itself.
 */
final class LockstepParts {
  static final Class<?>[] NONE = {};
  private static DirectCalls direct;
  private final LockstepPartNames names;
  private final Object server;

  LockstepParts(LockstepPartNames names, Object server) {
    this.names = names;
    this.server = server;
  }

  static String play(java.util.Map<String, String> official, Object server, Object world, String name)
      throws IOException {
    if (name.startsWith("direct ") || name.startsWith("craft ")) {
      String[] words = name.split(" ");
      direct = direct == null ? new DirectCalls(server.getClass().getClassLoader(), server, world) : direct;
      return words[0].equals("craft") ? direct.craft(words[1])
          : words[1].equals("search") ? DirectSearch.run(direct, words[2], Integer.parseInt(words[3]))
          : direct.line(words[1], words[2], words[3]);
    }
    LockstepPartNames names = new LockstepPartNames(official);
    try {
      String line = new LockstepParts(names, server).apply(name);
      line = line == null ? new LockstepPartRuns(names, server, world).apply(name) : line;
      line = line == null ? new LockstepPartValues(names, world).apply(name) : line;
      line = line == null ? new LockstepPartWindow(names, server).apply(name) : line;
      LockstepScript.require(line != null, "unknown part");
      return line;
    } catch (Exception error) {
      throw new IllegalStateException("part " + name, error);
    }
  }

  /** The part's result, or null when this class has no such part. */
  String apply(String name) throws IOException {
    switch (name) {
      case "net-queue": return queue();
      case "net-errors": return errors();
      case "net-threads": return threads();
      case "net-timers": return timers();
      case "net-accept": return accept();
      default: return null;
    }
  }

  /** A socket's stream that refuses every byte, or only the flush. */
  private static final class Refusing extends OutputStream {
    private final boolean writes;

    Refusing(boolean writes) {
      this.writes = writes;
    }

    @Override
    public void write(int value) throws IOException {
      if (!writes)
        throw new IOException("refused");
    }

    @Override
    public void flush() throws IOException {
      throw new IOException("refused");
    }
  }

  /** A connection that waits for its login, with the network state of a socket that was never there. */
  private Object manager(OutputStream out) {
    Object manager = LockstepSeeds.allocate(names.type("NetworkManager"));
    Object login = LockstepSeeds.allocate(names.type("NetLoginHandler"));
    names.set(login, "NetLoginHandler", "netManager", manager);
    set(manager, "sendQueueLock", new Object());
    set(manager, "isRunning", true);
    for (String queue : new String[] {"readPackets", "dataPackets", "chunkDataPackets"})
      set(manager, queue, Collections.synchronizedList(new ArrayList<Object>()));
    set(manager, "netHandler", login);
    set(manager, "terminationReason", "");
    set(manager, "remoteSocketAddress", new java.net.InetSocketAddress(0));
    set(manager, "readThread", new Thread());
    set(manager, "writeThread", new Thread());
    set(manager, "socketInputStream", new DataInputStream(new ByteArrayInputStream(new byte[] {(byte) 0xFE})));
    if (out != null)
      set(manager, "socketOutputStream", new DataOutputStream(out));
    return manager;
  }

  private void set(Object manager, String member, Object value) {
    names.set(manager, "NetworkManager", member, value);
  }

  private Object call(Object manager, String member) {
    return names.call(manager, "NetworkManager", member, NONE);
  }

  @SuppressWarnings("unchecked")
  private List<Object> list(Object manager, String member) {
    return (List<Object>) names.get(manager, "NetworkManager", member);
  }

  private void send(Object manager) {
    names.call(manager, "NetworkManager", "addToSendQueue", new Class<?>[] {names.type("Packet")},
        names.create("Packet0KeepAlive"));
  }

  private void shutdown(Object manager, String reason) {
    names.call(manager, "NetworkManager", "networkShutdown", new Class<?>[] {String.class, Object[].class},
        reason, new Object[0]);
  }

  /** open or closed, the reason, and whether the login heard of it. */
  private String state(Object manager) {
    Object login = names.get(manager, "NetworkManager", "netHandler");
    return "/" + ((Boolean) names.get(manager, "NetworkManager", "isRunning") ? "open" : "closed") + ":"
        + names.get(manager, "NetworkManager", "terminationReason")
        + ((Boolean) names.get(login, "NetLoginHandler", "finishedProcessing") ? ":told" : "");
  }

  /** A flood, a minute of silence, a closing line that takes no packet, a dead one with packets left. */
  private String queue() {
    StringBuilder out = new StringBuilder();
    Object manager = manager(new Refusing(true));
    set(manager, "sendQueueByteLength", 1048577 * 2);
    call(manager, "processReadPackets");
    out.append("flood").append(state(manager));
    manager = manager(new Refusing(true));
    set(manager, "timeSinceLastRead", 1200);
    call(manager, "processReadPackets");
    out.append(" silent").append(state(manager));
    manager = manager(new Refusing(true));
    send(manager);
    set(manager, "isServerTerminating", true);
    send(manager);
    out.append(" queued=").append(list(manager, "dataPackets").size());
    for (int i = 0; i < 150; i++)
      list(manager, "readPackets").add(names.create("Packet0KeepAlive"));
    shutdown(manager, "first");
    shutdown(manager, "second");
    for (int turn = 0; turn < 2; turn++) {
      call(manager, "processReadPackets");
      out.append(" left=").append(list(manager, "readPackets").size()).append(state(manager));
    }
    return out.toString();
  }

  /** The line breaks while a packet is sent or read: before and after the connection is given up. */
  private String errors() {
    StringBuilder out = new StringBuilder();
    for (int ended = 0; ended < 2; ended++) {
      Object manager = manager(new Refusing(false));
      send(manager);
      set(manager, "isTerminating", ended == 1);
      out.append("sent=").append(call(manager, "sendPacket")).append(state(manager));
      manager = manager(new Refusing(true));
      set(manager, "isTerminating", ended == 1);
      out.append(" read=").append(call(manager, "readPacket")).append(state(manager)).append(' ');
    }
    return out.toString().trim();
  }

  private void run(String thread, Object... arguments) {
    ((Thread) names.create(thread, arguments)).run();
  }

  /** The writer meets a stream that is gone or fails to flush; the reader meets a closing connection. */
  private String threads() {
    StringBuilder out = new StringBuilder();
    for (int kind = 0; kind < 3; kind++) {
      final Object manager = manager(kind == 0 ? null : new Refusing(true));
      if (kind == 1)
        send(manager);
      else { // these two do not end by themselves
        set(manager, "isTerminating", true);
        Thread stopper = new Thread(() -> {
          LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(250));
          set(manager, "isRunning", false);
        }, "lockstep-part-stopper");
        stopper.setDaemon(true);
        stopper.start();
      }
      run("NetworkWriterThread", manager, "part");
      out.append("writer").append(kind).append(state(manager)).append(' ');
    }
    Object closing = manager(new Refusing(true));
    set(closing, "isServerTerminating", true);
    run("NetworkReaderThread", closing, "part");
    return out + "reader" + state(closing);
  }

  /** The two timers of a closed connection: threads that ended, and threads that hang on an open line. */
  @SuppressWarnings("InfiniteLoopStatement")
  private String timers() {
    StringBuilder out = new StringBuilder();
    for (int hang = 0; hang < 2; hang++) {
      Object manager = manager(new Refusing(true));
      Thread[] hung = new Thread[2];
      for (int i = 0; i < 2; i++) {
        hung[i] = new Thread(() -> {
          while (true) {
            Thread.interrupted(); // the timer wakes it first
            LockSupport.parkNanos(1000000L);
          }
        }, "lockstep-part-hung");
        hung[i].setDaemon(true);
        if (hang == 1)
          hung[i].start();
      }
      set(manager, "readThread", hung[0]);
      set(manager, "writeThread", hung[1]);
      set(manager, "isRunning", hang == 1);
      run("ThreadMonitorConnection", manager);
      out.append("close").append(state(manager));
      run("NetworkMasterThread", manager);
      out.append(" master=").append(ended(hung[0]) && ended(hung[1]) ? "ended " : "alive ");
    }
    return out.toString().trim();
  }

  private static boolean ended(Thread thread) {
    try {
      thread.join(2000L);
    } catch (InterruptedException error) {
      throw new IllegalStateException(error);
    }
    return !thread.isAlive();
  }

  /** A client that reached the server from this address and sent nothing. */
  private static final class Caller extends Socket {
    private final InetAddress from;
    private final Thread accepting = Thread.currentThread();
    volatile boolean refused;

    Caller(InetAddress from) {
      this.from = from;
    }

    @Override
    public InetAddress getInetAddress() {
      return from;
    }

    @Override
    public SocketAddress getRemoteSocketAddress() {
      return new java.net.InetSocketAddress(from, 1);
    }

    @Override
    public void setSoTimeout(int millis) {
    }

    @Override
    public void setTrafficClass(int value) {
    }

    @Override
    public InputStream getInputStream() {
      return new ByteArrayInputStream(new byte[0]);
    }

    @Override
    public OutputStream getOutputStream() {
      return new java.io.ByteArrayOutputStream();
    }

    @Override
    public void close() {
      refused |= Thread.currentThread() == accepting; // its reader thread closes it too, later
    }
  }

  /** The accept thread over callers that come back at once, after five seconds, and from this machine. */
  private String accept() throws IOException {
    final Object listener = LockstepSeeds.allocate(names.type("NetworkListenThread"));
    final InetAddress far = InetAddress.getByAddress(new byte[] {10, 0, 0, 5});
    final InetAddress here = InetAddress.getByAddress(new byte[] {127, 0, 0, 1});
    final List<Caller> callers = new ArrayList<>();
    ServerSocket socket = new ServerSocket() {
      private int turn;

      @Override
      public Socket accept() throws IOException {
        int now = turn++;
        if (now == 0)
          return null;
        if (now == 5)
          LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5100));
        if (now == 6) {
          names.set(listener, "NetworkListenThread", "field_973_b", false);
          throw new IOException("closed");
        }
        Caller caller = new Caller(now == 3 || now == 4 ? here : far);
        callers.add(caller);
        return caller;
      }
    };
    List<Object> pending = new ArrayList<>();
    names.set(listener, "NetworkListenThread", "field_973_b", true);
    names.set(listener, "NetworkListenThread", "serverSocket", socket);
    names.set(listener, "NetworkListenThread", "pendingConnections", pending);
    run("NetworkAcceptThread", listener, "part", server);
    StringBuilder out = new StringBuilder("pending=" + pending.size() + " refused=");
    for (Caller caller : callers)
      out.append(caller.refused ? 1 : 0);
    return out.toString();
  }
}
