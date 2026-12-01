import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Compares a real-window framebuffer (854 x 480 RGBA, rows bottom up) with a render oracle
 * {@code render-evidence 1} file: the raw SHA-256, the non-black pixel count, the channel means and
 * each cell of the 32 x 18 luminance grid (rows top down, luma (77R + 150G + 29B) &gt;&gt; 8, rounded
 * mean), as the render oracle computes them. Cells that differ are listed with both values.
 */
final class ClientstepWindowPixels {
  private static final int WIDTH = 854, HEIGHT = 480, COLUMNS = 32, ROWS = 18;

  private ClientstepWindowPixels() {
  }

  static List<String> compare(byte[] raw, List<String> evidence) throws Exception {
    ClientstepWorkspace.require(raw.length == WIDTH * HEIGHT * 4, "framebuffer is not 854x480 RGBA");
    long[] sums = new long[4];
    int lit = 0;
    for (int at = 0; at < raw.length; at += 4) {
      for (int channel = 0; channel < 4; channel++)
        sums[channel] += raw[at + channel] & 0xFF;
      if (((raw[at] | raw[at + 1] | raw[at + 2]) & 0xFF) != 0)
        lit++;
    }
    List<String> out = new ArrayList<>();
    String sha = HexDigest.sha256Hex(raw);
    out.add("rgba_sha256 window=" + sha + " render=" + field(evidence, "rgba_sha256 ")
        + (sha.equals(field(evidence, "rgba_sha256 ")) ? " EQUAL" : " DIFFERENT"));
    out.add("non_black_pixels window=" + lit + " render=" + field(evidence, "non_black_pixels "));
    double pixels = WIDTH * HEIGHT;
    out.add(String.format(Locale.ROOT, "channel_mean window r=%.4f g=%.4f b=%.4f a=%.4f render %s", sums[0] / pixels,
        sums[1] / pixels, sums[2] / pixels, sums[3] / pixels, field(evidence, "channel_mean ")));
    int start = evidence.indexOf("luma_grid " + COLUMNS + " " + ROWS) + 1, differing = 0, worst = 0;
    ClientstepWorkspace.require(start > 0, "render evidence has no 32x18 luma grid");
    List<String> cells = new ArrayList<>();
    for (int row = 0; row < ROWS; row++) {
      String[] frozen = evidence.get(start + row).split(" ");
      for (int column = 0; column < COLUMNS; column++) {
        int mine = luma(raw, column, row), theirs = Integer.parseInt(frozen[column]);
        if (mine != theirs) {
          differing++;
          worst = Math.max(worst, Math.abs(mine - theirs));
          cells.add("cell " + column + "," + row + " window=" + mine + " render=" + theirs);
        }
      }
    }
    out.add("luma_grid differing=" + differing + " of " + COLUMNS * ROWS + " max_delta=" + worst);
    out.addAll(cells);
    return out;
  }

  /** One grid cell's rounded mean luminance; grid rows run top down, framebuffer rows bottom up. */
  private static int luma(byte[] raw, int column, int row) {
    long total = 0;
    int count = 0;
    for (int top = row * HEIGHT / ROWS; top < (row + 1) * HEIGHT / ROWS; top++) {
      int line = (HEIGHT - 1 - top) * WIDTH * 4;
      for (int left = column * WIDTH / COLUMNS; left < (column + 1) * WIDTH / COLUMNS; left++) {
        int at = line + left * 4;
        total += (77 * (raw[at] & 0xFF) + 150 * (raw[at + 1] & 0xFF) + 29 * (raw[at + 2] & 0xFF)) >> 8;
        count++;
      }
    }
    return (int) ((total + count / 2) / count);
  }

  private static String field(List<String> evidence, String prefix) {
    for (String line : evidence)
      if (line.startsWith(prefix))
        return line.substring(prefix.length()).trim();
    throw new IllegalStateException("render evidence has no " + prefix.trim());
  }
}
