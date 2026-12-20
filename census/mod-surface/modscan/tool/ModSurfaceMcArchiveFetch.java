import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Local-only fetcher for the MCArchive mod corpus of the mod-surface census. It reads the
 * documented MCArchive API v1 ({@code /mods/?game_version=}, {@code /mods/by_slug/{slug}}), keeps
 * every file of every mod version tagged with the requested game version, downloads each one from
 * the {@code archive_url} the API gives (or, when that is absent, the file's {@code direct_url},
 * recorded as an external source), verifies it against the API's SHA-256, and stores it
 * unmodified as {@code <out>/<era>/<sha256>/<filename>} with a local {@code index.tsv}. Requests
 * go one at a time, at most one a second, with backoff on HTTP 429 and 5xx. Nothing it writes may
 * be committed: the files and their names stay under gitignored {@code local/}.
 *
 * <pre>
 * java census/mod-surface/modscan/ModScan.java mcarchive-fetch --era b1.7.3|1.2.5
 *     [--out local/mods-mcarchive] [--max-bytes N] [--dry-run]
 * </pre>
 */
final class ModSurfaceMcArchiveFetch {
  private static final String API = "https://mcarchive.net/api/v1";
  private static final String AGENT = "worldline-census/1.0 (local research)";
  private static final Set<String> ERAS = Set.of("b1.7.3", "1.2.5");
  static final String HEADER = "slug\tname\tversion\tfilename\tsha256\tauthor\tlicense\tloader"
      + "\tsource_url\tsource\tside\tsize";
  private static final long MIN_INTERVAL_MS = 1100;

  private final HttpClient http = HttpClient.newBuilder()
      .followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(30)).build();
  private long nextCall;

  private ModSurfaceMcArchiveFetch() {
  }

  static void run(String[] args) throws Exception {
    String era = null;
    Path out = Path.of("local/mods-mcarchive");
    long maxBytes = 64L << 20;
    boolean dryRun = false;
    for (int i = 1; i < args.length; i++) {
      switch (args[i]) {
        case "--era" -> era = args[++i];
        case "--out" -> out = Path.of(args[++i]);
        case "--max-bytes" -> maxBytes = Long.parseLong(args[++i]);
        case "--dry-run" -> dryRun = true;
        default -> throw new IllegalArgumentException("unknown option: " + args[i]);
      }
    }
    if (!ERAS.contains(era)) {
      throw new IllegalArgumentException("--era must be b1.7.3 or 1.2.5");
    }
    new ModSurfaceMcArchiveFetch().fetch(era, out.resolve(era), maxBytes, dryRun);
  }

  private void fetch(String era, Path dir, long maxBytes, boolean dryRun) throws Exception {
    Files.createDirectories(dir);
    Path indexFile = dir.resolve("index.tsv");
    Map<String, String> index = readIndex(indexFile);
    Map<String, Integer> counts = new TreeMap<>();
    long bytes = 0;
    List<?> mods = (List<?>) getJson(API + "/mods/?game_version="
        + URLEncoder.encode(era, StandardCharsets.UTF_8));
    for (Object m : mods) {
      String slug = str(((Map<?, ?>) m).get("slug"));
      Map<?, ?> mod = (Map<?, ?>) getJson(API + "/mods/by_slug/"
          + URLEncoder.encode(slug, StandardCharsets.UTF_8).replace("+", "%20"));
      String name = str(mod.get("name"));
      List<String> authors = new ArrayList<>();
      for (Object a : list(mod.get("authors"))) {
        authors.add(str(((Map<?, ?>) a).get("name")).replace(',', ' '));
      }
      for (Object vo : list(mod.get("mod_versions"))) {
        Map<?, ?> version = (Map<?, ?>) vo;
        if (!taggedWith(version, era)) {
          continue;
        }
        for (Object fo : list(version.get("files"))) {
          Map<?, ?> file = (Map<?, ?>) fo;
          String fileName = str(file.get("name"));
          String sha = str(file.get("sha256")).toLowerCase(Locale.ROOT);
          String key = slug + "\t" + str(version.get("name")) + "\t" + fileName;
          if (fileName.isEmpty() || fileName.contains("/") || fileName.contains("\\")
              || fileName.startsWith(".")) {
            counts.merge("skip:unsafe-filename", 1, Integer::sum);
            continue;
          }
          if (!sha.matches("[0-9a-f]{64}")) {
            counts.merge("skip:no-api-sha256", 1, Integer::sum);
            continue;
          }
          String url = str(file.get("archive_url"));
          String source = "mcarchive";
          if (url.isEmpty()) {
            url = str(file.get("direct_url"));
            source = url.isEmpty() ? "" : "external:" + host(url);
          }
          if (url.isEmpty() || !url.startsWith("http")) {
            counts.merge("skip:no-download-url", 1, Integer::sum);
            continue;
          }
          if (index.containsKey(key)) {
            String[] row = index.get(key).split("\t", -1);
            String[] loaderSide = ModSurfaceMcArchiveInspect.inspect(
                Files.readAllBytes(dir.resolve(row[4]).resolve(row[3])), fileName);
            row[7] = loaderSide[0];
            row[10] = loaderSide[1];
            index.put(key, String.join("\t", row));
            counts.merge("have:" + row[7], 1, Integer::sum);
            continue;
          }
          if (dryRun) {
            counts.merge("plan:" + source.replaceAll(":.*", ""), 1, Integer::sum);
            continue;
          }
          Path target = dir.resolve(sha).resolve(fileName);
          String outcome = Files.isRegularFile(target) ? "ok"
              : download(url, sha, target, maxBytes);
          if (!"ok".equals(outcome)) {
            counts.merge("skip:" + outcome + ":" + source.replaceAll(":.*", ""), 1, Integer::sum);
            continue;
          }
          byte[] data = Files.readAllBytes(target);
          String[] loaderSide = ModSurfaceMcArchiveInspect.inspect(data, fileName);
          counts.merge("fetch:" + loaderSide[0], 1, Integer::sum);
          bytes += data.length;
          index.put(key, String.join("\t", slug, clean(name), clean(str(version.get("name"))),
              fileName, sha, String.join(",", authors), "", loaderSide[0], url, source,
              loaderSide[1], Long.toString(data.length)));
          writeIndex(indexFile, index);
        }
      }
    }
    writeIndex(indexFile, index);
    counts.forEach((k, v) -> System.out.println(era + " " + k + " " + v));
    System.out.println(era + " mods=" + mods.size() + " files=" + counts.entrySet().stream()
        .filter(e -> e.getKey().startsWith("fetch:")).mapToInt(Map.Entry::getValue).sum()
        + " bytes=" + bytes + (dryRun ? " (dry run)" : ""));
  }

  private static boolean taggedWith(Map<?, ?> version, String era) {
    for (Object g : list(version.get("game_versions"))) {
      if (era.equals(str(((Map<?, ?>) g).get("name")))) {
        return true;
      }
    }
    return false;
  }

  /**
   * Downloads one file to {@code target}; returns {@code ok}, or the reason it was dropped
   * ({@code sha256-mismatch}, {@code over-max-bytes}, {@code http-<code>} or {@code io-error}).
   */
  private String download(String url, String sha, Path target, long maxBytes) throws Exception {
    Files.createDirectories(target.getParent().getParent());
    Path tmp = target.getParent().resolveSibling(".download.part");
    for (int attempt = 0; ; attempt++) {
      HttpResponse<InputStream> response;
      try {
        response = send(url, HttpResponse.BodyHandlers.ofInputStream());
      } catch (IllegalArgumentException error) {
        return "bad-url";
      } catch (IOException error) {
        if (attempt >= 3) {
          return "io-error";
        }
        BoundedSleep.millis(2000L << attempt);
        continue;
      }
      int code = response.statusCode();
      if (code == 200) {
        long size = 0;
        try (InputStream in = response.body(); OutputStream os = Files.newOutputStream(tmp)) {
          byte[] buf = new byte[1 << 16];
          for (int n; (n = in.read(buf)) > 0; ) {
            size += n;
            if (size > maxBytes) {
              break;
            }
            os.write(buf, 0, n);
          }
        } catch (IOException error) {
          Files.deleteIfExists(tmp);
          return "io-error";
        }
        if (size > maxBytes) {
          Files.deleteIfExists(tmp);
          return "over-max-bytes";
        }
        if (!HexDigest.sha256Hex(Files.readAllBytes(tmp)).equals(sha)) {
          Files.delete(tmp);
          return "sha256-mismatch";
        }
        Files.createDirectories(target.getParent());
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        return "ok";
      }
      response.body().close();
      if ((code != 429 && code < 500) || attempt >= 5) {
        return "http-" + code;
      }
      backoff(response, attempt);
    }
  }

  private Object getJson(String url) throws Exception {
    for (int attempt = 0; ; attempt++) {
      HttpResponse<InputStream> response = send(url, HttpResponse.BodyHandlers.ofInputStream());
      try (InputStream in = response.body()) {
        if (response.statusCode() == 200) {
          return JsonLite.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
      }
      int code = response.statusCode();
      if ((code != 429 && code < 500) || attempt >= 6) {
        throw new IOException("HTTP " + code + " for " + response.uri());
      }
      backoff(response, attempt);
    }
  }

  /** Sends one request at a time, at most one a second. */
  private <T> HttpResponse<T> send(String url, HttpResponse.BodyHandler<T> handler)
      throws Exception {
    BoundedSleep.millis(Math.min(60_000L, Math.max(0L, nextCall - System.currentTimeMillis())));
    nextCall = System.currentTimeMillis() + MIN_INTERVAL_MS;
    HttpRequest request = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", AGENT)
        .timeout(Duration.ofMinutes(5)).GET().build();
    try {
      return http.send(request, handler);
    } finally {
      nextCall = Math.max(nextCall, System.currentTimeMillis() + MIN_INTERVAL_MS);
    }
  }

  private static void backoff(HttpResponse<?> response, int attempt) throws Exception {
    long retry = response.headers().firstValueAsLong("retry-after").orElse(0);
    BoundedSleep.millis(Math.min(60_000L, Math.max(retry * 1000, 2000L << attempt)));
  }

  private static Map<String, String> readIndex(Path file) throws IOException {
    Map<String, String> index = new TreeMap<>();
    if (Files.isRegularFile(file)) {
      for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
        String[] p = line.split("\t", -1);
        if (!line.equals(HEADER) && p.length >= 12
            && Files.isRegularFile(file.resolveSibling(p[4]).resolve(p[3]))) {
          index.put(p[0] + "\t" + p[2] + "\t" + p[3], line);
        }
      }
    }
    return index;
  }

  private static void writeIndex(Path file, Map<String, String> index) throws IOException {
    List<String> lines = new ArrayList<>(List.of(HEADER));
    lines.addAll(index.values());
    Path tmp = file.resolveSibling(".index.tsv.part");
    Files.writeString(tmp, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
  }

  private static String host(String url) {
    try {
      String host = URI.create(url).getHost();
      return host == null ? "unknown" : host;
    } catch (IllegalArgumentException error) {
      return "unknown";
    }
  }

  private static List<?> list(Object o) {
    return o instanceof List<?> l ? l : List.of();
  }

  private static String clean(String s) {
    return s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
  }

  private static String str(Object o) {
    return o == null ? "" : clean(o.toString());
  }
}
