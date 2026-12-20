import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The frozen tolerance bands ({@code realtime-bands 1}): for each property the official run values,
 * the band centre (their median), the run-to-run spread (largest distance from the centre), the
 * tolerance {@code max(2 * spread, floor)} and the ablation signal {@code |ablated - centre| /
 * tolerance}. So the official noise sits at or under half the tolerance and a property is only
 * frozen when its ablation lands at least {@link #SIGNAL} tolerances away, the renderer criteria's
 * noise-floor-versus-signal rule. A candidate passes a property when the median of its runs lies
 * within one tolerance of the centre.
 */
final class RealtimeBands {
  static final double SIGNAL = 2.0;
  /** One measured run: its tag and the machine load around it. */
  record Run(String tag, String load) {
  }

  /** One frozen property. */
  record Band(String id, String side, double center, double tolerance, double spread, int runs,
      String ablation, double ablated, double signal) {
    double gap(double value) {
      return value - center;
    }

    boolean passes(double value) {
      return Math.abs(value - center) <= tolerance + 1e-9;
    }
  }

  final String machine;
  final List<Run> runs;
  final Map<String, Band> bands;
  /** Values by property, then by run tag. */
  final Map<String, Map<String, Double>> values;

  RealtimeBands(String machine, List<Run> runs, Map<String, Band> bands, Map<String, Map<String, Double>> values) {
    this.machine = machine;
    this.runs = runs;
    this.bands = bands;
    this.values = values;
  }

  /** Bands from official values (by run tag) and one ablation value per property. */
  static RealtimeBands compute(String machine, List<Run> runs, Map<String, Map<String, Double>> official,
      Map<String, Double> ablated) {
    Map<String, Band> bands = new LinkedHashMap<>();
    Map<String, Map<String, Double>> values = new LinkedHashMap<>();
    for (RealtimeCatalog.Property property : RealtimeCatalog.PROPERTIES) {
      Map<String, Double> byRun = new LinkedHashMap<>(official.getOrDefault(property.id(), Map.of()));
      if (byRun.isEmpty() || !ablated.containsKey(property.id()))
        throw new IllegalStateException("no measurements of " + property.id());
      bands.put(property.id(), band(property, byRun.values(), ablated.get(property.id())));
      byRun.put("ablation-" + property.ablation(), ablated.get(property.id()));
      values.put(property.id(), byRun);
    }
    return new RealtimeBands(machine, runs, bands, values);
  }

  static Band band(RealtimeCatalog.Property property, java.util.Collection<Double> official, double ablated) {
    List<Double> recorded = new ArrayList<>(); // the values as bands.txt records them
    official.forEach(value -> recorded.add(round(value)));
    double center = round(median(new ArrayList<>(recorded))), spread = 0;
    for (double value : recorded)
      spread = Math.max(spread, Math.abs(value - center));
    spread = round(spread);
    double tolerance = round(Math.max(2 * spread, property.floor()));
    return new Band(property.id(), property.side(), center, tolerance, spread, official.size(),
        property.ablation(), round(ablated), round(Math.abs(round(ablated) - center) / tolerance));
  }

  static double median(List<Double> values) {
    values.sort(null);
    int size = values.size();
    return size % 2 == 1 ? values.get(size / 2) : (values.get(size / 2 - 1) + values.get(size / 2)) / 2;
  }

  static double round(double value) {
    return Math.round(value * 1000.0) / 1000.0;
  }

  static String number(double value) {
    return String.format(Locale.ROOT, "%.3f", value);
  }

  void write(Path file) throws IOException {
    List<String> lines = new ArrayList<>(List.of("realtime-bands 1", "machine " + machine));
    for (Run run : runs)
      lines.add("run " + run.tag() + " " + run.load());
    for (Band band : bands.values())
      lines.add("property " + band.id() + " side=" + band.side() + " center=" + number(band.center())
          + " tolerance=" + number(band.tolerance()) + " spread=" + number(band.spread()) + " runs=" + band.runs()
          + " ablation=" + band.ablation() + " ablated=" + number(band.ablated()) + " signal="
          + number(band.signal()));
    values.forEach((id, byRun) -> byRun.forEach((tag, value) -> lines.add("value " + id + " " + tag + " "
        + number(value))));
    Files.createDirectories(file.getParent());
    Files.writeString(file, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
  }

  static RealtimeBands read(Path file) throws IOException {
    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    require(!lines.isEmpty() && lines.get(0).equals("realtime-bands 1"), file + " is not realtime-bands 1");
    String machine = null;
    List<Run> runs = new ArrayList<>();
    Map<String, Band> bands = new LinkedHashMap<>();
    Map<String, Map<String, Double>> values = new LinkedHashMap<>();
    for (String line : lines.subList(1, lines.size())) {
      String[] part = line.split(" ");
      switch (part[0]) {
        case "machine" -> machine = line.substring("machine ".length());
        case "run" -> runs.add(new Run(part[1], line.substring(5 + part[1].length())));
        case "property" -> {
          Map<String, String> field = fields(part);
          bands.put(part[1], new Band(part[1], field.get("side"), num(field, "center"), num(field, "tolerance"),
              num(field, "spread"), Integer.parseInt(field.get("runs")), field.get("ablation"),
              num(field, "ablated"), num(field, "signal")));
        }
        case "value" -> values.computeIfAbsent(part[1], key -> new LinkedHashMap<>())
            .put(part[2], Double.parseDouble(part[3]));
        default -> throw new IllegalStateException(file + " has an unknown line: " + line);
      }
    }
    require(machine != null, file + " records no machine");
    return new RealtimeBands(machine, runs, bands, values);
  }

  private static Map<String, String> fields(String[] part) {
    Map<String, String> fields = new LinkedHashMap<>();
    for (int i = 2; i < part.length; i++)
      fields.put(part[i].substring(0, part[i].indexOf('=')), part[i].substring(part[i].indexOf('=') + 1));
    return fields;
  }

  private static double num(Map<String, String> fields, String key) {
    return Double.parseDouble(fields.get(key));
  }

  /**
   * The static check the gate runs: every catalog property has one band, the band follows from its
   * recorded values, the official noise is at most half the tolerance and the ablation signal is at
   * least {@link #SIGNAL}. Returns the problems, empty when the bands hold.
   */
  List<String> problems() {
    List<String> problems = new ArrayList<>();
    if (bands.size() != RealtimeCatalog.PROPERTIES.size())
      problems.add("bands list " + bands.keySet() + ", the catalog has " + RealtimeCatalog.PROPERTIES.size());
    for (RealtimeCatalog.Property property : RealtimeCatalog.PROPERTIES) {
      Band band = bands.get(property.id());
      Map<String, Double> byRun = new LinkedHashMap<>(values.getOrDefault(property.id(), Map.of()));
      Double ablated = byRun.remove("ablation-" + property.ablation());
      if (band == null || ablated == null || byRun.size() < 5) {
        problems.add(property.id() + ": missing band, ablation value or five official runs");
        continue;
      }
      for (String tag : byRun.keySet())
        if (runs.stream().noneMatch(run -> run.tag().equals(tag)))
          problems.add(property.id() + ": value of an unrecorded run " + tag);
      Band expected = band(property, byRun.values(), ablated);
      if (!expected.equals(band))
        problems.add(property.id() + ": recorded " + band + ", its values give " + expected);
      if (band.spread() > band.tolerance() / 2 + 1e-9)
        problems.add(property.id() + ": official spread above half the tolerance");
      if (band.signal() < SIGNAL)
        problems.add(property.id() + ": ablation " + band.ablation() + " signal " + number(band.signal())
            + " is below " + SIGNAL);
    }
    return problems;
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
