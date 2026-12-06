import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cross-oracle check C8: compares two {@code wire-trace 2} recordings of one script, typically a
 * free-running session (the official server on its own run loop, the clients on a 20 TPS clock,
 * ticks from arrival at the proxy) against another free-running session or the lockstep one.
 *
 * <p>Per stream and packet type it reports whether the packets, in order, are the same; per
 * matched packet the tick shift after removing the median shift of the stream (the phase of the
 * two clocks); and where packets of different types change order. Fields that follow the wall
 * clock are masked: the {@code UpdateTime} world age, which counts the server ticks before the
 * login, and the coordinates of C2S movement, which integrate the client's real tick lengths.
 */
final class WireFreeCompare {
  private static final Pattern LINE = Pattern.compile(
      "^(\\S+) \\d+ (0x[0-9A-F]{2}) (\\S+) ?(.*?)(?: t=(\\d+))? raw_sha256=\\S+$");
  private static final Pattern DECIMAL = Pattern.compile("-?\\d+\\.\\d+(?:E-?\\d+)?");

  private WireFreeCompare() {
  }

  record Line(String stream, String id, String name, String content, int tick) {
  }

  static List<Line> parse(Path trace) throws IOException {
    List<Line> lines = new ArrayList<>();
    for (String raw : Files.readAllLines(trace, StandardCharsets.UTF_8)) {
      Matcher m = LINE.matcher(raw.trim());
      if (m.matches()) {
        int tick = m.group(5) == null ? 0 : Integer.parseInt(m.group(5));
        lines.add(new Line(m.group(1), m.group(2), m.group(3), mask(m.group(1), m.group(2),
            m.group(4)), tick));
      }
    }
    return lines;
  }

  static String mask(String stream, String id, String fields) {
    if ("0x04".equals(id)) {
      return "time=*";
    }
    if (stream.endsWith("C2S") && Arrays.asList("0x0B", "0x0C", "0x0D").contains(id)) {
      return DECIMAL.matcher(fields).replaceAll("*");
    }
    return fields;
  }

  static String report(String labelA, List<Line> a, String labelB, List<Line> b) {
    StringBuilder out = new StringBuilder("wire-free-compare 1\na " + labelA + "\nb " + labelB
        + "\n");
    TreeSet<String> streams = new TreeSet<>();
    a.forEach(l -> streams.add(l.stream()));
    b.forEach(l -> streams.add(l.stream()));
    for (String stream : streams) {
      List<Line> sa = a.stream().filter(l -> l.stream().equals(stream)).toList();
      List<Line> sb = b.stream().filter(l -> l.stream().equals(stream)).toList();
      out.append("stream ").append(stream).append(" packets=").append(sa.size()).append('/')
          .append(sb.size()).append('\n');
      types(sa, sb, out);
      shifts(sa, sb, out);
      order(sa, sb, out);
    }
    return out.toString();
  }

  /** Per packet type: the same packets in the same order, or how many differ. */
  private static void types(List<Line> sa, List<Line> sb, StringBuilder out) {
    Map<String, List<String>> ta = byType(sa);
    Map<String, List<String>> tb = byType(sb);
    TreeSet<String> ids = new TreeSet<>(ta.keySet());
    ids.addAll(tb.keySet());
    for (String id : ids) {
      List<String> x = ta.getOrDefault(id, List.of());
      List<String> y = tb.getOrDefault(id, List.of());
      if (!x.equals(y)) {
        int same = 0;
        while (same < Math.min(x.size(), y.size()) && x.get(same).equals(y.get(same))) {
          same++;
        }
        out.append("  type ").append(id).append(" differs count=").append(x.size()).append('/')
            .append(y.size()).append(" first-difference=").append(same + 1).append('\n');
      }
    }
    out.append("  types-equal ").append(ids.stream().filter(id -> ta.getOrDefault(id, List.of())
        .equals(tb.getOrDefault(id, List.of()))).count()).append('/').append(ids.size())
        .append('\n');
  }

  private static Map<String, List<String>> byType(List<Line> lines) {
    Map<String, List<String>> map = new LinkedHashMap<>();
    for (Line l : lines) {
      map.computeIfAbsent(l.id(), k -> new ArrayList<>()).add(l.content());
    }
    return map;
  }

  /** Tick shift of each packet matched by type, content and occurrence, around the median. */
  private static void shifts(List<Line> sa, List<Line> sb, StringBuilder out) {
    Map<String, List<Integer>> ticksB = new HashMap<>();
    for (Line l : sb) {
      ticksB.computeIfAbsent(l.id() + ' ' + l.content(), k -> new ArrayList<>()).add(l.tick());
    }
    Map<String, Integer> seen = new HashMap<>();
    List<Integer> deltas = new ArrayList<>();
    for (Line l : sa) {
      String key = l.id() + ' ' + l.content();
      int k = seen.merge(key, 1, Integer::sum) - 1;
      List<Integer> tb = ticksB.get(key);
      if (tb != null && k < tb.size() && l.tick() > 0 && tb.get(k) > 0) {
        deltas.add(tb.get(k) - l.tick());
      }
    }
    if (deltas.isEmpty()) {
      return;
    }
    List<Integer> sorted = new ArrayList<>(deltas);
    sorted.sort(null);
    int median = sorted.get(sorted.size() / 2);
    TreeMap<Integer, Integer> histogram = new TreeMap<>();
    for (int d : deltas) {
      histogram.merge(d - median, 1, Integer::sum);
    }
    out.append("  tick-shift median=").append(median).append(" matched=").append(deltas.size())
        .append(" around-median=").append(histogram).append('\n');
  }

  /** Where the merged order of the stream differs although each type matches. */
  private static void order(List<Line> sa, List<Line> sb, StringBuilder out) {
    List<String> x = sa.stream().map(l -> l.id() + ' ' + l.content()).toList();
    List<String> y = sb.stream().map(l -> l.id() + ' ' + l.content()).toList();
    int i = 0;
    int j = 0;
    int moved = 0;
    List<String> examples = new ArrayList<>();
    while (i < x.size() && j < y.size()) {
      if (x.get(i).equals(y.get(j))) {
        i++;
        j++;
        continue;
      }
      moved++;
      if (examples.size() < 6) {
        examples.add("a" + (i + 1) + "@t" + sa.get(i).tick() + " " + sa.get(i).name() + " / b"
            + (j + 1) + "@t" + sb.get(j).tick() + " " + sb.get(j).name());
      }
      int skipA = y.subList(j, y.size()).indexOf(x.get(i));
      int skipB = x.subList(i, x.size()).indexOf(y.get(j));
      if (skipB >= 0 && (skipA < 0 || skipB <= skipA)) {
        i += skipB;
      } else if (skipA >= 0) {
        j += skipA;
      } else {
        i++;
        j++;
      }
    }
    out.append("  order-differences ").append(moved).append('\n');
    for (String e : examples) {
      out.append("    ").append(e).append('\n');
    }
  }

  static void run(Path a, Path b) throws IOException {
    System.out.print(report(a.toString(), parse(a), b.toString(), parse(b)));
  }
}
