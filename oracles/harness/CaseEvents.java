import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Structured monitoring events of case runs: one JSON object per line in
 * {@code .worldline/events/SUITE.jsonl} (ignored by git), appended as each case starts, finishes, retries
 * or is skipped, and when a suite's seal is derived. {@code WORLDLINE_EVENTS=stdout} also prints each
 * line prefixed with {@code worldline-event }, so a fleet worker's log carries them; {@code off} writes
 * nothing. Events are observations only: no result is ever read back from them.
 *
 * <p>Every object has {@code ts} (UTC), {@code run}, {@code suite} and {@code event}; the rest are the
 * call's fields, strings or numbers, in the order given. {@code run} names the JVM that wrote the event,
 * or {@code WORLDLINE_RUN_ID} when it is set, so one id can join the commands of a round.
 */
final class CaseEvents {
  static final String ENV = "WORLDLINE_EVENTS";
  private static final String RUN = runId(System.getenv("WORLDLINE_RUN_ID"));
  static final CaseEvents NONE = new CaseEvents(null, "none", false);
  private final Path file;
  private final String suite;
  private final boolean stdout;

  private CaseEvents(Path file, String suite, boolean stdout) {
    this.file = file;
    this.suite = suite;
    this.stdout = stdout;
  }

  /** The event log of {@code suite} under {@code root}, configured by {@link #ENV}. */
  static CaseEvents of(Path root, String suite) {
    String mode = System.getenv().getOrDefault(ENV, "file");
    if (mode.equals("off")) return NONE;
    if (!mode.equals("file") && !mode.equals("stdout"))
      throw new IllegalArgumentException(ENV + " must be file, stdout or off: " + mode);
    String name = suite.replaceAll("[^A-Za-z0-9.+-]", "-");
    return new CaseEvents(root.resolve(".worldline/events").resolve(name + ".jsonl"), suite, mode.equals("stdout"));
  }

  /** Appends one event; {@code fields} alternate name and value. A failing write never fails the run. */
  synchronized void emit(String event, Object... fields) {
    if (file == null) return;
    if (fields.length % 2 != 0) throw new IllegalArgumentException("fields come in name and value pairs");
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("ts", Instant.now().toString());
    values.put("run", RUN);
    values.put("suite", suite);
    values.put("event", event);
    for (int index = 0; index < fields.length; index += 2) values.put((String) fields[index], fields[index + 1]);
    String line = json(values);
    if (stdout) System.out.println("worldline-event " + line);
    try {
      Files.createDirectories(file.getParent());
      Files.writeString(file, line + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE,
          StandardOpenOption.APPEND);
    } catch (IOException error) {
      System.err.println("case events: " + error.getMessage());
    }
  }

  /** The id of this run: {@code given} when it names one, else this JVM's start time and process id. */
  static String runId(String given) {
    if (given != null && !given.isBlank()) return given;
    return Instant.now().toEpochMilli() + "-" + ProcessHandle.current().pid();
  }

  /** One flat JSON object: numbers and booleans as they are, everything else as an escaped string. */
  static String json(Map<String, Object> values) {
    StringBuilder text = new StringBuilder("{");
    values.forEach((name, value) -> {
      if (text.length() > 1) text.append(',');
      text.append(string(name)).append(':');
      text.append(value instanceof Number || value instanceof Boolean ? value.toString()
          : string(String.valueOf(value)));
    });
    return text.append('}').toString();
  }

  private static String string(String value) {
    StringBuilder text = new StringBuilder("\"");
    for (char c : value.toCharArray()) {
      switch (c) {
        case '"' -> text.append("\\\"");
        case '\\' -> text.append("\\\\");
        case '\n' -> text.append("\\n");
        case '\r' -> text.append("\\r");
        case '\t' -> text.append("\\t");
        default -> {
          if (c < 0x20) text.append(String.format("\\u%04x", (int) c));
          else text.append(c);
        }
      }
    }
    return text.append('"').toString();
  }
}
