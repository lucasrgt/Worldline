import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;

/**
 * Socket-level lockstep replay driver for a Lazuli playtest report or frozen regression case.
 * Drives idle ticks before the first accept, sequential or 2-client concurrent connections,
 * console commands, lossless C2S frames from {@code frames.tsv}, and clean socket shutdowns.
 */
final class WireReportClient {
  private static final class Conn {
    final int connId;
    final int slot;
    final Socket socket;
    final OutputStream out;
    final AtomicLong s2cRead;
    final Thread reader;
    long c2sSent;

    Conn(int connId, int slot, Socket socket, AtomicLong s2cRead, Thread reader)
        throws IOException {
      this.connId = connId;
      this.slot = slot;
      this.socket = socket;
      this.out = new BufferedOutputStream(socket.getOutputStream(), 8192);
      this.s2cRead = s2cRead;
      this.reader = reader;
    }
  }

  private WireReportClient() {
  }

  static void drive(int gamePort, int ctrlPort, WireReportBundle.Bundle bundle) throws Exception {
    Map<Integer, List<WireReportBundle.ScheduledC2S>> c2sByTick = new HashMap<>();
    for (WireReportBundle.ScheduledC2S ev : bundle.c2sSchedule()) {
      c2sByTick.computeIfAbsent(ev.tick(), k -> new ArrayList<>()).add(ev);
    }
    Map<Integer, List<WireReportFrames.Lifecycle>> lifeByTick = new HashMap<>();
    for (WireReportFrames.Lifecycle ev : bundle.lifecycle()) {
      if (ev.tick() <= bundle.endTick()) {
        lifeByTick.computeIfAbsent(ev.tick(), k -> new ArrayList<>()).add(ev);
      }
    }
    int slotCount = bundle.multi() ? 2 : 1;
    Conn[] slots = new Conn[slotCount];
    Map<Integer, Conn> byConn = new HashMap<>();
    List<Thread> allReaders = new ArrayList<>();
    Map<Integer, String> liveRawToAlias = new LinkedHashMap<>();
    Map<String, Integer> liveAliasToRaw = Collections.synchronizedMap(new LinkedHashMap<>());
    Object s2cLock = new Object();
    AtomicReference<Throwable> readerError = new AtomicReference<>();

    try (Socket ctrlSock = new Socket(InetAddress.getByName("127.0.0.1"), ctrlPort)) {
      ctrlSock.setTcpNoDelay(true);
      ctrlSock.setSoTimeout(120_000);
      BufferedReader ctrlIn = new BufferedReader(
          new InputStreamReader(ctrlSock.getInputStream(), StandardCharsets.UTF_8));
      PrintWriter ctrlOut = new PrintWriter(
          new OutputStreamWriter(ctrlSock.getOutputStream(), StandardCharsets.UTF_8), true);
      try {
        int endTick = bundle.endTick();
        for (int t = 0; t <= endTick; t++) {
          List<WireReportFrames.Lifecycle> atT = lifeByTick.get(t);
          if (atT != null) {
            for (WireReportFrames.Lifecycle ev : atT) {
              if ("ACCEPT".equals(ev.kind())) {
                int slot = bundle.multi() ? ev.conn() : 0;
                if (slots[slot] != null) {
                  dropSlot(slots, byConn, slot, ctrlOut, ctrlIn);
                }
                Conn c = openConn(gamePort, ev.conn(), slot, ctrlOut, ctrlIn, bundle.multi(),
                    liveRawToAlias, liveAliasToRaw, s2cLock, readerError);
                slots[slot] = c;
                byConn.put(ev.conn(), c);
                allReaders.add(c.reader);
              } else if ("COMMAND".equals(ev.kind())) {
                sendOk(ctrlOut, ctrlIn, "COMMAND " + ev.text());
              }
            }
          }
          if (t == endTick) {
            break;
          }
          int nextTick = t + 1;
          List<WireReportBundle.ScheduledC2S> packets = c2sByTick.get(nextTick);
          if (packets != null) {
            for (WireReportBundle.ScheduledC2S pkt : packets) {
              Conn c = byConn.get(pkt.conn());
              if (c == null) {
                throw new IOException("C2S packet at t=" + nextTick + " for unaccepted conn "
                    + pkt.conn());
              }
              byte[] bytes = WireReportFrames.patchEntityIds(pkt.raw(),
                  bundle.recordedEntityAliases(), liveAliasToRaw);
              c.out.write(bytes);
              c.c2sSent++;
            }
            for (Conn c : slots) {
              if (c != null) {
                c.out.flush();
              }
            }
          }
          List<WireReportFrames.Lifecycle> nextLife = lifeByTick.get(nextTick);
          if (nextLife != null) {
            for (WireReportFrames.Lifecycle ev : nextLife) {
              if ("ENDED".equals(ev.kind())) {
                Conn c = byConn.get(ev.conn());
                if (c != null) {
                  shutdownOutputQuietly(c.socket);
                  BoundedSleep.millis(200);
                }
              }
            }
          }
          stepOnce(slots, nextTick, nextTick == endTick, ctrlOut, ctrlIn, s2cLock, readerError);
          if (nextLife != null) {
            for (WireReportFrames.Lifecycle ev : nextLife) {
              if ("CLOSED".equals(ev.kind())) {
                Conn c = byConn.get(ev.conn());
                if (c != null && slots[c.slot] == c) {
                  dropSlot(slots, byConn, c.slot, ctrlOut, ctrlIn);
                }
              }
            }
          }
        }
        for (int i = 0; i < slots.length; i++) {
          if (slots[i] != null) {
            dropSlot(slots, byConn, i, ctrlOut, ctrlIn);
          }
        }
        sendOk(ctrlOut, ctrlIn, "QUIT");
      } finally {
        for (Conn c : slots) {
          if (c != null) {
            closeQuietly(c.socket);
          }
        }
        for (Thread th : allReaders) {
          th.join(5_000);
        }
      }
    }
  }

  private static Conn openConn(int gamePort, int connId, int slot, PrintWriter ctrlOut,
      BufferedReader ctrlIn, boolean multi, Map<Integer, String> rawToAlias,
      Map<String, Integer> aliasToRaw, Object s2cLock, AtomicReference<Throwable> error)
      throws Exception {
    Socket gameSock = new Socket(InetAddress.getByName("127.0.0.1"), gamePort);
    gameSock.setTcpNoDelay(true);
    sendOk(ctrlOut, ctrlIn, "ACCEPT " + slot);
    AtomicLong s2cRead = new AtomicLong();
    Thread reader = new Thread(() -> readS2C(gameSock, multi, rawToAlias, aliasToRaw, s2cRead,
        s2cLock, error), "wire-report-s2c-" + connId);
    reader.setDaemon(true);
    Conn c = new Conn(connId, slot, gameSock, s2cRead, reader);
    reader.start();
    return c;
  }

  private static void stepOnce(Conn[] slots, int tick, boolean lastTick, PrintWriter ctrlOut,
      BufferedReader ctrlIn, Object s2cLock, AtomicReference<Throwable> error) throws Exception {
    StringBuilder cmd = new StringBuilder("STEP");
    for (Conn c : slots) {
      cmd.append(' ').append(c != null ? c.c2sSent : -1L);
    }
    ctrlOut.println(cmd.toString());
    String reply = ctrlIn.readLine();
    if (reply == null || !reply.startsWith("OK")) {
      throw new IOException("unexpected STEP reply at t=" + tick + ": " + reply);
    }
    String[] parts = reply.trim().split("\\s+");
    for (int i = 0; i < slots.length && i + 1 < parts.length; i++) {
      Conn c = slots[i];
      if (c == null) {
        continue;
      }
      long expected = Long.parseLong(parts[i + 1]);
      awaitS2c(c.s2cRead, s2cLock, expected, lastTick, c.reader);
    }
    if (error.get() != null) {
      throw new IOException("S2C reader failed at t=" + tick, error.get());
    }
  }

  private static void dropSlot(Conn[] slots, Map<Integer, Conn> byConn, int slot,
      PrintWriter ctrlOut, BufferedReader ctrlIn) throws IOException {
    Conn c = slots[slot];
    if (c == null) {
      return;
    }
    slots[slot] = null;
    byConn.remove(c.connId);
    closeQuietly(c.socket);
    sendOk(ctrlOut, ctrlIn, "DROP " + slot);
  }

  private static void sendOk(PrintWriter ctrlOut, BufferedReader ctrlIn, String cmd)
      throws IOException {
    ctrlOut.println(cmd);
    String reply = ctrlIn.readLine();
    if (!"OK".equals(reply)) {
      throw new IOException("unexpected reply to '" + cmd + "': " + reply);
    }
  }

  private static void readS2C(Socket sock, boolean multi, Map<Integer, String> rawToAlias,
      Map<String, Integer> aliasToRaw, AtomicLong count, Object lock,
      AtomicReference<Throwable> error) {
    try {
      WireDecoder.RecordingStream rec = new WireDecoder.RecordingStream(sock.getInputStream());
      DataInputStream in = new DataInputStream(rec);
      int seq = 0;
      while (true) {
        WireDecoder.FramedPacket framed = WireDecoder.readNext(rec, in, WireDecoder.S2C,
            ++seq, seq);
        if (framed == null) {
          break;
        }
        int id = framed.packet.packetId();
        if (multi || id < 0x1E || id > 0x22) {
          synchronized (lock) {
            Matcher m = WireNormalizer.ENTITY_REF.matcher(framed.packet.rawFields());
            while (m.find()) {
              int rawId = Integer.parseInt(m.group(1));
              if (!rawToAlias.containsKey(rawId)) {
                String alias = "E" + (rawToAlias.size() + 1);
                rawToAlias.put(rawId, alias);
                aliasToRaw.put(alias, rawId);
              }
            }
          }
        }
        synchronized (lock) {
          count.incrementAndGet();
          lock.notifyAll();
        }
      }
    } catch (IOException eof) {
      // socket closed on disconnect or end of cut
    } catch (Throwable t) {
      error.set(t);
    } finally {
      synchronized (lock) {
        lock.notifyAll();
      }
    }
  }

  private static void awaitS2c(AtomicLong count, Object lock, long target, boolean lastTick,
      Thread reader) throws InterruptedException, IOException {
    if (target < 0) {
      return;
    }
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
    synchronized (lock) {
      while (count.get() < target) {
        if (!reader.isAlive()) {
          if (lastTick) {
            return;
          }
          // Server may have closed the connection cleanly after disconnect/timeout.
          return;
        }
        long remMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
        if (remMs <= 0) {
          throw new IOException("timed out waiting for S2C " + count.get() + " -> " + target);
        }
        lock.wait(Math.min(remMs, 50));
      }
    }
  }

  private static void shutdownOutputQuietly(Socket socket) {
    try {
      socket.shutdownOutput();
    } catch (IOException ignored) {
    }
  }

  private static void closeQuietly(Socket socket) {
    try {
      socket.close();
    } catch (IOException ignored) {
    }
  }
}
