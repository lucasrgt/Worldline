import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * Local-only PNG dumper for human inspection ({@code .worldline/render/dump/}, gitignored).
 * Converts bottom-to-top OpenGL RGBA pixels into an opaque top-to-bottom RGB PNG (Beta 1.7.3
 * clears sky alpha to 0.0F, which desktop swapchains present as opaque).
 */
public final class RenderPng {
  private RenderPng() {
  }

  public static void writeRgbPng(Path target, int width, int height, ByteBuffer rgba)
      throws IOException {
    Files.createDirectories(target.getParent());
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    int[] row = new int[width];
    for (int vy = 0; vy < height; vy++) {
      int glY = height - 1 - vy;
      int base = glY * width * 4;
      for (int vx = 0; vx < width; vx++) {
        int off = base + vx * 4;
        int r = rgba.get(off) & 0xFF;
        int g = rgba.get(off + 1) & 0xFF;
        int b = rgba.get(off + 2) & 0xFF;
        row[vx] = (r << 16) | (g << 8) | b;
      }
      image.setRGB(0, vy, width, 1, row, 0, width);
    }
    if (!ImageIO.write(image, "png", target.toFile())) {
      throw new IOException("PNG writer unavailable for " + target);
    }
  }
}
