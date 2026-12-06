import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * The single HTTP client of {@code ModScan launcherpacks-fetch}. It sends one request at a time,
 * starts at most one request a second, backs off on HTTP 429 and 5xx (honouring
 * {@code Retry-After}), and identifies itself only with the generic User-Agent
 * {@code worldline-census/1.0 (local research)}. It never sends credentials or cookies.
 */
final class ModSurfacePackHttp {
  static final String AGENT = "worldline-census/1.0 (local research)";
  private static final long GAP_MILLIS = 1050;
  private static final int ATTEMPTS = 6;

  /** A request that failed for good: a 4xx other than 429, or retries exhausted. */
  static final class Failure extends IOException {
    private static final long serialVersionUID = 1L;
    final int status;

    Failure(int status, String message) {
      super(message);
      this.status = status;
    }
  }

  private final HttpClient http = HttpClient.newBuilder()
      .followRedirects(HttpClient.Redirect.NORMAL)
      .connectTimeout(Duration.ofSeconds(30)).build();
  private long nextCall;
  private int requests;

  int requests() {
    return requests;
  }

  /** Fetches a small text document (JSON, YAML, XML or a checksum list). */
  String text(String url) throws Exception {
    Path tmp = Files.createTempFile("worldline-packfetch-", ".txt");
    try {
      download(url, tmp, 16L << 20);
      return Files.readString(tmp, StandardCharsets.UTF_8);
    } finally {
      Files.deleteIfExists(tmp);
    }
  }

  /**
   * Downloads {@code url} into {@code target}. An HTML page where a file was expected (a host's
   * login, consent or "file removed" page) fails with status 0 and is never retried.
   */
  long download(String url, Path target, long maxBytes) throws Exception {
    for (int attempt = 0; ; attempt++) {
      HttpResponse<Path> response;
      try {
        response = send(url, HttpResponse.BodyHandlers.ofFile(target));
      } catch (IOException error) {
        if (attempt + 1 >= ATTEMPTS) {
          throw new Failure(-1, "network error for " + url + ": " + error.getMessage());
        }
        BoundedSleep.millis(Math.min(60_000L, 2000L << attempt));
        continue;
      }
      int code = response.statusCode();
      if (code == 200) {
        long size = Files.size(target);
        String type = response.headers().firstValue("content-type").orElse("");
        if (type.startsWith("text/html") && !url.endsWith(".html")) {
          throw new Failure(0, "HTML page instead of a file: " + url);
        }
        if (size > maxBytes) {
          throw new Failure(0, "over " + maxBytes + " bytes: " + url);
        }
        return size;
      }
      if ((code != 429 && code < 500) || attempt + 1 >= ATTEMPTS) {
        throw new Failure(code, "HTTP " + code + " for " + url);
      }
      long retry = response.headers().firstValueAsLong("retry-after").orElse(0);
      BoundedSleep.millis(Math.min(60_000L, Math.max(retry * 1000, 2000L << attempt)));
    }
  }

  private <T> HttpResponse<T> send(String url, HttpResponse.BodyHandler<T> handler)
      throws Exception {
    BoundedSleep.millis(Math.min(60_000L, Math.max(0L, nextCall - System.currentTimeMillis())));
    nextCall = System.currentTimeMillis() + GAP_MILLIS;
    requests++;
    HttpRequest request = HttpRequest.newBuilder(URI.create(url.replace(" ", "%20")))
        .header("User-Agent", AGENT).timeout(Duration.ofMinutes(10)).GET().build();
    try {
      return http.send(request, handler);
    } finally {
      // The gap counts from the end of a long download too, so transfers never overlap.
      nextCall = Math.max(nextCall, System.currentTimeMillis() + GAP_MILLIS);
    }
  }
}
