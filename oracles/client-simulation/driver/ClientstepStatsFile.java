package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * The client stats file in {@code client-trace 5}. The vanilla {@code StatsSyncher} writes
 * {@code stats/stats_<user>_unsent.dat} (through {@code .tmp}, keeping the previous file as
 * {@code .old}) whenever a screen opens or closes, the world changes, the periodic send fires and
 * at shutdown. Vanilla lists the entries in HashMap order of StatBase identity hashes, which no
 * two JVMs share, so each file is first read back with the vanilla reader (which checks the MD5
 * checksum) and written again by the vanilla writer with the entries in stat id order. After every
 * observation each file in {@code stats/} whose canonical bytes changed is written as
 * {@code sf TICK PATH SIZE SHA256} ({@code -} once deleted); a {@code statfile} op and shutdown
 * add the canonical text as {@code sfl PATH LINE}, one line per CRLF-separated line.
 */
final class ClientstepStatsFile {
  private final File directory;
  private final Map<String, byte[]> seen = new TreeMap<>();
  private boolean dump;
  private StatsSyncher syncher;
  private String user;

  ClientstepStatsFile(File directory) {
    this.directory = directory;
  }

  /**
   * StatFileWriter(session, dataDir) for a fresh data directory: makes {@code stats/} and builds
   * the StatsSyncher with its six files. The constructor's receive thread (which finds no server
   * copy to read) runs here on the main thread, as the constructor would start it.
   */
  void attach(StatFileWriter stats, Session session) {
    ClientstepScript.require(directory.mkdir(), "stats directory exists before boot: " + directory);
    syncher = ClientstepReflect.allocate(StatsSyncher.class);
    user = session.username;
    file("@f:net/minecraft/src/StatsSyncher:field_27434_e", "stats_" + user.toLowerCase() + "_unsent.dat");
    file("@f:net/minecraft/src/StatsSyncher:field_27433_f", "stats_" + user.toLowerCase() + ".dat");
    file("@f:net/minecraft/src/StatsSyncher:field_27430_i", "stats_" + user.toLowerCase() + "_unsent.old");
    file("@f:net/minecraft/src/StatsSyncher:field_27429_j", "stats_" + user.toLowerCase() + ".old");
    file("@f:net/minecraft/src/StatsSyncher:field_27432_g", "stats_" + user.toLowerCase() + "_unsent.tmp");
    file("@f:net/minecraft/src/StatsSyncher:field_27431_h", "stats_" + user.toLowerCase() + ".tmp");
    ClientstepReflect.set(syncher, StatsSyncher.class, "@f:net/minecraft/src/StatsSyncher:field_27435_d", stats);
    ClientstepReflect.set(syncher, StatsSyncher.class, "@f:net/minecraft/src/StatsSyncher:field_27428_k", session);
    ClientstepReflect.set(stats, StatFileWriter.class, "@f:net/minecraft/src/StatFileWriter:statsSyncher", syncher);
    busy(); // StatsSyncher.func_27418_a
    new ThreadStatSyncherReceive(syncher).run();
  }

  /** StatFileWriter.func_27178_d (every runTick); the send thread it starts runs here instead. */
  void periodic(StatFileWriter stats) {
    boolean changed = (Boolean) ClientstepReflect.get(stats, StatFileWriter.class,
        "@f:net/minecraft/src/StatFileWriter:field_27189_c");
    if (changed && syncher.func_27420_b()) {
      busy(); // StatsSyncher.func_27424_a
      new ThreadStatSyncherSend(syncher, stats.func_27176_a()).run();
    }
    syncher.func_27425_c();
  }

  void requestDump() {
    dump = true;
  }

  void observe(ClientstepObserver out, int tick) throws IOException {
    Map<String, byte[]> now = new TreeMap<>();
    File[] files = directory.listFiles();
    for (File file : files == null ? new File[0] : files)
      now.put(file.getName(), canonical(file.getName(), Files.readAllBytes(file.toPath())));
    for (String name : seen.keySet())
      if (!now.containsKey(name))
        out.line("sf " + tick + " stats/" + name + " -");
    for (Map.Entry<String, byte[]> entry : now.entrySet())
      if (!Arrays.equals(seen.get(entry.getKey()), entry.getValue()))
        out.line("sf " + tick + " stats/" + entry.getKey() + " " + entry.getValue().length + " "
            + ClientstepObserver.sha(entry.getValue()));
    seen.clear();
    seen.putAll(now);
    if (dump)
      for (Map.Entry<String, byte[]> entry : now.entrySet())
        text(out, entry.getKey(), entry.getValue());
    dump = false;
  }

  /** Minecraft.shutdownMinecraftApplet: func_27175_b, then syncStats; then the files and their text. */
  void shutdown(net.minecraft.client.Minecraft mc, ClientstepObserver out, int tick) throws IOException {
    mc.statFileWriter.func_27175_b();
    mc.statFileWriter.syncStats();
    out.line("shutdown");
    dump = true;
    observe(out, tick);
  }

  /** The file as the vanilla writer would write it with its entries in stat id order. */
  private byte[] canonical(String name, byte[] raw) {
    Map<?, ?> parsed = StatFileWriter.func_27177_a(new String(raw, StandardCharsets.UTF_8));
    ClientstepScript.require(parsed != null, "the vanilla reader rejected the checksum of " + name);
    Map<Integer, Object> ids = new TreeMap<>();
    for (Object stat : parsed.keySet())
      ids.put(((StatBase) stat).statId, stat);
    Map<Object, Object> ordered = new LinkedHashMap<>();
    for (Object stat : ids.values())
      ordered.put(stat, parsed.get(stat));
    return StatFileWriter.func_27185_a(user, "local", ordered).getBytes(StandardCharsets.UTF_8);
  }

  private static void text(ClientstepObserver out, String name, byte[] bytes) throws IOException {
    String text = new String(bytes, StandardCharsets.ISO_8859_1);
    for (String line : text.split("\r\n", -1)) {
      ClientstepScript.require(line.indexOf('\r') < 0 && line.indexOf('\n') < 0, "bare line break in " + name);
      out.line("sfl stats/" + name + " " + line);
    }
  }

  private void busy() {
    ClientstepReflect.set(syncher, StatsSyncher.class, "@f:net/minecraft/src/StatsSyncher:field_27427_l", 100);
    StatsSyncher.func_27416_a(syncher, true);
  }

  private void file(String marker, String name) {
    ClientstepReflect.set(syncher, StatsSyncher.class, marker, new File(directory, name));
  }
}
