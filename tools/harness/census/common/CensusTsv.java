import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Deterministic LF-only TSV writer with canonical SHA-256 per-row evidence binding. */
public final class CensusTsv {
  private final String relPath;
  private final String evidenceId;
  private final List<String> columns;
  private final List<String> lines = new ArrayList<>();

  public CensusTsv(String relPath, String evidenceId, String... dataColumns) {
    this.relPath = relPath;
    this.evidenceId = evidenceId;
    List<String> cols = new ArrayList<>(dataColumns.length + 2);
    for (String col : dataColumns) {
      cols.add(col);
    }
    cols.add("evidence_id");
    cols.add("signature");
    this.columns = Collections.unmodifiableList(cols);
    this.lines.add(String.join("\t", cols));
  }

  public void addRow(String... values) throws Exception {
    CensusConfig.require(values.length == columns.size() - 2,
        relPath + " column count mismatch: expected " + (columns.size() - 2)
            + ", got " + values.length);
    StringBuilder payload = new StringBuilder();
    for (int index = 0; index < values.length; index++) {
      String value = sanitize(values[index]);
      CensusConfig.require(!value.isEmpty(),
          relPath + " blank value at column " + columns.get(index));
      if (index > 0) {
        payload.append('\t');
      }
      payload.append(value);
    }
    payload.append('\t').append(evidenceId);
    String canonical = "census:" + relPath + "\n" + payload;
    String signature = HexDigest.sha256Hex(canonical.getBytes(StandardCharsets.UTF_8));
    lines.add(payload + "\t" + signature);
  }

  public TableSummary write(Path outputRoot) throws Exception {
    Path file = outputRoot.resolve(relPath);
    Files.createDirectories(file.getParent());
    String content = String.join("\n", lines) + "\n";
    byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
    Files.write(file, bytes);
    String fileSha = HexDigest.sha256Hex(bytes);
    return new TableSummary(relPath, evidenceId, lines.size() - 1,
        String.join(",", columns), fileSha);
  }

  public static void writeManifest(Path outputRoot, String relPath, String evidenceId,
      String jarSha256, List<TableSummary> summaries) throws Exception {
    CensusTsv manifest = new CensusTsv(relPath, evidenceId,
        "census_ref", "table_evidence_id", "row_count", "columns", "file_sha256",
        "official_jar_sha256");
    for (TableSummary summary : summaries) {
      manifest.addRow(
          "census:behavior/functional-census/" + summary.relPath(),
          summary.evidenceId(),
          Integer.toString(summary.rowCount()),
          summary.columns(),
          summary.fileSha256(),
          jarSha256);
    }
    manifest.write(outputRoot);
  }

  public static String doubleBits(double value) {
    return String.format(java.util.Locale.ROOT, "%016x", Double.doubleToRawLongBits(value));
  }

  public static String sanitize(String raw) {
    if (raw == null || raw.isEmpty()) {
      return "none";
    }
    return raw.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
  }

  public static final class TableSummary {
    private final String relPath, evidenceId, columns, fileSha256;
    private final int rowCount;

    public TableSummary(String relPath, String evidenceId, int rowCount, String columns,
        String fileSha256) {
      this.relPath = relPath; this.evidenceId = evidenceId; this.rowCount = rowCount;
      this.columns = columns; this.fileSha256 = fileSha256;
    }

    public String relPath() { return relPath; }
    public String evidenceId() { return evidenceId; }
    public int rowCount() { return rowCount; }
    public String columns() { return columns; }
    public String fileSha256() { return fileSha256; }
  }
}
