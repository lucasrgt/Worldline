import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Region-of-interest statistics for scenes with {@code roi} directives: the mean colour, BT.601
 * luma mean and standard deviation, and a {@code GWxGH} luma cell grid of one framebuffer
 * rectangle (top-left origin), written as {@code roi} lines before the evidence {@code end} line.
 * A {@code blobs} directive writes a {@code blobs} line instead: the pixels at or above a luma
 * floor, their 8-connected components, the largest one, their mean luma and their centroid.
 */
public final class RenderRoi {
  /** One {@code roi NAME X Y W H GW GH} rectangle; {@code W % GW == 0} and {@code H % GH == 0}. */
  public static final class Region {
    final String name;
    final int x, y, w, h, gw, gh;
    /** The luma floor of a {@code blobs} region; {@code -1} for a grid region. */
    final int min;

    Region(String name, int x, int y, int w, int h, int gw, int gh, int min) {
      this.name = name; this.x = x; this.y = y; this.w = w; this.h = h; this.gw = gw; this.gh = gh;
      this.min = min;
    }
  }

  private RenderRoi() {
  }

  static Region parse(String[] p, Path file, int lineNo) {
    if (p.length != 8) {
      throw new IllegalArgumentException(file + ":" + lineNo + ": roi NAME X Y W H GW GH");
    }
    int[] v = new int[6];
    for (int i = 0; i < 6; i++) {
      v[i] = Integer.parseInt(p[i + 2]);
    }
    boolean fits = v[0] >= 0 && v[1] >= 0 && v[2] > 0 && v[3] > 0
        && v[0] + v[2] <= RenderGame.WIDTH && v[1] + v[3] <= RenderGame.HEIGHT
        && v[4] > 0 && v[5] > 0 && v[2] % v[4] == 0 && v[3] % v[5] == 0;
    if (!fits || !p[1].matches("[a-z0-9-]+")) {
      throw new IllegalArgumentException(file + ":" + lineNo + ": invalid roi " + p[1]);
    }
    return new Region(p[1], v[0], v[1], v[2], v[3], v[4], v[5], -1);
  }

  /** One {@code blobs NAME X Y W H MIN} rectangle: pixels with luma {@code >= MIN} (1..255). */
  static Region parseBlobs(String[] p, Path file, int lineNo) {
    if (p.length != 7) {
      throw new IllegalArgumentException(file + ":" + lineNo + ": blobs NAME X Y W H MIN");
    }
    int[] v = new int[5];
    for (int i = 0; i < 5; i++) {
      v[i] = Integer.parseInt(p[i + 2]);
    }
    boolean fits = v[0] >= 0 && v[1] >= 0 && v[2] > 0 && v[3] > 0
        && v[0] + v[2] <= RenderGame.WIDTH && v[1] + v[3] <= RenderGame.HEIGHT
        && v[4] > 0 && v[4] <= 255;
    if (!fits || !p[1].matches("[a-z0-9-]+")) {
      throw new IllegalArgumentException(file + ":" + lineNo + ": invalid blobs " + p[1]);
    }
    return new Region(p[1], v[0], v[1], v[2], v[3], 1, 1, v[4]);
  }

  public static byte[] raw(ByteBuffer rgba, int width, int height) {
    byte[] raw = new byte[width * height * 4];
    ByteBuffer dup = rgba.duplicate();
    dup.position(0).limit(raw.length);
    dup.get(raw);
    return raw;
  }

  /** The {@code roi} line of {@code r}; {@code frame < 0} for a still frame. */
  public static String line(Region r, int frame, byte[] raw, int width, int height) {
    if (r.min >= 0) {
      return blobLine(r, frame, raw, width, height);
    }
    long sumR = 0L;
    long sumG = 0L;
    long sumB = 0L;
    double sumL = 0.0D;
    double sumL2 = 0.0D;
    long[] cells = new long[r.gw * r.gh];
    int cw = r.w / r.gw;
    int ch = r.h / r.gh;
    for (int vy = r.y; vy < r.y + r.h; vy++) {
      int rowOff = (height - 1 - vy) * width * 4;
      for (int vx = r.x; vx < r.x + r.w; vx++) {
        int off = rowOff + vx * 4;
        int red = raw[off] & 0xFF;
        int green = raw[off + 1] & 0xFF;
        int blue = raw[off + 2] & 0xFF;
        int luma = (77 * red + 150 * green + 29 * blue) >> 8;
        sumR += red;
        sumG += green;
        sumB += blue;
        sumL += luma;
        sumL2 += (double) luma * luma;
        cells[((vy - r.y) / ch) * r.gw + (vx - r.x) / cw] += luma;
      }
    }
    double n = (double) r.w * r.h;
    double mean = sumL / n;
    double sd = Math.sqrt(Math.max(0.0D, sumL2 / n - mean * mean));
    StringBuilder out = new StringBuilder(64 + cells.length * 4);
    out.append("roi ").append(r.name);
    if (frame >= 0) {
      out.append(" frame=").append(frame);
    }
    out.append(String.format(Locale.ROOT,
        " x=%d y=%d w=%d h=%d mean=r:%.4f,g:%.4f,b:%.4f luma=%.4f luma_sd=%.4f grid=%dx%d ",
        r.x, r.y, r.w, r.h, sumR / n, sumG / n, sumB / n, mean, sd, r.gw, r.gh));
    int per = cw * ch;
    for (int i = 0; i < cells.length; i++) {
      if (i > 0) {
        out.append(i % r.gw == 0 ? ';' : ' ');
      }
      out.append((cells[i] + per / 2) / per);
    }
    return out.toString();
  }

  private static int luma(byte[] raw, int width, int height, int vx, int vy) {
    int off = ((height - 1 - vy) * width + vx) * 4;
    return (77 * (raw[off] & 0xFF) + 150 * (raw[off + 1] & 0xFF) + 29 * (raw[off + 2] & 0xFF)) >> 8;
  }

  private static String blobLine(Region r, int frame, byte[] raw, int width, int height) {
    int[] luma = new int[r.w * r.h];
    for (int i = 0; i < luma.length; i++) {
      luma[i] = luma(raw, width, height, r.x + i % r.w, r.y + i / r.w);
    }
    boolean[] seen = new boolean[luma.length];
    int[] stack = new int[luma.length];
    long pixels = 0L;
    long count = 0L;
    long largest = 0L;
    double sumL = 0.0D;
    double sumX = 0.0D;
    double sumY = 0.0D;
    for (int start = 0; start < luma.length; start++) {
      if (seen[start] || luma[start] < r.min) {
        continue;
      }
      int top = 0;
      stack[top++] = start;
      seen[start] = true;
      long size = 0L;
      while (top > 0) {
        int at = stack[--top];
        int ax = at % r.w;
        int ay = at / r.w;
        size++;
        sumL += luma[at];
        sumX += r.x + ax;
        sumY += r.y + ay;
        for (int dy = -1; dy <= 1; dy++) {
          for (int dx = -1; dx <= 1; dx++) {
            int nx = ax + dx;
            int ny = ay + dy;
            int n = ny * r.w + nx;
            if (nx >= 0 && ny >= 0 && nx < r.w && ny < r.h && !seen[n] && luma[n] >= r.min) {
              seen[n] = true;
              stack[top++] = n;
            }
          }
        }
      }
      pixels += size;
      count++;
      largest = Math.max(largest, size);
    }
    double p = Math.max(1L, pixels);
    StringBuilder out = new StringBuilder(160).append("blobs ").append(r.name);
    if (frame >= 0) {
      out.append(" frame=").append(frame);
    }
    return out.append(String.format(Locale.ROOT,
        " x=%d y=%d w=%d h=%d min=%d pixels=%d count=%d max=%d luma=%.4f cx=%.4f cy=%.4f",
        r.x, r.y, r.w, r.h, r.min, pixels, count, largest, sumL / p,
        pixels == 0L ? -1.0D : sumX / p, pixels == 0L ? -1.0D : sumY / p)).toString();
  }

  /** Inserts {@code lines} before the {@code end} line and recounts it; no lines, no change. */
  public static String withLines(String evidence, List<String> lines) {
    if (lines.isEmpty()) {
      return evidence;
    }
    int end = evidence.lastIndexOf("\nend ") + 1;
    StringBuilder out = new StringBuilder(evidence.substring(0, end));
    for (String line : lines) {
      out.append(line).append('\n');
    }
    int count = RenderStats.countLines(out) + 1;
    return out.append("end ").append(count).append('\n').toString();
  }
}
