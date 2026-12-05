import java.util.concurrent.TimeUnit;

/** Resolves and enforces the wire client wall-clock wait limit (default 120 s, range 1-3600 s). */
public final class WireClientTimeout {
  public static final int DEFAULT_SECONDS = 120;
  public static final int MIN_SECONDS = 1;
  public static final int MAX_SECONDS = 3600;
  public static final String PROPERTY = "worldline.wire.client.timeout.seconds";
  public static final String ENV = "WORLDLINE_WIRE_CLIENT_TIMEOUT_SECONDS";

  private WireClientTimeout() {
  }

  static int resolve(Integer cliSeconds) {
    return resolve(cliSeconds, System.getProperty(PROPERTY), System.getenv(ENV));
  }

  public static int resolve(Integer cliSeconds, String propertyValue, String envValue) {
    if (cliSeconds != null) return validate(cliSeconds, "--client-timeout");
    if (propertyValue != null && !propertyValue.isBlank()) return parse(propertyValue, "-D" + PROPERTY);
    if (envValue != null && !envValue.isBlank()) return parse(envValue, ENV);
    return DEFAULT_SECONDS;
  }

  public static int parse(String raw, String source) {
    if (raw == null || raw.isBlank()) throw new IllegalArgumentException(source + " requires a value");
    try {
      return validate(Integer.parseInt(raw.trim()), source);
    } catch (NumberFormatException error) {
      throw new IllegalArgumentException(source + " must be an integer between "
          + MIN_SECONDS + " and " + MAX_SECONDS + ": " + raw, error);
    }
  }

  static int validate(int seconds, String source) {
    if (seconds < MIN_SECONDS || seconds > MAX_SECONDS) {
      throw new IllegalArgumentException(
          source + " must be between " + MIN_SECONDS + " and " + MAX_SECONDS + " (got " + seconds + ")");
    }
    return seconds;
  }

  public static int awaitClientExit(Process process, int timeoutSeconds) throws InterruptedException {
    int seconds = validate(timeoutSeconds, "client timeout");
    if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      return 124;
    }
    return process.exitValue();
  }
}
