import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Local-only fetcher for the community mod corpus of the mod-surface census. It searches the
 * public Modrinth API v2 for mod projects with a Beta 1.7.3 or 1.2.5 version, picks each
 * project's newest version for that game version on a fitting loader, downloads only that
 * version's primary file one at a time, verifies it against Modrinth's SHA-512, and stores it
 * content-addressed as {@code <out>/<era>/<sha256>/<filename>} with a local {@code index.tsv}.
 * Nothing it writes may be committed: the files and their names stay under gitignored
 * {@code local/}.
 *
 * <pre>
 * java census/mod-surface/modscan/ModScan.java community-fetch --era b1.7.3|1.2.5
 *     [--out local/mods-community] [--max-bytes N] [--dry-run]
 * </pre>
 */
final class ModSurfaceFetch {
  private static final String API = "https://api.modrinth.com/v2";
  private static final String AGENT = "worldline-census/1.0 (local research)";
  /** Loader tags whose builds run on the vanilla game; bta-babric targets Better Than Adventure. */
  private static final Map<String, Set<String>> LOADERS = Map.of(
      "b1.7.3", Set.of("modloader", "risugami", "babric", "fabric", "legacy-fabric", "ornithe",
          "forge", "java-agent", "nilloader"),
      "1.2.5", Set.of("forge", "modloader", "risugami", "fabric", "legacy-fabric", "ornithe",
          "babric", "java-agent", "nilloader", "liteloader"));
  private static final String HEADER = "source\tproject_id\tversion_id\tfilename\tsha256\tlicense"
      + "\tloaders\tdate_published\tsize";

  private final HttpClient http = HttpClient.newBuilder()
      .followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(30)).build();
  private long nextCall;

  private ModSurfaceFetch() {
  }

  static void run(String[] args) throws Exception {
    String era = null;
    Path out = Path.of("local/mods-community");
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
    if (!LOADERS.containsKey(era)) {
      throw new IllegalArgumentException("--era must be b1.7.3 or 1.2.5");
    }
    new ModSurfaceFetch().fetch(era, out.resolve(era), maxBytes, dryRun);
  }

  private void fetch(String era, Path dir, long maxBytes, boolean dryRun) throws Exception {
    Files.createDirectories(dir);
    Map<String, String> index = readIndex(dir.resolve("index.tsv"));
    Map<String, Integer> counts = new TreeMap<>();
    long bytes = 0;
    for (Map<?, ?> hit : search(era)) {
      String project = str(hit.get("project_id"));
      Map<?, ?> version = newest(era, project);
      if (version == null) {
        counts.merge("skip:no-vanilla-loader", 1, Integer::sum);
        continue;
      }
      Map<?, ?> file = primaryFile(version);
      long size = Long.parseLong(str(file.get("size")));
      String name = str(file.get("filename"));
      if (size > maxBytes) {
        counts.merge("skip:over-max-bytes", 1, Integer::sum);
        continue;
      }
      if (name.contains("/") || name.contains("\\") || name.startsWith(".")) {
        counts.merge("skip:unsafe-filename", 1, Integer::sum);
        continue;
      }
      String key = project + "\t" + str(version.get("id"));
      String loaders = String.join(",", strings(version.get("loaders")));
      String sha256 = dryRun || index.containsKey(key) ? "" : download(str(file.get("url")),
          str(((Map<?, ?>) file.get("hashes")).get("sha512")), dir, name);
      counts.merge(sha256 == null ? "skip:sha512-mismatch" : "fetch:" + loaders, 1, Integer::sum);
      bytes += sha256 == null ? 0 : size;
      if (sha256 == null || sha256.isEmpty()) {
        continue;
      }
      index.put(key, String.join("\t", "modrinth", project, str(version.get("id")), name,
          sha256, str(hit.get("license")), loaders, str(version.get("date_published")),
          Long.toString(size)));
      writeIndex(dir.resolve("index.tsv"), index);
    }
    counts.forEach((k, v) -> System.out.println(era + " " + k + " " + v));
    System.out.println(era + " files=" + counts.entrySet().stream()
        .filter(e -> e.getKey().startsWith("fetch:")).mapToInt(Map.Entry::getValue).sum()
        + " bytes=" + bytes + (dryRun ? " (dry run)" : ""));
  }

  private List<Map<?, ?>> search(String era) throws Exception {
    List<Map<?, ?>> hits = new ArrayList<>();
    String facets = "[[\"versions:" + era + "\"],[\"project_type:mod\"]]";
    for (int offset = 0; ; offset += 100) {
      Map<?, ?> page = (Map<?, ?>) getJson(API + "/search?limit=100&index=newest&offset="
          + offset + "&facets=" + URLEncoder.encode(facets, StandardCharsets.UTF_8));
      for (Object hit : (List<?>) page.get("hits")) {
        hits.add((Map<?, ?>) hit);
      }
      if (offset + 100 >= Integer.parseInt(str(page.get("total_hits")))) {
        return hits;
      }
    }
  }

  /** The project's newest version for {@code era} on a vanilla-game loader, or null. */
  private Map<?, ?> newest(String era, String project) throws Exception {
    String query = URLEncoder.encode("[\"" + era + "\"]", StandardCharsets.UTF_8);
    Map<?, ?> best = null;
    for (Object o : (List<?>) getJson(API + "/project/" + project + "/version?game_versions="
        + query)) {
      Map<?, ?> v = (Map<?, ?>) o;
      List<String> loaders = strings(v.get("loaders"));
      boolean fits = loaders.stream().anyMatch(LOADERS.get(era)::contains);
      boolean btaOnly = loaders.contains("bta-babric") && !loaders.contains("babric");
      if (fits && !btaOnly && !((List<?>) v.get("files")).isEmpty() && (best == null
          || str(v.get("date_published")).compareTo(str(best.get("date_published"))) > 0)) {
        best = v;
      }
    }
    return best;
  }

  private static Map<?, ?> primaryFile(Map<?, ?> version) {
    List<?> files = (List<?>) version.get("files");
    for (Object f : files) {
      if ("true".equals(str(((Map<?, ?>) f).get("primary")))) {
        return (Map<?, ?>) f;
      }
    }
    return (Map<?, ?>) files.get(0);
  }

  /** Downloads one file, or returns null when it does not match Modrinth's SHA-512. */
  private String download(String url, String sha512, Path dir, String name) throws Exception {
    Path tmp = dir.resolve(".download.part");
    for (int attempt = 0; ; attempt++) {
      HttpResponse<Path> response = send(url, HttpResponse.BodyHandlers.ofFile(tmp));
      if (response.statusCode() == 200) {
        byte[] data = Files.readAllBytes(tmp);
        if (!sha512(data).equalsIgnoreCase(sha512)) {
          Files.delete(tmp);
          return null;
        }
        String sha256 = HexDigest.sha256Hex(data);
        Path target = dir.resolve(sha256).resolve(name);
        Files.createDirectories(target.getParent());
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        return sha256;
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
      backoff(response, attempt);
    }
  }

  /** Sends one request at a time, at most about four a second, under the API's 300/minute. */
  private <T> HttpResponse<T> send(String url, HttpResponse.BodyHandler<T> handler)
      throws Exception {
    BoundedSleep.millis(Math.min(60_000L, Math.max(0L, nextCall - System.currentTimeMillis())));
    nextCall = System.currentTimeMillis() + 250;
    HttpRequest request = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", AGENT)
        .timeout(Duration.ofMinutes(5)).GET().build();
    HttpResponse<T> response = http.send(request, handler);
    String remaining = response.headers().firstValue("x-ratelimit-remaining").orElse("");
    if (remaining.equals("0") || remaining.equals("1")) {
      long reset = response.headers().firstValueAsLong("x-ratelimit-reset").orElse(60);
      nextCall = System.currentTimeMillis() + reset * 1000;
    }
    return response;
  }

  private static void backoff(HttpResponse<?> response, int attempt) throws Exception {
    int code = response.statusCode();
    if ((code != 429 && code < 500) || attempt >= 6) {
      throw new IOException("HTTP " + code + " for " + response.uri());
    }
    long retry = response.headers().firstValueAsLong("retry-after").orElse(0);
    BoundedSleep.millis(Math.min(60_000L, Math.max(retry * 1000, 2000L << attempt)));
  }

  private static Map<String, String> readIndex(Path file) throws IOException {
    Map<String, String> index = new TreeMap<>();
    if (Files.isRegularFile(file)) {
      for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
        String[] p = line.split("\t", -1);
        if (!line.equals(HEADER) && p.length >= 5
            && Files.isDirectory(file.resolveSibling(p[4]))) {
          index.put(p[1] + "\t" + p[2], line);
        }
      }
    }
    return index;
  }

  private static void writeIndex(Path file, Map<String, String> index) throws IOException {
    List<String> lines = new ArrayList<>(List.of(HEADER));
    lines.addAll(index.values());
    Files.writeString(file, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
  }

  private static String sha512(byte[] data) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-512").digest(data));
  }

  private static String str(Object o) {
    return o == null ? "" : o.toString().replace('\t', ' ').replace('\n', ' ');
  }

  private static List<String> strings(Object o) {
    List<String> out = new ArrayList<>();
    for (Object item : (List<?>) o) {
      out.add(str(item));
    }
    return out;
  }
}
