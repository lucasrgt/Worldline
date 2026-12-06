import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Decode evidence images and measure all four channels, including transparent pixels. */
class ReportFrame {
    public static void main(String[] args) throws Exception {
        BufferedImage expected = read(args[0]), observed = read(args[1]);
        int width = expected.getWidth(), height = expected.getHeight();
        int wide = Math.max(width, observed.getWidth()), tall = Math.max(height, observed.getHeight());
        BufferedImage heat = new BufferedImage(wide, tall, BufferedImage.TYPE_INT_RGB);
        long changed = 0;
        int peak = 0;
        for (int y = 0; y < tall; y++) {
            for (int x = 0; x < wide; x++) {
                boolean before = x < width && y < height;
                boolean after = x < observed.getWidth() && y < observed.getHeight();
                int delta = before == after ? 0 : 255;
                if (before && after) {
                    int a = expected.getRGB(x, y), b = observed.getRGB(x, y);
                    for (int shift = 0; shift < 32; shift += 8)
                        delta = Math.max(delta, Math.abs(((a >>> shift) & 255) - ((b >>> shift) & 255)));
                }
                if (delta > 0) changed++;
                peak = Math.max(peak, delta);
                heat.setRGB(x, y, delta == 0 ? 0x182431 : (0xff0000 | (64 + delta / 2) << 8));
            }
        }
        Path dir = Path.of(args[2]);
        // Re-encode all three images. Drop private PNG metadata before embedding.
        ImageIO.write(expected, "png", dir.resolve("expected.png").toFile());
        ImageIO.write(observed, "png", dir.resolve("observed.png").toFile());
        ImageIO.write(heat, "png", dir.resolve("heat.png").toFile());
        System.out.printf("%d %d %d %d %d %d%n", width, height,
                observed.getWidth(), observed.getHeight(), changed, peak);
    }

    private static BufferedImage read(String path) throws Exception {
        BufferedImage image = ImageIO.read(Path.of(path).toFile());
        if (image == null) throw new IllegalArgumentException("unreadable evidence image");
        return image;
    }
}
