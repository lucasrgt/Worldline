package net.minecraft.src;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import worldline.direct.DirectHeld;

/**
 * {@code @ TICK fault part NAME} for the network code whose branch depends on which thread is first.
 * The part holds a NetworkManager in the exact state each order leaves and runs the body of the
 * vanilla thread on the calling thread, so every order is played and none is left to chance.
 */
final class ClientstepPartNet {
  private ClientstepPartNet() {
  }

  /** Plays the part and waits for the game's five-second timers, so none outlives it. */
  static String apply(net.minecraft.client.Minecraft mc, String name) throws IOException {
    String line = play(mc, name);
    try {
      ClientstepPaidCheck.join(NetworkMasterThread.class);
    } catch (InterruptedException error) {
      throw new IllegalStateException(error);
    }
    return line;
  }

  private static String play(net.minecraft.client.Minecraft mc, String name) throws IOException {
    switch (name) {
      case "net-queue":
        return queue();
      case "net-errors":
        return errors();
      case "net-threads":
        return threads();
      case "net-timers":
        return timers();
      case "connect-cancelled":
        return cancelled(mc);
      case "skin-refused":
        return skinRefused();
      default:
        return null;
    }
  }

  /** Remembers what the game would show; every packet is ignored. */
  private static final class Listener extends NetHandler {
    final List<String> errors = new ArrayList<String>();

    @Override
    public boolean isServerHandler() {
      return false;
    }

    @Override
    public void registerPacket(Packet packet) {
    }

    @Override
    public void handleErrorMessage(String reason, Object[] detail) {
      errors.add(reason);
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
      if (!writes) {
        throw new IOException("refused");
      }
    }

    @Override
    public void flush() throws IOException {
      throw new IOException("refused");
    }
  }

  private static NetworkManager manager(Listener listener, OutputStream out) {
    NetworkManager manager = ClientstepReflect.allocate(NetworkManager.class);
    set(manager, "@f:net/minecraft/src/NetworkManager:sendQueueLock", new Object());
    set(manager, "@f:net/minecraft/src/NetworkManager:isRunning", Boolean.TRUE);
    set(manager, "@f:net/minecraft/src/NetworkManager:readPackets",
        Collections.synchronizedList(new ArrayList<Object>()));
    set(manager, "@f:net/minecraft/src/NetworkManager:dataPackets",
        Collections.synchronizedList(new ArrayList<Object>()));
    set(manager, "@f:net/minecraft/src/NetworkManager:chunkDataPackets",
        Collections.synchronizedList(new ArrayList<Object>()));
    set(manager, "@f:net/minecraft/src/NetworkManager:netHandler", listener);
    set(manager, "@f:net/minecraft/src/NetworkManager:terminationReason", "");
    set(manager, "@f:net/minecraft/src/NetworkManager:readThread", new Thread());
    set(manager, "@f:net/minecraft/src/NetworkManager:writeThread", new Thread());
    set(manager, "@f:net/minecraft/src/NetworkManager:socketInputStream",
        new DataInputStream(new ByteArrayInputStream(new byte[] {(byte) 0xFE})));
    if (out != null) {
      set(manager, "@f:net/minecraft/src/NetworkManager:socketOutputStream", new DataOutputStream(out));
    }
    return manager;
  }

  private static void set(NetworkManager manager, String marker, Object value) {
    ClientstepReflect.set(manager, NetworkManager.class, marker, value);
  }

  private static int size(NetworkManager manager, String marker) {
    return ((List<?>) ClientstepReflect.get(manager, NetworkManager.class, marker)).size();
  }

  /** A closing connection takes no packet; a dead one still hands over the last hundred it read. */
  private static String queue() {
    Listener listener = new Listener();
    NetworkManager manager = manager(listener, new Refusing(true));
    manager.addToSendQueue(new Packet0KeepAlive());
    set(manager, "@f:net/minecraft/src/NetworkManager:isServerTerminating", Boolean.TRUE);
    manager.addToSendQueue(new Packet0KeepAlive());
    StringBuilder out = new StringBuilder();
    out.append("queued=").append(size(manager, "@f:net/minecraft/src/NetworkManager:dataPackets"));
    List<?> read = (List<?>) ClientstepReflect.get(manager, NetworkManager.class,
        "@f:net/minecraft/src/NetworkManager:readPackets");
    for (int i = 0; i < 150; i++) {
      DirectHeld.add(read, new Packet0KeepAlive());
    }
    manager.networkShutdown("first");
    manager.networkShutdown("second");
    for (int turn = 0; turn < 2; turn++) {
      manager.processReadPackets();
      out.append(" left=").append(read.size()).append(" told=").append(listener.errors);
    }
    return out.toString();
  }

  /** The line breaks while a packet is sent or read: before and after the connection is given up. */
  private static String errors() {
    StringBuilder out = new StringBuilder();
    for (int ended = 0; ended < 2; ended++) {
      Listener listener = new Listener();
      NetworkManager manager = manager(listener, new Refusing(false));
      manager.addToSendQueue(new Packet0KeepAlive());
      set(manager, "@f:net/minecraft/src/NetworkManager:isTerminating", Boolean.valueOf(ended == 1));
      boolean sent = NetworkManager.sendNetworkPacket(manager);
      out.append(ended == 0 ? "" : " ").append("sent=").append(sent ? 1 : 0).append(state(manager));
      manager = manager(listener, new Refusing(true));
      set(manager, "@f:net/minecraft/src/NetworkManager:isTerminating", Boolean.valueOf(ended == 1));
      boolean got = NetworkManager.readNetworkPacket(manager);
      out.append(" read=").append(got ? 1 : 0).append(state(manager));
    }
    return out.toString();
  }

  private static String state(NetworkManager manager) {
    return "/" + (NetworkManager.isRunning(manager) ? "open" : "closed") + ":" + ClientstepReflect.get(manager,
        NetworkManager.class, "@f:net/minecraft/src/NetworkManager:terminationReason");
  }

  /** The writer meets a stream that is gone or fails to flush; the reader meets a closing connection. */
  private static String threads() {
    int readers = NetworkManager.numReadThreads;
    int writers = NetworkManager.numWriteThreads;
    StringBuilder out = new StringBuilder();
    for (int kind = 0; kind < 3; kind++) {
      final NetworkManager manager = manager(new Listener(), kind == 0 ? null : new Refusing(true));
      if (kind == 1) {
        manager.addToSendQueue(new Packet0KeepAlive());
      }
      if (kind != 1) {
        set(manager, "@f:net/minecraft/src/NetworkManager:isTerminating", Boolean.TRUE);
        stopAfter(manager, 250L); // these two do not end by themselves
      }
      new NetworkWriterThread(manager, "part").run();
      out.append("writer").append(kind).append(state(manager)).append(' ');
    }
    NetworkManager closing = manager(new Listener(), new Refusing(true));
    set(closing, "@f:net/minecraft/src/NetworkManager:isServerTerminating", Boolean.TRUE);
    new NetworkReaderThread(closing, "part").run();
    counted(NetworkManager.numReadThreads - readers, NetworkManager.numWriteThreads - writers);
    return out + "reader" + state(closing);
  }

  /**
   * Each thread counts itself in once and out once. The recompiled writer counts out on every turn, a known fault of
   * the decompiler (docs/concepts/recompile-defects.md), so the two twins cannot share a trace of this number.
   * Its turns take 100 ms and the part ends it by the clock, so only the sign of the wrong count is fixed.
   */
  private static void counted(int read, int written) {
    boolean official = !NetworkManager.class.getName().startsWith("net.minecraft.");
    ClientstepScript.require(read == 0 && (official ? written == 0 : written < 0),
        (official ? "official" : "recompiled") + " thread counts are " + read + " and " + written);
  }

  private static void stopAfter(final NetworkManager manager, final long millis) {
    Thread stopper = new Thread("worldline-part-stopper") {
      @Override
      public void run() {
        java.util.concurrent.locks.LockSupport.parkNanos(millis * 1000000L);
        set(manager, "@f:net/minecraft/src/NetworkManager:isRunning", Boolean.FALSE);
      }
    };
    stopper.setDaemon(true);
    stopper.start();
  }

  /** The two timers of a closed connection: threads that ended, threads that hang, a line still open. */
  private static String timers() {
    StringBuilder out = new StringBuilder();
    for (int hang = 0; hang < 2; hang++) {
      NetworkManager manager = manager(new Listener(), new Refusing(true));
      Thread reader = new Thread("worldline-part-reader") {
        @Override
        public void run() {
          while (true) {
            Thread.interrupted(); // the timer wakes it first
            java.util.concurrent.locks.LockSupport.parkNanos(1000000L);
          }
        }
      };
      reader.setDaemon(true);
      Thread writer = new Thread(reader, "worldline-part-writer");
      writer.setDaemon(true);
      if (hang == 1) {
        reader.start();
        writer.start();
      }
      set(manager, "@f:net/minecraft/src/NetworkManager:readThread", reader);
      set(manager, "@f:net/minecraft/src/NetworkManager:writeThread", writer);
      set(manager, "@f:net/minecraft/src/NetworkManager:isRunning", Boolean.valueOf(hang == 1));
      new ThreadCloseConnection(manager).run();
      out.append(hang == 0 ? "" : " ").append("close").append(state(manager));
      new NetworkMasterThread(manager).run();
      out.append(" master=").append(ended(reader) && ended(writer) ? "ended" : "alive");
    }
    return out.toString();
  }

  private static boolean ended(Thread thread) {
    try {
      thread.join(2000L);
    } catch (InterruptedException error) {
      throw new IllegalStateException(error);
    }
    return !thread.isAlive();
  }

  /** The player has pressed Cancel when the connection opens, or fails in each of the three ways. */
  private static String cancelled(net.minecraft.client.Minecraft mc) throws IOException {
    GuiScreen before = mc.currentScreen;
    ServerSocket server = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
    int open = server.getLocalPort();
    ServerSocket gone = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
    int closed = gone.getLocalPort();
    gone.close();
    StringBuilder out = new StringBuilder();
    try {
      ClientstepConnect.aside = true;
      Object[][] tries = {{"127.0.0.1", open}, {"[zz]", 1}, {"127.0.0.1", closed}, {"127.0.0.1", -1}};
      for (Object[] one : tries) {
        GuiConnecting screen = ClientstepReflect.allocate(GuiConnecting.class);
        ClientstepReflect.set(screen, GuiConnecting.class, "@f:net/minecraft/src/GuiConnecting:cancelled",
            Boolean.TRUE);
        new ThreadConnectToServer(screen, mc, (String) one[0], (Integer) one[1]).run();
        NetClientHandler handler = GuiConnecting.getNetClientHandler(screen);
        out.append(handler == null ? "-" : "open").append(mc.currentScreen == before ? "/same " : "/changed ");
        if (handler != null) {
          server.accept().close();
          handler.disconnect();
          ClientstepPaidCheck.join(NetworkReaderThread.class);
          ClientstepPaidCheck.join(NetworkWriterThread.class);
        }
      }
    } catch (InterruptedException error) {
      throw new IllegalStateException(error);
    } finally {
      ClientstepConnect.aside = false;
      server.close();
    }
    return out.toString().trim();
  }

  /** The skin server answers that there is no such picture. */
  private static String skinRefused() throws IOException {
    StringBuilder out = new StringBuilder();
    for (final String status : new String[] {"404 Not Found", "500 Error"}) {
      final ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
      Thread answer = new Thread("worldline-part-skins") {
        @Override
        public void run() {
          try (Socket socket = server.accept()) {
            socket.getOutputStream().write(("HTTP/1.0 " + status + "\r\nContent-Length: 0\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
          } catch (IOException ignored) {
            // the part is over
          }
        }
      };
      answer.setDaemon(true);
      answer.start();
      ThreadDownloadImageData data = ClientstepReflect.allocate(ThreadDownloadImageData.class);
      new ThreadDownloadImage(data, "http://127.0.0.1:" + server.getLocalPort() + "/skin.png", null).run();
      server.close();
      out.append(status.substring(0, 3)).append('=').append(data.image == null ? "none " : "picture ");
    }
    return out.toString().trim();
  }
}
