import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.ToLongFunction;

/**
 * Wall times of earlier runs, one file per suite under {@code .worldline/durations/} (ignored by git),
 * so an oracle that runs a list of cases over several slots can start the longest first. A case
 * with no recorded time uses a static estimate. The order changes only when cases start, never
 * what they compute or the order of the oracle's output.
 */
final class CaseDurations {
  private final Path file;
  private final Map<String, Long> millis = new TreeMap<>();

  CaseDurations(Path root, String suite) throws IOException {
    file = root.resolve(".worldline/durations").resolve(suite + ".tsv");
    if (Files.isRegularFile(file))
      for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
        String[] cells = line.split("\t");
        if (cells.length == 2 && cells[1].matches("[0-9]{1,12}"))
          millis.put(cells[0], Long.parseLong(cells[1]));
      }
  }

  /** The cases by expected duration, longest first: the recorded time, else the estimate. */
  synchronized <T> List<T> longestFirst(List<T> cases, Function<T, String> name, ToLongFunction<T> estimate) {
    List<T> ordered = new ArrayList<>(cases);
    ordered.sort(Comparator.comparingLong((T item) -> millis.getOrDefault(name.apply(item),
        estimate.applyAsLong(item))).reversed());
    return ordered;
  }

  /** The recorded wall time of a case, or {@code fallback}. */
  synchronized long millis(String name, long fallback) {
    return millis.getOrDefault(name, fallback);
  }

  /** Records one finished case and rewrites the file atomically. */
  synchronized void record(String name, long elapsedMillis) throws IOException {
    millis.put(name, elapsedMillis);
    StringBuilder text = new StringBuilder();
    millis.forEach((key, value) -> text.append(key).append('\t').append(value).append('\n'));
    Files.createDirectories(file.getParent());
    Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
    Files.writeString(temporary, text, StandardCharsets.UTF_8);
    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
  }
}
