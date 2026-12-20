import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Local-only fetcher for the launcher-pack mod corpus of the mod-surface census. It plans the
 * Beta 1.7.3 or 1.2.5 builds of classic launcher modpacks ({@link ModSurfacePackSources}),
 * downloads exactly the mod files each build's launcher downloads (never the game or its
 * libraries) plus the build's dedicated-server pack from a launcher host
 * ({@link ModSurfacePackServers}), verifies each against the launcher's MD5 when the API gives
 * one, and stores the mod archives inside ({@link ModSurfacePackStore}) as
 * {@code <out>/<era>/<sha256>/<file>}; bundled server JARs keep only changed jar-mod classes.
 * It writes {@code <out>/<era>/index.tsv}, one manifest per pack build under
 * {@code <out>/packs/} and {@code <out>/<era>/skipped.tsv}. Nothing it writes may be committed.
 *
 * <pre>
 * java census/mod-surface/modscan/ModScan.java launcherpacks-fetch --era b1.7.3|1.2.5
 *     [--out local/mods-launcherpacks]
 *     [--sources technic,technic-legacy,ftb-legacy,atlauncher,servers]
 *     [--max-bytes N] [--dry-run]
 * </pre>
 */
final class ModSurfacePackFetch {
  static final String HEADER = "pack\tbuild\tmod\tversion\tfile\tsha256\tsource_url\tpath"
      + "\tentry\tside\tpack_side\tnote";
  private static final List<String> OTHER_CORPORA =
      List.of("mods", "mods-community", "mods-mcarchive");

  private ModSurfacePackFetch() {
  }

  /** The outcome of one download, shared by every build that lists the same file. */
  record Download(String status, long bytes, String sha256, List<ModSurfacePackStore.Unit> units,
      List<String> notes, String eraMismatch) {
  }

  static void run(String[] args, Path root) throws Exception {
    String era = null;
    Path out = root.resolve("local/mods-launcherpacks");
    List<String> sources = List.of("technic", "technic-legacy", "ftb-legacy", "atlauncher",
        "servers");
    long maxBytes = 512L << 20;
    boolean dryRun = false;
    for (int i = 1; i < args.length; i++) {
      switch (args[i]) {
        case "--era" -> era = args[++i];
        case "--out" -> out = Path.of(args[++i]).toAbsolutePath();
        case "--sources" -> sources = Arrays.asList(args[++i].split(","));
        case "--max-bytes" -> maxBytes = Long.parseLong(args[++i]);
        case "--dry-run" -> dryRun = true;
        default -> throw new IllegalArgumentException("unknown option: " + args[i]);
      }
    }
    if (!"b1.7.3".equals(era) && !"1.2.5".equals(era)) {
      throw new IllegalArgumentException("--era must be b1.7.3 or 1.2.5");
    }
    Path localRoot = out.getParent();
    Files.createDirectories(out.resolve(era));
    Files.createDirectories(out.resolve("packs"));
    List<Path> vanilla = new ArrayList<>();
    for (String side : List.of("client", "server")) {
      Path jar = ModScanMain.discoverArtifact(root, "games/" + era + "/artifacts/minecraft-" + era + "-" + side
          + ".properties");
      if (jar == null || !Files.isRegularFile(jar)) {
        throw new IllegalStateException("missing official " + era + " " + side + " JAR");
      }
      vanilla.add(jar);
    }
    ModSurfacePackHttp http = new ModSurfacePackHttp();
    ModSurfacePackSources planner = new ModSurfacePackSources(http, era);
    List<ModSurfacePackSources.PackBuild> builds = planner.plan(sources);
    ModSurfacePackStore store = new ModSurfacePackStore(era, out, localRoot, vanilla,
        OTHER_CORPORA);
    Map<String, Download> cache = ModSurfacePackManifest.readCache(out.resolve("packs"), era);
    List<String> index = new ArrayList<>();
    List<String> skipped = new ArrayList<>(planner.skipped);
    TreeSet<String> uniqueUnits = new TreeSet<>();
    long uniqueBytes = 0;
    TreeSet<String> seenDownloads = new TreeSet<>();
    for (ModSurfacePackSources.PackBuild b : builds) {
      Map<ModSurfacePackSources.ModRef, Download> results = new java.util.LinkedHashMap<>();
      String mismatch = null;
      for (ModSurfacePackSources.ModRef m : b.mods()) {
        Download d = m.note().equals("manual-download") ? new Download("manual-download", 0, "",
            List.of(), List.of(), null) : cache.getOrDefault(key(m), cache.get("url:" + m.url()));
        if (d == null) {
          d = dryRun ? new Download("planned", 0, "", List.of(), List.of(), null)
              : fetchOne(http, store, out, m, maxBytes);
          if (!d.status().equals("planned") && !d.status().startsWith("retry:")) {
            cache.put(d.status().equals("ok") ? key(m) : "url:" + m.url(), d);
          }
        }
        results.put(m, d);
        mismatch = mismatch != null ? mismatch : d.eraMismatch();
        if (seenDownloads.add(key(m))) {
          uniqueBytes += d.bytes();
        }
      }
      ModSurfacePackManifest.write(out.resolve("packs").resolve(b.id() + ".json"), b, era,
          results, mismatch);
      long bytes = 0;
      int files = 0;
      for (Map.Entry<ModSurfacePackSources.ModRef, Download> e : results.entrySet()) {
        ModSurfacePackSources.ModRef m = e.getKey();
        Download d = e.getValue();
        bytes += d.bytes();
        if (!d.status().equals("ok")) {
          skipped.add(String.join("\t", b.source() + "." + b.pack(), b.build(), m.name(),
              m.url(), d.status()));
        }
        for (ModSurfacePackStore.Unit u : mismatch == null ? d.units()
            : List.<ModSurfacePackStore.Unit>of()) {
          files++;
          uniqueUnits.add(u.sha256());
          index.add(String.join("\t", b.source() + "." + b.pack(), b.build(), m.name(),
              m.version(), u.file(), u.sha256(), m.url(), u.path(), u.entry(), u.side(),
              m.side(), String.join(",", u.note(), m.note()).replaceAll("^,|,$", "")));
        }
      }
      System.out.println(era + " build " + b.id() + " mods=" + b.mods().size() + " files="
          + files + " bytes=" + bytes + (mismatch == null ? "" : " EXCLUDED: " + mismatch));
      if (mismatch != null) {
        skipped.add(String.join("\t", b.source() + "." + b.pack(), b.build(), "-", "-",
            "era-mismatch: " + mismatch));
      }
    }
    java.util.Collections.sort(index);
    index.add(0, HEADER);
    Files.writeString(out.resolve(era).resolve("index.tsv"), String.join("\n", index) + "\n",
        StandardCharsets.UTF_8);
    skipped.add(0, "pack\tbuild\tmod\turl\treason");
    Files.writeString(out.resolve(era).resolve("skipped.tsv"), String.join("\n", skipped) + "\n",
        StandardCharsets.UTF_8);
    System.out.println(era + " builds=" + builds.size() + " unique-files=" + uniqueUnits.size()
        + " downloaded-bytes=" + uniqueBytes + " requests=" + http.requests()
        + (dryRun ? " (dry run)" : ""));
  }

  static String key(ModSurfacePackSources.ModRef m) {
    return m.md5() != null && m.md5().matches("[0-9a-f]{32}") ? "md5:" + m.md5()
        : "url:" + m.url();
  }

  private static Download fetchOne(ModSurfacePackHttp http, ModSurfacePackStore store, Path out,
      ModSurfacePackSources.ModRef m, long maxBytes) throws Exception {
    Path tmp = out.resolve(".download.part");
    try {
      long size;
      try {
        size = http.download(m.url(), tmp, maxBytes);
      } catch (ModSurfacePackHttp.Failure f) {
        String status = f.status == 0 ? f.getMessage().startsWith("HTML") ? "html-page"
            : "over-max-bytes" : "http-" + f.status;
        boolean transient_ = f.status < 0 || f.status >= 500 || f.status == 429;
        return new Download(transient_ ? "retry:" + status : status, 0, "", List.of(),
            List.of(), null);
      }
      MessageDigest md5 = MessageDigest.getInstance("MD5");
      MessageDigest sha = HexDigest.sha256();
      try (java.io.InputStream in = Files.newInputStream(tmp)) {
        byte[] buffer = new byte[1 << 16];
        for (int n; (n = in.read(buffer)) > 0; ) {
          md5.update(buffer, 0, n);
          sha.update(buffer, 0, n);
        }
      }
      if (m.md5() != null && m.md5().matches("[0-9a-f]{32}")
          && !HexFormat.of().formatHex(md5.digest()).equals(m.md5())) {
        return new Download("md5-mismatch", size, "", List.of(), List.of(), null);
      }
      String sha256 = HexDigest.hex(sha.digest());
      String name = m.url().replaceAll("[?#].*$", "");
      name = java.net.URLDecoder.decode(name.substring(name.lastIndexOf('/') + 1),
          StandardCharsets.UTF_8);
      ModSurfacePackStore.Result r;
      try {
        r = store.units(tmp, name, m.side());
      } catch (java.util.zip.ZipException notZip) {
        return new Download("not-an-archive", size, sha256, List.of(), List.of(), null);
      }
      return new Download("ok", size, sha256, r.units(), r.notes(), r.eraMismatch());
    } finally {
      Files.deleteIfExists(tmp);
    }
  }
}
