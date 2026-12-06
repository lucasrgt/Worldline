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
 * Socket-level Protocol 14 replay client: connects through {@link WireRecorder} to a stepped
 * {@link WireTickServer}, tracks live entity IDs from S2C packets in {@link WireNormalizer}
 * order, and feeds each tick's recorded C2S packets before stepping the server.
 */
final class WireReplayClient {
  private WireReplayClient() {
  }

  static void drive(int gamePort, int ctrlPort, List<WireReplayCodec.Event> schedule)
      throws Exception {
    Map<Integer, List<WireReplayCodec.Event>> byTick = new HashMap<>();
    int maxTick = 0;
    for (WireReplayCodec.Event ev : schedule) {
      byTick.computeIfAbsent(ev.tick(), k -> new ArrayList<>()).add(ev);
      if (ev.tick() > maxTick) maxTick = ev.tick();
    }
    Map<Integer, String> rawToAlias = new LinkedHashMap<>();
    Map<String, Integer> aliasToRaw = Collections.synchronizedMap(new LinkedHashMap<>());
    AtomicLong s2cRead = new AtomicLong();
    Object s2cLock = new Object();
    AtomicReference<Throwable> readerError = new AtomicReference<>();

    Thread s2cThread = null;
    try (Socket ctrlSock = new Socket(InetAddress.getByName("127.0.0.1"), ctrlPort)) {
      ctrlSock.setTcpNoDelay(true);
      ctrlSock.setSoTimeout(60_000);
      BufferedReader ctrlIn = new BufferedReader(
          new InputStreamReader(ctrlSock.getInputStream(), StandardCharsets.UTF_8));
      PrintWriter ctrlOut = new PrintWriter(
          new OutputStreamWriter(ctrlSock.getOutputStream(), StandardCharsets.UTF_8), true);
      try (Socket gameSock = new Socket(InetAddress.getByName("127.0.0.1"), gamePort)) {
        gameSock.setTcpNoDelay(true);
        OutputStream gameOut = new BufferedOutputStream(gameSock.getOutputStream(), 8192);
        ctrlOut.println("ACCEPT 0");
        String acceptReply = ctrlIn.readLine();
        if (!"OK".equals(acceptReply)) {
          throw new IOException("unexpected ACCEPT reply: " + acceptReply);
        }
        s2cThread = new Thread(() -> readS2C(gameSock, rawToAlias, aliasToRaw,
            s2cRead, s2cLock, readerError), "wire-replay-s2c");
        s2cThread.setDaemon(true);
        s2cThread.start();

        long c2sSent = 0;
        for (int tick = 1; tick <= maxTick; tick++) {
          List<WireReplayCodec.Event> events = byTick.get(tick);
          if (events != null) {
            for (WireReplayCodec.Event ev : events) {
              gameOut.write(WireReplayCodec.encode(ev, aliasToRaw));
              c2sSent++;
            }
            gameOut.flush();
          }
          ctrlOut.println("STEP " + c2sSent);
          String reply = ctrlIn.readLine();
          if (reply == null || !reply.startsWith("OK ")) {
            throw new IOException("unexpected STEP reply at tick " + tick + ": " + reply);
          }
          long expectedS2c = Long.parseLong(reply.substring(3).trim());
          awaitS2c(s2cRead, s2cLock, expectedS2c, tick == maxTick, s2cThread);
          if (readerError.get() != null) {
            throw new IOException("S2C reader failed at tick " + tick, readerError.get());
          }
        }
        // Mirror WireTickClient.logoutSingle: one post-disconnect tick before DROP 0 and QUIT.
        ctrlOut.println("STEP " + c2sSent);
        String tailReply = ctrlIn.readLine();
        if (tailReply == null || !tailReply.startsWith("OK ")) {
          throw new IOException("unexpected post-quit STEP reply: " + tailReply);
        }
        ctrlOut.println("DROP 0");
        ctrlIn.readLine();
        ctrlOut.println("QUIT");
        ctrlIn.readLine();
      }
      if (s2cThread != null) s2cThread.join(5_000);
    }
  }

  private static void readS2C(Socket sock, Map<Integer, String> rawToAlias,
      Map<String, Integer> aliasToRaw, AtomicLong count, Object lock,
      AtomicReference<Throwable> error) {
    try {
      WireDecoder.RecordingStream rec = new WireDecoder.RecordingStream(sock.getInputStream());
      DataInputStream in = new DataInputStream(rec);
      int seq = 0;
      while (true) {
        WireDecoder.FramedPacket framed = WireDecoder.readNext(rec, in, WireDecoder.S2C, ++seq, seq);
        if (framed == null) break;
        int id = framed.packet.packetId();
        if (id < 0x1E || id > 0x22) {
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
        synchronized (lock) {
          count.incrementAndGet();
          lock.notifyAll();
        }
      }
    } catch (IOException eof) {
      // socket closed on quit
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
    if (target < 0) return;
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
    synchronized (lock) {
      while (count.get() < target) {
        if (!reader.isAlive()) {
          if (lastTick) return;
          throw new IOException("S2C stream ended early at " + count.get() + " < " + target);
        }
        long remMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
        if (remMs <= 0) {
          throw new IOException("timed out waiting for S2C " + count.get() + " -> " + target);
        }
        lock.wait(Math.min(remMs, 50));
      }
    }
  }
}
