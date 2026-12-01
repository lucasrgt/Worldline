import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Compares a headless client trace with the real-window trace of the same script. Window-only
 * lines ({@code wh}, {@code wb}, {@code ws}, {@code wm}, {@code wp}, {@code wd}) and the
 * {@code end} line count are left out; the rest is split into
 * blocks at each {@code setup} and {@code t N} line and compared block by block. The report gives,
 * per line kind, how many ticks (blocks) differ and the first one, then up to 60 differing blocks: changed
 * {@code key=value} fields of the tick line and the lines found on one side only.
 */
final class ClientstepWindowAudit {
  private static final int DETAIL = 60;
  /** Window-only lines: wh, wb, ws, wm, wp, wd (the headless "w DIM" world line is kept). */
  static final java.util.regex.Pattern WINDOW_LINE = java.util.regex.Pattern.compile("w[a-z] ");

  private ClientstepWindowAudit() {
  }

  static List<String> compare(Path headless, Path window) throws IOException {
    Map<String, List<String>> a = blocks(Files.readAllLines(headless)), b = blocks(Files.readAllLines(window));
    Map<String, int[]> kinds = new TreeMap<>();
    List<String> detail = new ArrayList<>();
    List<String> keys = new ArrayList<>(a.keySet());
    for (String key : b.keySet())
      if (!a.containsKey(key))
        keys.add(key);
    int shown = 0;
    for (String key : keys) {
      List<String> left = a.getOrDefault(key, List.of()), right = b.getOrDefault(key, List.of());
      if (left.equals(right))
        continue;
      int tick = key.startsWith("t ") ? Integer.parseInt(key.substring(2)) : 0;
      List<String> lines = new ArrayList<>();
      if (!left.isEmpty() && !right.isEmpty() && !left.get(0).equals(right.get(0))) {
        lines.add("field " + key + " " + fields(left.get(0), right.get(0)));
        count(kinds, "t-field", tick);
      }
      java.util.Set<String> seen = new java.util.HashSet<>();
      Map<String, Integer> balance = new LinkedHashMap<>();
      for (String line : left.subList(Math.min(1, left.size()), left.size()))
        balance.merge(line, 1, Integer::sum);
      for (String line : right.subList(Math.min(1, right.size()), right.size()))
        balance.merge(line, -1, Integer::sum);
      for (Map.Entry<String, Integer> entry : balance.entrySet())
        if (entry.getValue() != 0) {
          String kind = entry.getKey().split(" ", 2)[0];
          if (seen.add(kind))
            count(kinds, kind, tick);
          lines.add((entry.getValue() > 0 ? "headless-only " : "window-only ") + key + " " + entry.getKey());
        }
      if (lines.isEmpty())
        lines.add("order " + key);
      if (shown++ < DETAIL)
        detail.addAll(lines);
    }
    List<String> report = new ArrayList<>();
    for (Map.Entry<String, int[]> entry : kinds.entrySet())
      report.add("kind " + entry.getKey() + " ticks=" + entry.getValue()[0] + " first=" + entry.getValue()[1]);
    report.add("differing-blocks " + shown);
    report.addAll(detail);
    return report;
  }

  private static void count(Map<String, int[]> kinds, String kind, int tick) {
    int[] value = kinds.computeIfAbsent(kind, key -> new int[] {0, tick});
    value[0]++;
  }

  /** Blocks keyed "head", "setup" and "t N"; window lines and the end line are left out. */
  private static Map<String, List<String>> blocks(List<String> lines) {
    Map<String, List<String>> blocks = new LinkedHashMap<>();
    String key = "head";
    for (String line : lines) {
      if (WINDOW_LINE.matcher(line).lookingAt() || line.startsWith("end "))
        continue;
      if (line.startsWith("setup ") || line.startsWith("t ")) {
        String[] part = line.split(" ");
        key = part[0].equals("setup") ? "setup" : "t " + part[1];
      }
      blocks.computeIfAbsent(key, k -> new ArrayList<>()).add(line);
    }
    return blocks;
  }

  private static String fields(String left, String right) {
    Map<String, String> a = pairs(left), b = pairs(right);
    StringBuilder text = new StringBuilder();
    for (Map.Entry<String, String> entry : a.entrySet())
      if (!entry.getValue().equals(b.get(entry.getKey())))
        text.append(entry.getKey()).append('=').append(entry.getValue()).append("->").append(b.get(entry.getKey()))
            .append(' ');
    return text.toString().trim();
  }

  private static Map<String, String> pairs(String line) {
    Map<String, String> map = new HashMap<>();
    for (String token : line.split(" ")) {
      int equals = token.indexOf('=');
      if (equals > 0)
        map.put(token.substring(0, equals), token.substring(equals + 1));
    }
    return map;
  }
}
