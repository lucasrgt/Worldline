package worldline.direct;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * Looks for the seeds of {@link DirectCalls}: under JaCoCo, on the official game, it calls each listed
 * method with one seed after another and keeps those that reach code no frozen case reached. The folder
 * given as {@code search FOLDER ROUNDS} holds {@code targets.tsv} (official and mapped name), the
 * {@code *.exec} files of the frozen cases, and gets {@code found.tsv}.
 */
public final class DirectSearch {
  private static final long LIMIT = TimeUnit.MILLISECONDS.toNanos(150);
  private final Map<String, boolean[]> covered = new HashMap<>();
  private final Object lock = new Object();
  private final Thread caller = Thread.currentThread();
  private long started;
  private int sent, caught;
  private boolean over;
  private final List<String> ends = new ArrayList<>();

  private DirectSearch() {
  }

  @SuppressWarnings("ThreadDeath")
  public static String run(DirectCalls calls, String folder, int rounds) throws IOException {
    DirectSearch search = new DirectSearch();
    Path at = Paths.get(folder);
    try (java.util.stream.Stream<Path> files = Files.list(at)) {
      for (Path file : (Iterable<Path>) files.filter(one -> one.toString().endsWith(".exec"))::iterator)
        search.load(file);
    }
    Thread guard = new Thread(search::guard, "direct-search-guard");
    guard.setDaemon(true);
    guard.start();
    List<String> found = new ArrayList<>();
    int targets = 0;
    for (String line : Files.readAllLines(at.resolve("targets.tsv"), StandardCharsets.UTF_8)) {
      String[] names = line.split("\t");
      System.err.println("direct search: " + names[1]);
      try {
        search.target(calls, names, rounds, names.length > 2 ? names[2] : "", found);
      } catch (Error late) {
        Thread.interrupted();
      }
      targets++;
      Files.write(at.resolve("turns.tsv"), search.ends, StandardCharsets.UTF_8);
      if (!found.isEmpty())
        Files.write(at.resolve("found.tsv"), found, StandardCharsets.UTF_8);
    }
    search.over = true;
    return targets + " targets, " + found.size() + " seeds";
  }

  private void target(DirectCalls calls, String[] names, int rounds, String known, List<String> found) {
    Executable target = calls.target(names[0], names[1]);
    boolean[] probes = probes(target.getDeclaringClass());
    String owner = target.getDeclaringClass().getName();
    boolean[] before = covered.get(owner);
    if (probes == null)
      return;
    before = before == null || before.length != probes.length ? new boolean[probes.length] : before;
    covered.put(owner, before);
    String[] seeds = known.isEmpty() ? new String[0] : known.split(",");
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(Long.getLong("worldline.direct.seconds", 4));
    int turns = 0;
    for (int i = -seeds.length; i < rounds && System.nanoTime() < end; i++) {
      String seed = i < 0 ? seeds[i + seeds.length] : i % 4 == 0 ? String.valueOf(i / 4)
          : (i % 4 == 1 ? "f" : "g") + i;
      Arrays.fill(probes, false);
      turns++;
      String line = guarded(calls, target, seed);
      boolean fresh = false;
      for (int k = 0; k < probes.length; k++)
        fresh |= probes[k] && !before[k];
      if (!fresh || line == null)
        continue;
      for (int k = 0; k < probes.length; k++)
        before[k] |= probes[k];
      found.add(names[0] + "\t" + names[1] + "\t" + seed + "\t" + line);
    }
    ends.add(turns + "\t" + names[1]);
  }

  /** Null when the call did not end in time or ran out of stack or memory. */
  @SuppressWarnings("ThreadDeath")
  private String guarded(DirectCalls calls, Executable target, String seed) {
    try {
      long begin = System.nanoTime();
      synchronized (lock) {
        started = begin;
      }
      String line = calls.call(target, seed);
      synchronized (lock) {
        started = 0;
      }
      if (Thread.activeCount() > 200) { // a target that starts threads would fill the machine with them
        System.err.println("direct search: ended by " + Thread.activeCount() + " threads");
        Runtime.getRuntime().halt(3);
      }
      return line.startsWith("StackOverflow") || line.startsWith("OutOfMemory")
          || System.nanoTime() - begin > LIMIT / 3 ? null : line;
    } catch (RuntimeException | Error late) { // the values could not be made, or the stop came meanwhile
      caught = sent;
      return null;
    } finally {
      drain();
    }
  }

  /** Waits for a stop that was sent while the call came to its end, so that it does not hit what comes next. */
  @SuppressWarnings("ThreadDeath")
  private void drain() {
    synchronized (lock) {
      started = 0;
    }
    for (int turn = 0; caught < sent && turn < 20; turn++)
      try {
        Thread.sleep(5);
      } catch (InterruptedException woken) {
        turn--;
      } catch (Error late) {
        caught = sent;
      }
    caught = sent;
    Thread.interrupted();
  }

  @SuppressWarnings("deprecation")
  private void guard() {
    while (!over) {
      LockSupport.parkNanos(LIMIT / 5);
      synchronized (lock) {
        if (started != 0 && System.nanoTime() - started > LIMIT) {
          started = System.nanoTime(); // again if the game catches it
          sent++;
          caller.stop();
        }
      }
    }
  }

  private static boolean[] probes(Class<?> owner) {
    try {
      Method method = owner.getDeclaredMethod("$jacocoInit");
      method.setAccessible(true);
      return (boolean[]) method.invoke(null);
    } catch (ReflectiveOperationException absent) {
      return null;
    }
  }

  /** The probes of JaCoCo's execution file, joined over the frozen cases. */
  private void load(Path file) throws IOException {
    try (InputStream bytes = new java.io.BufferedInputStream(Files.newInputStream(file));
        DataInputStream in = new DataInputStream(bytes)) {
      for (int block = in.read(); block >= 0; block = in.read())
        if (block == 0x01) {
          in.readUnsignedShort();
          in.readUnsignedShort();
        } else if (block == 0x10) {
          in.readUTF();
          in.readLong();
          in.readLong();
        } else {
          in.readLong();
          String name = in.readUTF().replace('/', '.');
          int length = 0, part;
          int shift = 0;
          do {
            part = in.readUnsignedByte();
            length |= (part & 0x7F) << shift;
            shift += 7;
          } while ((part & 0x80) != 0);
          boolean[] some = covered.get(name);
          some = some == null || some.length != length ? new boolean[length] : some;
          covered.put(name, some);
          for (int i = 0, bits = 0; i < length; i++, bits >>>= 1) {
            if (i % 8 == 0)
              bits = in.readUnsignedByte();
            some[i] |= (bits & 1) == 1;
          }
        }
    }
  }
}
