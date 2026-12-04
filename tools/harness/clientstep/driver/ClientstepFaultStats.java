package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Harness-boundary stats-file fault ops for {@link ClientstepFaults}: bad MD5 checksums, unknown
 * stat IDs, malformed JSON, fallback chain ({@code .dat}/{@code .old}/{@code .tmp}), legacy file
 * relocation, mixed-case username rename, and unwritable stats files.
 */
final class ClientstepFaultStats {
  private ClientstepFaultStats() {
  }

  static String apply(File runDir, String[] op) throws IOException {
    ClientstepScript.require(op.length >= 3, "fault stats needs MODE");
    File base = new File(runDir, "stats-fault");
    Files.createDirectories(base.toPath());
    switch (op[2]) {
      case "bad-checksum":
        return badChecksum();
      case "unknown-stat":
        return unknownStat();
      case "bad-json":
        return badJson();
      case "fallbacks":
        return fallbacks(new File(base, "fb"));
      case "relocate":
        return relocate(new File(base, "reloc"));
      case "block-write":
        return blockWrite(new File(base, "block"));
      default:
        throw new IllegalArgumentException("unknown fault stats mode: " + op[2]);
    }
  }

  private static String badChecksum() {
    String json = "{\"stats-change\":[{\"" + StatList.startGameStat.statId
        + "\":3}],\"checksum\":\"00000000000000000000000000000000\"}";
    Map<?, ?> parsed = StatFileWriter.func_27177_a(json);
    return "null=" + (parsed == null ? 1 : 0);
  }

  private static String unknownStat() {
    Map<StatBase, Integer> two = new LinkedHashMap<StatBase, Integer>();
    two.put(StatList.startGameStat, Integer.valueOf(4));
    two.put(StatList.createWorldStat, Integer.valueOf(2));
    String valid = StatFileWriter.func_27185_a("Worldline", "local", two);
    StatFileWriter.func_27185_a(null, "local", Collections.<StatBase, Integer>emptyMap());
    int idx = valid.indexOf("[");
    String withUnknown = valid.substring(0, idx + 1) + "{\"999999\":1}," + valid.substring(idx + 1);
    Map<?, ?> parsed = StatFileWriter.func_27177_a(withUnknown);
    return "size=" + (parsed == null ? -1 : parsed.size());
  }

  private static String badJson() {
    Map<?, ?> parsed = StatFileWriter.func_27177_a("{invalid_json:::");
    return "size=" + (parsed == null ? -1 : parsed.size());
  }

  private static String fallbacks(File dir) throws IOException {
    Files.createDirectories(dir.toPath());
    StatFileWriter sfw = emptyWriter();
    StatsSyncher syncher = buildSyncher(sfw, new Session("Worldline", "-"), dir);
    File dat = new File(dir, "stats_worldline.dat");
    File tmp = new File(dir, "stats_worldline.tmp");
    File old = new File(dir, "stats_worldline.old");
    Map<?, ?> none = StatsSyncher.func_27409_a(syncher, dat, tmp, old);
    Files.write(tmp.toPath(), validBytes("Worldline", 5));
    Map<?, ?> fromTmp = StatsSyncher.func_27409_a(syncher, dat, tmp, old);
    Files.write(old.toPath(), validBytes("Worldline", 6));
    Map<?, ?> fromOld = StatsSyncher.func_27409_a(syncher, dat, tmp, old);
    // Triggers NumberFormatException inside func_27408_a while BufferedReader is open!
    String badNum = "{\"stats-change\":[{\"not_an_int\":1}]}";
    Files.write(dat.toPath(), badNum.getBytes(StandardCharsets.UTF_8));
    Map<?, ?> badNumRes = StatsSyncher.func_27409_a(syncher, dat, tmp, old);
    Files.delete(dat.toPath());
    // Directory at dat triggers FileNotFoundException before BufferedReader opens!
    Files.createDirectories(dat.toPath());
    Map<?, ?> unreadable = StatsSyncher.func_27409_a(syncher, dat, tmp, old);
    Files.delete(dat.toPath());
    return "none=" + (none == null ? 1 : 0)
        + " tmp=" + (fromTmp == null ? 0 : fromTmp.size())
        + " old=" + (fromOld == null ? 0 : fromOld.size())
        + " num=" + (badNumRes == null ? 1 : 0)
        + " err=" + (unreadable == null ? 1 : 0);
  }

  private static String relocate(File dir) throws IOException {
    Files.createDirectories(dir.toPath());
    File statsDir = new File(dir, "stats");
    Files.createDirectories(statsDir.toPath());
    Files.write(new File(dir, "stats_MixedUser_unsent.dat").toPath(), validBytes("MixedUser", 7));
    Files.write(new File(statsDir, "stats_MixedUser.dat").toPath(), validBytes("MixedUser", 3));
    Files.write(new File(dir, "stats_existing.dat").toPath(), validBytes("MixedUser", 1));
    Files.write(new File(statsDir, "stats_existing.dat").toPath(), validBytes("MixedUser", 1));
    StatFileWriter writer = new StatFileWriter(new Session("MixedUser", "-"), dir);
    StatsSyncher syncher = (StatsSyncher) ClientstepReflect.get(writer, StatFileWriter.class,
        "@f:net/minecraft/src/StatFileWriter:statsSyncher");
    waitIdle(syncher);
    writer.func_27179_a(null);
    writer.func_27180_b(null);
    writer.func_27187_c(null);
    Map<StatBase, Integer> delta = Collections.singletonMap(
        StatList.startGameStat, Integer.valueOf(2));
    ClientstepReflect.set(syncher, StatsSyncher.class,
        "@f:net/minecraft/src/StatsSyncher:field_27436_c", delta);
    ClientstepReflect.set(syncher, StatsSyncher.class,
        "@f:net/minecraft/src/StatsSyncher:field_27427_l", Integer.valueOf(1));
    ClientstepReflect.set(syncher, StatsSyncher.class,
        "@f:net/minecraft/src/StatsSyncher:field_27426_m", Integer.valueOf(1));
    writer.func_27178_d();
    writer.func_27178_d();
    waitIdle(syncher);
    return "total=" + writer.writeStat(StatList.startGameStat);
  }

  private static String blockWrite(File dir) throws IOException {
    Files.createDirectories(dir.toPath());
    StatFileWriter sfw = emptyWriter();
    StatsSyncher syncher = buildSyncher(sfw, new Session("Worldline", "-"), dir);
    Map<StatBase, Integer> one = Collections.singletonMap(
        StatList.startGameStat, Integer.valueOf(1));
    // Two writable syncs rotate .dat -> .old and delete old .old in func_27410_a.
    syncher.syncStatsFileWithMap(one);
    syncher.syncStatsFileWithMap(one);
    syncher.syncStatsFileWithMap(one);
    File uTmp = new File(dir, "stats_worldline_unsent.tmp");
    File sTmp = new File(dir, "stats_worldline.tmp");
    Files.createDirectories(uTmp.toPath());
    Files.createDirectories(sTmp.toPath());
    syncher.syncStatsFileWithMap(one);
    StatsSyncher.func_27416_a(syncher, true);
    new ThreadStatSyncherSend(syncher, one).run();
    StatsSyncher.func_27416_a(syncher, true);
    StatsSyncher.func_27421_a(syncher, one);
    new ThreadStatSyncherReceive(syncher).run();
    int busyRecv = 0;
    int busySend = 0;
    StatsSyncher.func_27416_a(syncher, true);
    try {
      syncher.func_27418_a();
    } catch (IllegalStateException expected) {
      busyRecv = 1;
    }
    try {
      syncher.func_27424_a(one);
    } catch (IllegalStateException expected) {
      busySend = 1;
    }
    StatsSyncher.func_27416_a(syncher, false);
    Files.delete(uTmp.toPath());
    Files.delete(sTmp.toPath());
    return "busyR=" + busyRecv + " busyS=" + busySend;
  }

  private static StatFileWriter emptyWriter() {
    StatFileWriter sfw = ClientstepReflect.allocate(StatFileWriter.class);
    ClientstepReflect.set(sfw, StatFileWriter.class,
        "@f:net/minecraft/src/StatFileWriter:field_25102_a", new HashMap<Object, Object>());
    ClientstepReflect.set(sfw, StatFileWriter.class,
        "@f:net/minecraft/src/StatFileWriter:field_25101_b", new HashMap<Object, Object>());
    return sfw;
  }

  private static StatsSyncher buildSyncher(StatFileWriter sfw, Session session, File dir) {
    StatsSyncher syncher = ClientstepReflect.allocate(StatsSyncher.class);
    String u = session.username.toLowerCase();
    Class<?> sc = StatsSyncher.class;
    ClientstepReflect.set(syncher, sc, "@f:net/minecraft/src/StatsSyncher:field_27434_e",
        new File(dir, "stats_" + u + "_unsent.dat"));
    ClientstepReflect.set(syncher, sc, "@f:net/minecraft/src/StatsSyncher:field_27433_f",
        new File(dir, "stats_" + u + ".dat"));
    ClientstepReflect.set(syncher, sc, "@f:net/minecraft/src/StatsSyncher:field_27432_g",
        new File(dir, "stats_" + u + "_unsent.tmp"));
    ClientstepReflect.set(syncher, sc, "@f:net/minecraft/src/StatsSyncher:field_27431_h",
        new File(dir, "stats_" + u + ".tmp"));
    ClientstepReflect.set(syncher, sc, "@f:net/minecraft/src/StatsSyncher:field_27430_i",
        new File(dir, "stats_" + u + "_unsent.old"));
    ClientstepReflect.set(syncher, sc, "@f:net/minecraft/src/StatsSyncher:field_27429_j",
        new File(dir, "stats_" + u + ".old"));
    ClientstepReflect.set(syncher, sc, "@f:net/minecraft/src/StatsSyncher:field_27435_d", sfw);
    ClientstepReflect.set(syncher, sc, "@f:net/minecraft/src/StatsSyncher:field_27428_k", session);
    ClientstepReflect.set(sfw, StatFileWriter.class,
        "@f:net/minecraft/src/StatFileWriter:statsSyncher", syncher);
    return syncher;
  }

  private static byte[] validBytes(String user, int value) {
    Map<StatBase, Integer> map = Collections.singletonMap(
        StatList.startGameStat, Integer.valueOf(value));
    return StatFileWriter.func_27185_a(user, "local", map).getBytes(StandardCharsets.UTF_8);
  }

  private static void waitIdle(StatsSyncher syncher) {
    for (int i = 0; i < 200; i++) {
      boolean busy = ((Boolean) ClientstepReflect.get(syncher, StatsSyncher.class,
          "@f:net/minecraft/src/StatsSyncher:field_27438_a")).booleanValue();
      if (!busy) {
        break;
      }
      java.util.concurrent.locks.LockSupport.parkNanos(10_000_000L);
    }
    for (Thread t : Thread.getAllStackTraces().keySet()) {
      if (t instanceof ThreadStatSyncherReceive || t instanceof ThreadStatSyncherSend) {
        try {
          t.join(2000L);
        } catch (InterruptedException ignored) {
          Thread.currentThread().interrupt();
        }
      }
    }
  }
}
