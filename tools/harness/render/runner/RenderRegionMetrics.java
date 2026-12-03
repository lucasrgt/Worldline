import java.util.List;

/**
 * Region metrics over the {@code roi} lines of two evidence files (frozen and candidate). Each
 * metric is the worst value over the listed regions and, for sequences, over the frames:
 * <ul>
 *   <li>{@code face-ratio}: luma of each later region divided by the first region's luma; the
 *       largest absolute ratio difference (per-face brightness ratios, unitless)</li>
 *   <li>{@code roi-mean}: the largest absolute R, G or B mean difference (0..255)</li>
 *   <li>{@code roi-profile}: the largest absolute luma difference of one grid cell (0..255)</li>
 *   <li>{@code roi-dssim}: {@code 1 - mean SSIM} over every 3x3 window of the cell grid</li>
 *   <li>{@code roi-motion}: the mean absolute difference between the two cell-wise frame-to-frame
 *       luma deltas, worst frame pair (how far the motion itself differs, 0..255)</li>
 *   <li>{@code blob-pixels}, {@code blob-count}, {@code blob-size}: {@code |ln|} of the ratio of
 *       the bright-pixel counts, component counts or mean component sizes, each count plus one
 *       (a factor of two reads {@code 0.69})</li>
 *   <li>{@code blob-luma}: absolute difference of the bright pixels' mean luma (0..255)</li>
 *   <li>{@code blob-centroid}: distance between the bright-pixel centroids (pixels)</li>
 * </ul>
 */
final class RenderRegionMetrics {
  private static final double C1 = Math.pow(0.01 * 255.0, 2.0);
  private static final double C2 = Math.pow(0.03 * 255.0, 2.0);

  private RenderRegionMetrics() {
  }

  static double metric(String kind, List<String> names, RenderEvidenceStats.Evidence a,
      RenderEvidenceStats.Evidence b) {
    if (kind.startsWith("blob-")) {
      return blobs(kind, names, a, b);
    }
    List<List<RenderEvidenceStats.Roi>> xs = regions(names, a);
    List<List<RenderEvidenceStats.Roi>> ys = regions(names, b);
    int frames = xs.get(0).size();
    double worst = 0.0;
    if (kind.equals("face-ratio")) {
      for (int f = 0; f < frames; f++) {
        for (int r = 1; r < names.size(); r++) {
          double ra = xs.get(r).get(f).luma() / Math.max(1.0, xs.get(0).get(f).luma());
          double rb = ys.get(r).get(f).luma() / Math.max(1.0, ys.get(0).get(f).luma());
          worst = Math.max(worst, Math.abs(ra - rb));
        }
      }
      return worst;
    }
    for (int r = 0; r < names.size(); r++) {
      for (int f = 0; f < frames; f++) {
        RenderEvidenceStats.Roi x = xs.get(r).get(f);
        RenderEvidenceStats.Roi y = ys.get(r).get(f);
        double v = switch (kind) {
          case "roi-mean" -> meanDelta(x, y);
          case "roi-profile" -> cellMax(x.cells(), y.cells());
          case "roi-dssim" -> 1.0 - ssim(x, y);
          case "roi-motion" -> f == 0 ? 0.0 : motion(xs.get(r).get(f - 1), x,
              ys.get(r).get(f - 1), y);
          default -> throw new IllegalArgumentException("unknown region metric " + kind);
        };
        worst = Math.max(worst, v);
      }
    }
    return worst;
  }

  private static double blobs(String kind, List<String> names, RenderEvidenceStats.Evidence a,
      RenderEvidenceStats.Evidence b) {
    double worst = 0.0;
    for (String name : names) {
      List<RenderEvidenceStats.Blob> xs = a.blobs().get(name);
      List<RenderEvidenceStats.Blob> ys = b.blobs().get(name);
      if (xs == null || ys == null || xs.size() != ys.size()) {
        throw new IllegalStateException("evidence has no blobs " + name);
      }
      for (int f = 0; f < xs.size(); f++) {
        RenderEvidenceStats.Blob x = xs.get(f);
        RenderEvidenceStats.Blob y = ys.get(f);
        double v = switch (kind) {
          case "blob-pixels" -> logRatio(x.pixels() + 1.0, y.pixels() + 1.0);
          case "blob-count" -> logRatio(x.count() + 1.0, y.count() + 1.0);
          case "blob-size" -> logRatio((x.pixels() + 1.0) / (x.count() + 1.0),
              (y.pixels() + 1.0) / (y.count() + 1.0));
          case "blob-luma" -> Math.abs(x.luma() - y.luma());
          case "blob-centroid" -> x.pixels() == 0 || y.pixels() == 0
              ? (x.pixels() == y.pixels() ? 0.0 : Double.POSITIVE_INFINITY)
              : Math.hypot(x.cx() - y.cx(), x.cy() - y.cy());
          default -> throw new IllegalArgumentException("unknown region metric " + kind);
        };
        worst = Math.max(worst, v);
      }
    }
    return worst;
  }

  private static double logRatio(double x, double y) {
    return Math.abs(Math.log(y / x));
  }

  private static List<List<RenderEvidenceStats.Roi>> regions(List<String> names,
      RenderEvidenceStats.Evidence e) {
    List<List<RenderEvidenceStats.Roi>> out = new java.util.ArrayList<>();
    for (String name : names) {
      List<RenderEvidenceStats.Roi> list = e.rois().get(name);
      if (list == null || list.isEmpty()) {
        throw new IllegalStateException("evidence has no roi " + name);
      }
      out.add(list);
    }
    return out;
  }

  private static double meanDelta(RenderEvidenceStats.Roi x, RenderEvidenceStats.Roi y) {
    double worst = 0.0;
    for (int c = 0; c < 3; c++) {
      worst = Math.max(worst, Math.abs(x.mean()[c] - y.mean()[c]));
    }
    return worst;
  }

  private static double cellMax(int[] a, int[] b) {
    int worst = 0;
    for (int i = 0; i < a.length; i++) {
      worst = Math.max(worst, Math.abs(a[i] - b[i]));
    }
    return worst;
  }

  private static double motion(RenderEvidenceStats.Roi x0, RenderEvidenceStats.Roi x1,
      RenderEvidenceStats.Roi y0, RenderEvidenceStats.Roi y1) {
    double sum = 0.0;
    int[] a0 = x0.cells();
    for (int i = 0; i < a0.length; i++) {
      int da = x1.cells()[i] - a0[i];
      int db = y1.cells()[i] - y0.cells()[i];
      sum += Math.abs(da - db);
    }
    return sum / a0.length;
  }

  /** Mean SSIM over every 3x3 window of the cell grids (single window below 3x3). */
  static double ssim(RenderEvidenceStats.Roi x, RenderEvidenceStats.Roi y) {
    int gw = x.gw();
    int gh = x.gh();
    int ww = Math.min(3, gw);
    int wh = Math.min(3, gh);
    double total = 0.0;
    int windows = 0;
    for (int oy = 0; oy + wh <= gh; oy++) {
      for (int ox = 0; ox + ww <= gw; ox++) {
        double sx = 0.0;
        double sy = 0.0;
        double sxx = 0.0;
        double syy = 0.0;
        double sxy = 0.0;
        for (int dy = 0; dy < wh; dy++) {
          for (int dx = 0; dx < ww; dx++) {
            int i = (oy + dy) * gw + ox + dx;
            double a = x.cells()[i];
            double b = y.cells()[i];
            sx += a;
            sy += b;
            sxx += a * a;
            syy += b * b;
            sxy += a * b;
          }
        }
        double n = ww * wh;
        double mx = sx / n;
        double my = sy / n;
        double vx = sxx / n - mx * mx;
        double vy = syy / n - my * my;
        double cov = sxy / n - mx * my;
        total += (2 * mx * my + C1) * (2 * cov + C2) / ((mx * mx + my * my + C1) * (vx + vy + C2));
        windows++;
      }
    }
    return total / windows;
  }
}
