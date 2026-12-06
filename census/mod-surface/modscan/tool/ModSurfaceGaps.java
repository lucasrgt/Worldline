import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * {@code ModScan mod-surface-gaps}: the uncovered surfaces that one mod-surface ledger has and
 * another lacks, as a count-only ranked list grouped by evidence domain. A class listed in the
 * subsystem census takes its domain from there; any other row takes the domain its uncovered
 * status names. Domains are ordered by row count, rows by calling mods.
 *
 * <pre>
 * mod-surface-gaps --base LOCAL.tsv --with UNION.tsv [--census census.tsv] --out GAPS.tsv
 * </pre>
 */
final class ModSurfaceGaps {
  static final String HEADER = "domain\tsurface\tkind\tcalling_mods\tevidence_status";
  private static final String LEDGER = "surface\tkind\tcalling_mods\tevidence_status";

  private ModSurfaceGaps() {
  }

  static void run(String[] args) throws Exception {
    Path base = null;
    Path with = null;
    Path census = null;
    Path out = null;
    for (int i = 1; i < args.length; i++) {
      if (i + 1 >= args.length) {
        throw new IllegalArgumentException("mod-surface-gaps option needs a value: " + args[i]);
      }
      switch (args[i]) {
        case "--base" -> base = Paths.get(args[++i]);
        case "--with" -> with = Paths.get(args[++i]);
        case "--census" -> census = Paths.get(args[++i]);
        case "--out" -> out = Paths.get(args[++i]);
        default -> throw new IllegalArgumentException("unknown mod-surface-gaps option: " + args[i]);
      }
    }
    if (base == null || with == null || out == null) {
      throw new IllegalArgumentException("mod-surface-gaps requires --base, --with and --out");
    }
    Set<String> known = new TreeSet<String>();
    for (String[] row : ledger(base)) {
      known.add(row[0] + "\t" + row[1]);
    }
    Map<String, String> domainOf = census == null ? Map.of() : censusDomains(census);
    Map<String, List<String[]>> byDomain = new TreeMap<String, List<String[]>>();
    for (String[] row : ledger(with)) {
      if (row[3].startsWith("uncovered-") && !known.contains(row[0] + "\t" + row[1])) {
        String cls = row[0].contains("#") ? row[0].substring(0, row[0].indexOf('#')) : row[0];
        String domain = domainOf.getOrDefault(cls, statusDomain(row[3]));
        byDomain.computeIfAbsent(domain, d -> new ArrayList<String[]>()).add(row);
      }
    }
    List<String> domains = new ArrayList<String>(byDomain.keySet());
    domains.sort(Comparator.comparingInt((String d) -> -byDomain.get(d).size())
        .thenComparing(Comparator.naturalOrder()));
    StringBuilder sb = new StringBuilder(HEADER).append('\n');
    for (String domain : domains) {
      List<String[]> rows = byDomain.get(domain);
      rows.sort(Comparator.comparingInt((String[] r) -> -Integer.parseInt(r[2]))
          .thenComparing(r -> r[0]).thenComparing(r -> r[1]));
      for (String[] r : rows) {
        sb.append(domain).append('\t').append(String.join("\t", r)).append('\n');
      }
    }
    Path parent = out.toAbsolutePath().getParent();
    if (parent != null) {
      Files.createDirectories(parent);
    }
    Files.write(out, sb.toString().getBytes(StandardCharsets.UTF_8));
    System.out.println("mod-surface-gaps: rows=" + (sb.toString().split("\n").length - 1)
        + " domains=" + domains);
  }

  private static List<String[]> ledger(Path tsv) throws Exception {
    List<String> lines = Files.readAllLines(tsv, StandardCharsets.UTF_8);
    if (lines.isEmpty() || !LEDGER.equals(lines.get(0))) {
      throw new IllegalArgumentException("not a mod-surface ledger: " + tsv);
    }
    List<String[]> rows = new ArrayList<String[]>();
    for (String line : lines.subList(1, lines.size())) {
      rows.add(line.split("\t", -1));
    }
    return rows;
  }

  /** Class to evidence domain from the subsystem census class rows. */
  private static Map<String, String> censusDomains(Path census) throws Exception {
    Map<String, String> out = new TreeMap<String, String>();
    for (String line : Files.readAllLines(census, StandardCharsets.UTF_8)) {
      String[] p = line.split("\t", -1);
      if (p.length >= 4 && !p[2].contains("#") && !"class_or_member".equals(p[2])) {
        out.putIfAbsent(p[2], p[3]);
      }
    }
    return out;
  }

  private static String statusDomain(String status) {
    return switch (status) {
      case "uncovered-render-hook" -> "rendering";
      case "uncovered-client" -> "client-simulation";
      case "uncovered-server" -> "server-simulation";
      case "uncovered-unreachable-vanilla" -> "unreachable-vanilla";
      default -> "other";
    };
  }
}
