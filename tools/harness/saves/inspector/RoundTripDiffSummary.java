import java.util.Map;
import java.util.TreeMap;

/**
 * The committed form of a round-trip diff too large to commit. A diff of more than
 * {@link #LINE_LIMIT} lines is kept whole under the gitignored {@code local/} tree; the evidence
 * file is this summary instead: the SHA-256 and line count of the whole diff, its top-level lines
 * (headers, one line per file, the closing summary) and, under each changed file, how many lines of
 * each kind it has, with NBT list indices folded so one count stands for one tag path.
 *
 * <pre>
 * saves-roundtrip-diff-summary 1
 * full sha256=&lt;hex&gt; lines=&lt;n&gt; local=&lt;path of the whole diff&gt;
 * before ... / after ... / file-identical ... / file-diff ...   (as in the diff)
 *   count chunk-diff &lt;n&gt;
 *   count tag-value-diff Level.TileTicks[].t TAG_Int &lt;n&gt;
 * summary ...
 * </pre>
 */
final class RoundTripDiffSummary {
  static final int LINE_LIMIT = 1000;
  static final String HEADER = "saves-roundtrip-diff-summary 1";

  private RoundTripDiffSummary() {
  }

  static boolean large(String diff) {
    return lines(diff).length > LINE_LIMIT;
  }

  static boolean isSummary(String committed) {
    return committed.startsWith(HEADER + "\n");
  }

  /** The SHA-256 of the whole diff that a committed summary names. */
  static String fullSha256(String summary) {
    String line = lines(summary)[1];
    if (!line.startsWith("full sha256=")) {
      throw new IllegalStateException("not a round-trip diff summary: " + line);
    }
    return line.substring("full sha256=".length(), line.indexOf(' ', "full sha256=".length()));
  }

  static String render(String diff, String localPath) {
    String[] lines = lines(diff);
    StringBuilder out = new StringBuilder(HEADER).append('\n');
    out.append("full sha256=").append(SavesEvidence.sha256(diff)).append(" lines=")
        .append(lines.length).append(" local=").append(localPath).append('\n');
    Map<String, Integer> counts = new TreeMap<String, Integer>();
    for (int index = 1; index < lines.length; index++) {
      String line = lines[index];
      if (line.startsWith(" ")) {
        counts.merge(key(line.trim()), 1, Integer::sum);
        continue;
      }
      flush(counts, out);
      out.append(line).append('\n');
    }
    flush(counts, out);
    return out.toString();
  }

  /** The kind of a nested line, with the tag path and type of a tag line and list indices folded. */
  private static String key(String line) {
    String[] parts = line.split(" ");
    if (!parts[0].startsWith("tag-") && !parts[0].equals("list-diff")) {
      return parts[0];
    }
    String path = parts.length > 1 ? parts[1].replaceAll("\\[\\d+\\]", "[]") : "";
    String type = parts.length > 2 && parts[2].startsWith("TAG_") ? " " + parts[2] : "";
    return parts[0] + " " + path + type;
  }

  private static void flush(Map<String, Integer> counts, StringBuilder out) {
    for (Map.Entry<String, Integer> entry : counts.entrySet()) {
      out.append("  count ").append(entry.getKey()).append(' ').append(entry.getValue()).append('\n');
    }
    counts.clear();
  }

  private static String[] lines(String text) {
    String body = text.endsWith("\n") ? text.substring(0, text.length() - 1) : text;
    return body.split("\n", -1);
  }
}
