import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;

/**
 * Generates a 100% first-party deterministic geometric texture pack zip at runtime under the
 * gitignored run directory (never committed, never derived from Mojang assets).
 */
public final class ProceduralTexturePack {
  public static final String PACK_NAME = "worldline-procedural.zip";
  private static final long FIXED_TIME = 1310040000000L;
  private static final Set<Integer> CUTOUT_TILES = Collections.unmodifiableSet(new HashSet<>(
      Arrays.asList(11, 12, 13, 15, 28, 29, 39, 49, 52, 53, 55, 56, 63, 65, 79,
          80, 81, 82, 83, 88, 89, 90, 91, 92, 93, 94, 95, 97, 98, 99,
          100, 101, 112, 115, 128, 129, 131, 132, 133, 144, 145, 147, 164, 165, 179)));
  private static final Set<Integer> GRAYSCALE_TILES = Collections.unmodifiableSet(new HashSet<>(
      Arrays.asList(0, 38, 39, 52, 53, 56, 132, 133)));
  private static final Set<Integer> TRANSLUCENT_TILES = Collections.unmodifiableSet(new HashSet<>(
      Arrays.asList(14, 67, 205, 206, 207, 222, 223)));

  private ProceduralTexturePack() {
  }

  public static Path install(Path runDir) throws IOException {
    Path packsDir = runDir.resolve("texturepacks");
    Files.createDirectories(packsDir);
    Path zipPath = packsDir.resolve(PACK_NAME);
    try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipPath))) {
      zip.setLevel(6);
      writeEntry(zip, "pack.txt",
          "Worldline Procedural Pack\nGeometric first-party test grid\n"
              .getBytes(StandardCharsets.UTF_8));
      writeEntry(zip, "pack.png", pngBytes(buildPackThumbnail()));
      writeEntry(zip, "terrain.png", pngBytes(buildTerrainAtlas()));
      writeEntry(zip, "gui/items.png", pngBytes(buildItemsAtlas()));
      writeEntry(zip, "environment/clouds.png", pngBytes(buildClouds()));
    }
    Files.setLastModifiedTime(zipPath, FileTime.fromMillis(FIXED_TIME));
    return zipPath;
  }

  private static BufferedImage buildPackThumbnail() {
    BufferedImage img = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
    for (int y = 0; y < 128; y++) {
      for (int x = 0; x < 128; x++) {
        int dx = x - 64;
        int dy = y - 64;
        int ring = (dx * dx + dy * dy) / 256;
        boolean check = ((x >> 4) ^ (y >> 4)) % 2 == 0;
        int r = check ? 40 + (x * 160 / 128) : 20 + (y * 120 / 128);
        int g = (ring % 2 == 0) ? 180 : 90;
        int b = 220 - (x * 120 / 128);
        if (x < 4 || x >= 124 || y < 4 || y >= 124) {
          r = 245;
          g = 215;
          b = 60;
        }
        img.setRGB(x, y, argb(255, r, g, b));
      }
    }
    drawBanner(img, 24, 48, 80, 32, argb(255, 20, 28, 42));
    drawLetter(img, 36, 54, 4, true, argb(255, 250, 230, 80));
    drawLetter(img, 68, 54, 4, false, argb(255, 110, 235, 255));
    return img;
  }

  private static BufferedImage buildTerrainAtlas() {
    BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
    for (int ty = 0; ty < 16; ty++) {
      for (int tx = 0; tx < 16; tx++) {
        int idx = ty * 16 + tx;
        drawTerrainTile(img, tx * 16, ty * 16, tx, ty, idx);
      }
    }
    return img;
  }

  private static void drawTerrainTile(
      BufferedImage img, int ox, int oy, int tx, int ty, int idx) {
    boolean cutout = CUTOUT_TILES.contains(idx);
    boolean gray = GRAYSCALE_TILES.contains(idx);
    boolean translucent = TRANSLUCENT_TILES.contains(idx);
    int baseR = gray ? 196 : 64 + ((tx * 47 + ty * 19) % 168);
    int baseG = gray ? 196 : 64 + ((tx * 23 + ty * 53) % 168);
    int baseB = gray ? 196 : 64 + ((tx * 37 + ty * 29) % 168);
    if (idx == 14) {
      baseR = 180;
      baseG = 60;
      baseB = 220;
    } else if (translucent) {
      baseR = 50;
      baseG = 145;
      baseB = 230;
    }
    for (int py = 0; py < 16; py++) {
      for (int px = 0; px < 16; px++) {
        if (cutout) {
          boolean frame = px == 1 || px == 14 || py == 1 || py == 14
              || px == py || px + py == 15 || px == 7 || px == 8;
          if (!frame) {
            img.setRGB(ox + px, oy + py, 0);
            continue;
          }
        }
        int alpha = translucent ? 175 : 255;
        boolean border = px == 0 || px == 15 || py == 0 || py == 15;
        boolean subCheck = ((px >> 2) ^ (py >> 2)) % 2 == 0;
        int shift = border ? -42 : (subCheck ? 18 : -14);
        if (px == 7 || py == 7) {
          shift += 10;
        }
        int r = clamp(baseR + shift);
        int g = clamp(baseG + shift);
        int b = clamp(baseB + shift);
        img.setRGB(ox + px, oy + py, argb(alpha, r, g, b));
      }
    }
  }

  private static BufferedImage buildItemsAtlas() {
    BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
    for (int ty = 0; ty < 16; ty++) {
      for (int tx = 0; tx < 16; tx++) {
        int r = 70 + ((tx * 43 + ty * 29) % 175);
        int g = 70 + ((tx * 19 + ty * 47) % 175);
        int b = 70 + ((tx * 31 + ty * 59) % 175);
        for (int py = 0; py < 16; py++) {
          for (int px = 0; px < 16; px++) {
            int dist = Math.abs(px - 7) + Math.abs(py - 7);
            if (dist <= 5) {
              int shade = dist == 5 ? -40 : (dist <= 2 ? 35 : 0);
              img.setRGB(tx * 16 + px, ty * 16 + py,
                  argb(255, clamp(r + shade), clamp(g + shade), clamp(b + shade)));
            } else {
              img.setRGB(tx * 16 + px, ty * 16 + py, 0);
            }
          }
        }
      }
    }
    return img;
  }

  private static BufferedImage buildClouds() {
    BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
    for (int y = 0; y < 256; y++) {
      for (int x = 0; x < 256; x++) {
        boolean band = ((x / 16) + (y / 16)) % 2 == 0 && (x % 16) >= 2 && (x % 16) < 14
            && (y % 16) >= 2 && (y % 16) < 14;
        img.setRGB(x, y, band ? argb(255, 240, 248, 255) : 0);
      }
    }
    return img;
  }

  private static void drawBanner(BufferedImage img, int x0, int y0, int w, int h, int color) {
    for (int y = y0; y < y0 + h; y++) {
      for (int x = x0; x < x0 + w; x++) {
        img.setRGB(x, y, color);
      }
    }
  }

  private static void drawLetter(
      BufferedImage img, int ox, int oy, int scale, boolean isW, int color) {
    String[] rows = isW
        ? new String[] {"X...X", "X...X", "X.X.X", "XX.XX", "X...X"}
        : new String[] {"X....", "X....", "X....", "X....", "XXXXX"};
    for (int r = 0; r < rows.length; r++) {
      for (int c = 0; c < rows[r].length(); c++) {
        if (rows[r].charAt(c) == 'X') {
          drawBanner(img, ox + c * scale, oy + r * scale, scale, scale, color);
        }
      }
    }
  }

  private static byte[] pngBytes(BufferedImage img) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(img, "PNG", out);
    return out.toByteArray();
  }

  private static void writeEntry(ZipOutputStream zip, String name, byte[] data)
      throws IOException {
    ZipEntry entry = new ZipEntry(name);
    entry.setTime(FIXED_TIME);
    zip.putNextEntry(entry);
    zip.write(data);
    zip.closeEntry();
  }

  private static int clamp(int v) {
    return Math.max(0, Math.min(255, v));
  }

  private static int argb(int a, int r, int g, int b) {
    return (a << 24) | (r << 16) | (g << 8) | b;
  }
}
