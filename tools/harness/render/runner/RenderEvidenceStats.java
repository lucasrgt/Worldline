import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads {@code render-evidence 1} and {@code 2} files back into per-frame statistics and
 * {@code roi} and {@code blobs} lines, and computes the six whole-frame acceptance metrics of rendering.md.
 */
final class RenderEvidenceStats {
  static final double PIXELS = 854.0 * 480.0;
  /** {@code MeanMax HistL1 HistEMD LumaL1 LumaL2 LumaMax} gates for 3D and 2D scenes. */
  static final double[] GATES_3D = {0.50, 0.025, 0.06, 1.25, 2.50, 12};
  static final double[] GATES_2D = {0.25, 0.015, 0.03, 0.50, 1.00, 4};

  record Frame(double[] mean, int[][] hist, int[] luma) {}

  record Roi(double[] mean, double luma, double sd, int gw, int gh, int[] cells) {}

  /** A {@code blobs} line: bright pixels, components, largest, mean luma, centroid. */
  record Blob(long pixels, long count, long max, double luma, double cx, double cy) {}

  record Evidence(List<Frame> frames, Map<String, List<Roi>> rois, Map<String, List<Blob>> blobs) {}

  private RenderEvidenceStats() {
  }

  static Evidence parse(Path file) throws Exception {
    List<Frame> frames = new ArrayList<>();
    Map<String, List<Roi>> rois = new LinkedHashMap<>();
    Map<String, List<Blob>> blobs = new LinkedHashMap<>();
    double[] mean = null;
    int[][] hist = new int[3][];
    List<Integer> grid = new ArrayList<>();
    boolean inGrid = false;
    for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
      if (inGrid && !line.isEmpty() && Character.isDigit(line.charAt(0))) {
        for (String tok : line.trim().split("\\s+")) {
          grid.add(Integer.parseInt(tok));
        }
        continue;
      }
      if (inGrid) {
        inGrid = false;
        frames.add(new Frame(mean, hist, toArray(grid)));
      }
      if (line.startsWith("channel_mean ")) {
        mean = means(line.substring(13).replace('=', ':').split(" "));
      } else if (line.startsWith("frame ")) {
        mean = means(line.substring(line.indexOf("channel_mean=") + 13).split(","));
      } else if (line.startsWith("hist_r_16 ") || line.startsWith("hist_g_16 ")
          || line.startsWith("hist_b_16 ")) {
        hist["rgb".indexOf(line.charAt(5))] = ints(line.substring(10).split(" "));
      } else if (line.startsWith("luma_grid 32 18")) {
        hist = hist.clone();
        grid = new ArrayList<>();
        inGrid = true;
      } else if (line.startsWith("luma_grid_32x18 ")) {
        frames.add(new Frame(mean, hist, ints(line.substring(16).split("[ ;]"))));
        hist = new int[3][];
      } else if (line.startsWith("roi ")) {
        String[] p = line.split(" ");
        rois.computeIfAbsent(p[1], k -> new ArrayList<>()).add(roi(line));
      } else if (line.startsWith("blobs ")) {
        blobs.computeIfAbsent(line.split(" ")[1], k -> new ArrayList<>()).add(new Blob(
            Long.parseLong(value(line, "pixels=")), Long.parseLong(value(line, "count=")),
            Long.parseLong(value(line, "max=")), Double.parseDouble(value(line, "luma=")),
            Double.parseDouble(value(line, "cx=")), Double.parseDouble(value(line, "cy="))));
      }
    }
    return new Evidence(frames, rois, blobs);
  }

  private static Roi roi(String line) {
    String meanText = value(line, "mean=");
    double[] mean = means(meanText.split(","));
    String[] size = value(line, "grid=").split("x");
    String cells = line.substring(line.indexOf(' ', line.indexOf("grid=")) + 1);
    return new Roi(mean, Double.parseDouble(value(line, "luma=")),
        Double.parseDouble(value(line, "luma_sd=")), Integer.parseInt(size[0]),
        Integer.parseInt(size[1]), ints(cells.split("[ ;]")));
  }

  private static String value(String line, String key) {
    int at = line.indexOf(" " + key) + key.length() + 1;
    int end = line.indexOf(' ', at);
    return line.substring(at, end < 0 ? line.length() : end);
  }

  private static double[] means(String[] parts) {
    double[] out = new double[3];
    for (int i = 0; i < 3; i++) {
      out[i] = Double.parseDouble(parts[i].substring(parts[i].indexOf(':') + 1));
    }
    return out;
  }

  private static int[] ints(String[] parts) {
    int[] out = new int[parts.length];
    for (int i = 0; i < parts.length; i++) {
      out[i] = Integer.parseInt(parts[i]);
    }
    return out;
  }

  private static int[] toArray(List<Integer> list) {
    int[] out = new int[list.size()];
    for (int i = 0; i < out.length; i++) {
      out[i] = list.get(i);
    }
    return out;
  }

  /** The six whole-frame metrics, each the worst over the frames of a sequence. */
  static double[] frameMetrics(Evidence a, Evidence b) {
    if (a.frames.size() != b.frames.size() || a.frames.isEmpty()) {
      throw new IllegalStateException("frame counts differ: " + a.frames.size()
          + " vs " + b.frames.size());
    }
    double[] worst = new double[6];
    for (int f = 0; f < a.frames.size(); f++) {
      Frame x = a.frames.get(f);
      Frame y = b.frames.get(f);
      double[] m = new double[6];
      for (int c = 0; c < 3; c++) {
        m[0] = Math.max(m[0], Math.abs(x.mean[c] - y.mean[c]));
        m[1] = Math.max(m[1], histL1(x.hist[c], y.hist[c]));
        m[2] = Math.max(m[2], histEmd(x.hist[c], y.hist[c]));
      }
      double sumAbs = 0.0;
      double sumSq = 0.0;
      for (int i = 0; i < x.luma.length; i++) {
        int d = Math.abs(x.luma[i] - y.luma[i]);
        sumAbs += d;
        sumSq += (double) d * d;
        m[5] = Math.max(m[5], d);
      }
      m[3] = sumAbs / x.luma.length;
      m[4] = Math.sqrt(sumSq / x.luma.length);
      for (int i = 0; i < 6; i++) {
        worst[i] = Math.max(worst[i], m[i]);
      }
    }
    return worst;
  }

  /** The largest metric-to-gate ratio; above 1 means the six-gate acceptance rejects the frame. */
  static double gateRatio(double[] metrics, boolean gui) {
    double[] gates = gui ? GATES_2D : GATES_3D;
    double worst = 0.0;
    for (int i = 0; i < 6; i++) {
      worst = Math.max(worst, metrics[i] / gates[i]);
    }
    return worst;
  }

  private static double histL1(int[] a, int[] b) {
    long sum = 0L;
    for (int i = 0; i < 16; i++) {
      sum += Math.abs(a[i] - b[i]);
    }
    return sum / (2.0 * PIXELS);
  }

  private static double histEmd(int[] a, int[] b) {
    double cdfDiff = 0.0;
    double emd = 0.0;
    for (int i = 0; i < 16; i++) {
      cdfDiff += (a[i] - b[i]) / PIXELS;
      emd += Math.abs(cdfDiff);
    }
    return emd;
  }
}
