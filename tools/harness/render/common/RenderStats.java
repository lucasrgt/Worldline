import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Computes exact raw RGBA SHA-256 and perceptual-tolerant image statistics (channel means, 16-bin
 * R/G/B/A histograms, and a 32x18 top-to-bottom luminance grid) for {@code render-evidence 1}.
 */
public final class RenderStats {
  public static final int GRID_W = 32;
  public static final int GRID_H = 18;

  private RenderStats() {
  }

  public static String buildEvidence(String sceneName, String sceneSha, int width, int height,
      RenderNoWindow.Proof proof, String clientJarSha, ByteBuffer rgbaBuffer) throws Exception {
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
    }
    int[][] grid = lumaGrid(raw, width, height);
    StringBuilder out = new StringBuilder(2048);
    out.append("render-evidence 1\n");
    out.append("scene ").append(sceneName).append('\n');
    out.append("scene_sha256 ").append(sceneSha).append('\n');
    out.append("resolution ").append(width).append(' ').append(height).append('\n');
    out.append("egl_platform ").append(proof.eglPlatform()).append('\n');
    out.append("gl_vendor ").append(proof.glVendor()).append('\n');
    out.append("gl_renderer ").append(proof.glRenderer()).append('\n');
    out.append("gl_version ").append(proof.glVersion()).append('\n');
    out.append("jdk ").append(jdkMajor()).append('\n');
    out.append("client_jar_sha256 ").append(clientJarSha).append('\n');
    out.append("no_window ").append(proof.summaryLine()).append('\n');
    out.append("rgba_sha256 ").append(rgbaSha).append('\n');
    out.append("non_black_pixels ").append(nonBlack).append('\n');
    out.append(String.format(Locale.ROOT,
        "channel_mean r=%.4f g=%.4f b=%.4f a=%.4f%n",
        (double) sumR / pixels, (double) sumG / pixels,
        (double) sumB / pixels, (double) sumA / pixels));
    appendHist(out, "hist_r_16", histR);
    appendHist(out, "hist_g_16", histG);
    appendHist(out, "hist_b_16", histB);
    appendHist(out, "hist_a_16", histA);
    out.append("luma_grid ").append(GRID_W).append(' ').append(GRID_H).append('\n');
    for (int gy = 0; gy < GRID_H; gy++) {
      for (int gx = 0; gx < GRID_W; gx++) {
        if (gx > 0) {
          out.append(' ');
        }
        out.append(grid[gy][gx]);
      }
      out.append('\n');
    }
    int lineCount = countLines(out) + 1;
    out.append("end ").append(lineCount).append('\n');
    return out.toString();
  }

  public static String extractField(String evidence, String prefix) {
    for (String line : evidence.split("\n")) {
      if (line.startsWith(prefix)) {
        return line.substring(prefix.length()).trim();
      }
    }
    throw new IllegalStateException("missing evidence field: " + prefix);
  }

  public static String evidenceSha256(String evidence) throws Exception {
    return HexDigest.sha256Hex(evidence.getBytes(StandardCharsets.UTF_8));
  }

  static int jdkMajor() {
    String spec = System.getProperty("java.specification.version", "0");
    return Integer.parseInt(spec.startsWith("1.") ? spec.substring(2) : spec);
  }

  static int[][] lumaGrid(byte[] raw, int width, int height) {
    int[][] grid = new int[GRID_H][GRID_W];
    for (int gy = 0; gy < GRID_H; gy++) {
      int y0 = gy * height / GRID_H;
      int y1 = (gy + 1) * height / GRID_H;
      for (int gx = 0; gx < GRID_W; gx++) {
        int x0 = gx * width / GRID_W;
        int x1 = (gx + 1) * width / GRID_W;
        long sum = 0L;
        int count = 0;
        for (int vy = y0; vy < y1; vy++) {
          int glY = height - 1 - vy;
          int rowOff = glY * width * 4;
          for (int vx = x0; vx < x1; vx++) {
            int off = rowOff + vx * 4;
            int r = raw[off] & 0xFF;
            int g = raw[off + 1] & 0xFF;
            int b = raw[off + 2] & 0xFF;
            sum += (77 * r + 150 * g + 29 * b) >> 8;
            count++;
          }
        }
        grid[gy][gx] = (int) ((sum + (count / 2)) / count);
      }
    }
    return grid;
  }

  static void appendHist(StringBuilder out, String label, int[] bins) {
    out.append(label);
    for (int count : bins) {
      out.append(' ').append(count);
    }
    out.append('\n');
  }

  static int countLines(StringBuilder text) {
    int lines = 0;
    for (int i = 0; i < text.length(); i++) {
      if (text.charAt(i) == '\n') {
        lines++;
      }
    }
    return lines;
  }
}
