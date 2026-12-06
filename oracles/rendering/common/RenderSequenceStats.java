import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Computes per-frame digests, tolerance statistics, and consecutive-frame luminance delta
 * signatures for {@code render-evidence 2} animation sequence files.
 */
public final class RenderSequenceStats {
  public static final class FrameMetrics {
    private final int index, tick, nonBlack, changedPixels, maxAbsRgbDelta, maxAbsLumaDelta;
    private final float partialTicks;
    private final String rgbaSha;
    private final double meanR, meanG, meanB, meanA, meanAbsRgbDelta, meanAbsLumaDelta;
    private final int[] histR, histG, histB, histA;
    private final int[][] lumaGrid, deltaLumaGrid;
    private final boolean hasDelta;

    public FrameMetrics(int index, int tick, float partialTicks, String rgbaSha, int nonBlack,
        double meanR, double meanG, double meanB, double meanA, int[] histR, int[] histG,
        int[] histB, int[] histA, int[][] lumaGrid, boolean hasDelta, int changedPixels,
        double meanAbsRgbDelta, int maxAbsRgbDelta, double meanAbsLumaDelta, int maxAbsLumaDelta,
        int[][] deltaLumaGrid) {
      this.index = index; this.tick = tick; this.partialTicks = partialTicks;
      this.rgbaSha = rgbaSha; this.nonBlack = nonBlack; this.meanR = meanR; this.meanG = meanG;
      this.meanB = meanB; this.meanA = meanA; this.histR = histR; this.histG = histG;
      this.histB = histB; this.histA = histA; this.lumaGrid = lumaGrid; this.hasDelta = hasDelta;
      this.changedPixels = changedPixels; this.meanAbsRgbDelta = meanAbsRgbDelta;
      this.maxAbsRgbDelta = maxAbsRgbDelta; this.meanAbsLumaDelta = meanAbsLumaDelta;
      this.maxAbsLumaDelta = maxAbsLumaDelta; this.deltaLumaGrid = deltaLumaGrid;
    }

    public int index() { return index; }
    public int tick() { return tick; }
    public float partialTicks() { return partialTicks; }
    public String rgbaSha() { return rgbaSha; }
    public int nonBlack() { return nonBlack; }
    public double meanR() { return meanR; }
    public double meanG() { return meanG; }
    public double meanB() { return meanB; }
    public double meanA() { return meanA; }
    public int[] histR() { return histR; }
    public int[] histG() { return histG; }
    public int[] histB() { return histB; }
    public int[] histA() { return histA; }
    public int[][] lumaGrid() { return lumaGrid; }
    public boolean hasDelta() { return hasDelta; }
    public int changedPixels() { return changedPixels; }
    public double meanAbsRgbDelta() { return meanAbsRgbDelta; }
    public int maxAbsRgbDelta() { return maxAbsRgbDelta; }
    public double meanAbsLumaDelta() { return meanAbsLumaDelta; }
    public int maxAbsLumaDelta() { return maxAbsLumaDelta; }
    public int[][] deltaLumaGrid() { return deltaLumaGrid; }
  }

  public static final class FrameResult {
    private final FrameMetrics metrics;
    private final byte[] raw;

    public FrameResult(FrameMetrics metrics, byte[] raw) {
      this.metrics = metrics; this.raw = raw;
    }

    public FrameMetrics metrics() { return metrics; }
    public byte[] raw() { return raw; }
  }

  private RenderSequenceStats() {
  }

  public static FrameResult analyze(int index, int tick, float partialTicks, int width,
      int height, ByteBuffer rgbaBuffer, byte[] prevRaw, int[][] prevLuma) throws Exception {
    byte[] raw = new byte[width * height * 4];
    ByteBuffer dup = rgbaBuffer.duplicate();
    dup.position(0).limit(raw.length);
    dup.get(raw);
    String rgbaSha = HexDigest.sha256Hex(raw);
    int[] histR = new int[16];
    int[] histG = new int[16];
    int[] histB = new int[16];
    int[] histA = new int[16];
    long sumR = 0L;
    long sumG = 0L;
    long sumB = 0L;
    long sumA = 0L;
    int nonBlack = 0;
    int pixels = width * height;
    int changedPixels = 0;
    long sumAbsRgb = 0L;
    int maxAbsRgb = 0;
    boolean hasDelta = prevRaw != null && prevLuma != null;
    for (int i = 0; i < raw.length; i += 4) {
      int r = raw[i] & 0xFF;
      int g = raw[i + 1] & 0xFF;
      int b = raw[i + 2] & 0xFF;
      int a = raw[i + 3] & 0xFF;
      histR[r >> 4]++;
      histG[g >> 4]++;
      histB[b >> 4]++;
      histA[a >> 4]++;
      sumR += r;
      sumG += g;
      sumB += b;
      sumA += a;
      if ((r | g | b) != 0) {
        nonBlack++;
      }
      if (hasDelta) {
        int dr = Math.abs(r - (prevRaw[i] & 0xFF));
        int dg = Math.abs(g - (prevRaw[i + 1] & 0xFF));
        int db = Math.abs(b - (prevRaw[i + 2] & 0xFF));
        if ((dr | dg | db) != 0) {
          changedPixels++;
          sumAbsRgb += dr + dg + db;
          int m = Math.max(dr, Math.max(dg, db));
          if (m > maxAbsRgb) {
            maxAbsRgb = m;
          }
        }
      }
    }
    int[][] luma = RenderStats.lumaGrid(raw, width, height);
    int[][] deltaLuma = null;
    double meanAbsLuma = 0.0D;
    int maxAbsLuma = 0;
    if (hasDelta) {
      deltaLuma = new int[RenderStats.GRID_H][RenderStats.GRID_W];
      long sumLuma = 0L;
      for (int gy = 0; gy < RenderStats.GRID_H; gy++) {
        for (int gx = 0; gx < RenderStats.GRID_W; gx++) {
          int d = luma[gy][gx] - prevLuma[gy][gx];
          deltaLuma[gy][gx] = d;
          int ad = Math.abs(d);
          sumLuma += ad;
          if (ad > maxAbsLuma) {
            maxAbsLuma = ad;
          }
        }
      }
      meanAbsLuma = (double) sumLuma / (RenderStats.GRID_W * RenderStats.GRID_H);
    }
    double meanAbsRgb = hasDelta ? (double) sumAbsRgb / (3.0D * pixels) : 0.0D;
    FrameMetrics metrics = new FrameMetrics(
        index, tick, partialTicks, rgbaSha, nonBlack,
        (double) sumR / pixels, (double) sumG / pixels,
        (double) sumB / pixels, (double) sumA / pixels,
        histR, histG, histB, histA, luma,
        hasDelta, changedPixels, meanAbsRgb, maxAbsRgb, meanAbsLuma, maxAbsLuma, deltaLuma);
    return new FrameResult(metrics, raw);
  }

  public static String buildEvidence(RenderScene scene, String sceneSha, int width, int height,
      RenderNoWindow.Proof proof, String clientJarSha, List<FrameMetrics> frames)
      throws Exception {
    StringBuilder hashConcat = new StringBuilder(frames.size() * 65);
    int activePairs = 0;
    int totalPairs = Math.max(0, frames.size() - 1);
    long totalChanged = 0L;
    int maxChanged = 0;
    int maxCellDelta = 0;
    for (FrameMetrics f : frames) {
      hashConcat.append(f.rgbaSha()).append('\n');
      if (f.hasDelta()) {
        if (f.changedPixels() > 0) {
          activePairs++;
        }
        totalChanged += f.changedPixels();
        maxChanged = Math.max(maxChanged, f.changedPixels());
        maxCellDelta = Math.max(maxCellDelta, f.maxAbsLumaDelta());
      }
    }
    String seqSha = HexDigest.sha256Hex(hashConcat.toString().getBytes(StandardCharsets.UTF_8));
    StringBuilder out = new StringBuilder(frames.size() * 4096);
    out.append("render-evidence 2\n");
    out.append("scene ").append(scene.name).append('\n');
    out.append("scene_sha256 ").append(sceneSha).append('\n');
    out.append("resolution ").append(width).append(' ').append(height).append('\n');
    out.append("egl_platform ").append(proof.eglPlatform()).append('\n');
    out.append("gl_vendor ").append(proof.glVendor()).append('\n');
    out.append("gl_renderer ").append(proof.glRenderer()).append('\n');
    out.append("gl_version ").append(proof.glVersion()).append('\n');
    out.append("jdk ").append(RenderStats.jdkMajor()).append('\n');
    out.append("client_jar_sha256 ").append(clientJarSha).append('\n');
    out.append("no_window ").append(proof.summaryLine()).append('\n');
    out.append("sequence ticks=").append(scene.seqTicks)
        .append(" step=").append(scene.seqStep)
        .append(scene.seqFrom > 0 ? " from=" + scene.seqFrom : "")
        .append(" partials=").append(formatPartials(scene.seqPartials))
        .append(" frames=").append(frames.size()).append('\n');
    out.append("sequence_sha256 ").append(seqSha).append('\n');
    out.append("motion_summary active_pairs=").append(activePairs).append('/').append(totalPairs)
        .append(" total_changed_pixels=").append(totalChanged)
        .append(" max_frame_changed_pixels=").append(maxChanged)
        .append(" max_cell_abs_delta=").append(maxCellDelta).append('\n');
    for (FrameMetrics f : frames) {
      appendFrame(out, f);
    }
    int lineCount = RenderStats.countLines(out) + 1;
    out.append("end ").append(lineCount).append('\n');
    return out.toString();
  }

  private static void appendFrame(StringBuilder out, FrameMetrics f) {
    out.append(String.format(Locale.ROOT,
        "frame %d tick=%d partial=%.2f rgba_sha256=%s non_black_pixels=%d"
            + " channel_mean=r:%.4f,g:%.4f,b:%.4f,a:%.4f%n",
        f.index(), f.tick(), f.partialTicks(), f.rgbaSha(), f.nonBlack(),
        f.meanR(), f.meanG(), f.meanB(), f.meanA()));
    RenderStats.appendHist(out, "hist_r_16", f.histR());
    RenderStats.appendHist(out, "hist_g_16", f.histG());
    RenderStats.appendHist(out, "hist_b_16", f.histB());
    RenderStats.appendHist(out, "hist_a_16", f.histA());
    appendCompactGrid(out, "luma_grid_32x18", f.lumaGrid());
    if (f.hasDelta()) {
      out.append(String.format(Locale.ROOT,
          "delta changed_pixels=%d mean_abs_rgb_delta=%.4f max_abs_rgb_delta=%d"
              + " mean_abs_luma_delta=%.4f max_abs_luma_delta=%d%n",
          f.changedPixels(), f.meanAbsRgbDelta(), f.maxAbsRgbDelta(),
          f.meanAbsLumaDelta(), f.maxAbsLumaDelta()));
      appendCompactGrid(out, "delta_luma_grid_32x18", f.deltaLumaGrid());
    }
  }

  private static void appendCompactGrid(StringBuilder out, String label, int[][] grid) {
    out.append(label).append(' ');
    for (int gy = 0; gy < RenderStats.GRID_H; gy++) {
      if (gy > 0) {
        out.append(';');
      }
      for (int gx = 0; gx < RenderStats.GRID_W; gx++) {
        if (gx > 0) {
          out.append(' ');
        }
        out.append(grid[gy][gx]);
      }
    }
    out.append('\n');
  }

  private static String formatPartials(float[] partials) {
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < partials.length; i++) {
      if (i > 0) {
        out.append(',');
      }
      out.append(String.format(Locale.ROOT, "%.2f", partials[i]));
    }
    return out.toString();
  }
}
