package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;

/**
 * Harness-boundary texture-pack fault ops for {@link ClientstepFaults}: populates or clears
 * {@code texturepacks/} with truncated zips, non-zip garbage, metadata-free zips, corrupt
 * thumbnails, or deterministic valid zips (all timestamps fixed at epoch 0).
 */
final class ClientstepFaultTexpack {
  private ClientstepFaultTexpack() {
  }

  static String apply(net.minecraft.client.Minecraft mc, File runDir, String[] op)
      throws IOException {
    ClientstepScript.require(op.length >= 3, "fault texpack needs mode");
    if ("probe".equals(op[2])) {
      TexturePackBase pack = mc.texturePackList.selectedTexturePack;
      int grass = readProbe(pack, "/misc/grasscolor.png");
      int miss = readProbe(pack, "/worldline-missing.png");
      return "grass=" + grass + " miss=" + miss;
    }
    File dir = new File(runDir, "texturepacks");
    Files.createDirectories(dir.toPath());
    switch (op[2]) {
      case "clear":
        ClientstepFaults.clearTree(dir);
        return "1";
      case "truncated": {
        File zip = new File(dir, "broken.zip");
        byte[] trunc = new byte[] {0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00, 0x08, 0x00};
        Files.write(zip.toPath(), trunc);
        zip.setLastModified(0L);
        return "1";
      }
      case "garbage": {
        File nonZip = new File(dir, "readme.txt");
        Files.write(nonZip.toPath(), "not a zip".getBytes(StandardCharsets.UTF_8));
        nonZip.setLastModified(0L);
        File sub = new File(dir, "folder.zip");
        Files.createDirectories(sub.toPath());
        File bad = new File(dir, "garbage.zip");
        Files.write(bad.toPath(), new byte[] {1, 2, 3, 4, 5, 6, 7, 8});
        bad.setLastModified(0L);
        return "1";
      }
      case "no-meta": {
        File zip = new File(dir, "nometa.zip");
        writeZip(zip, new String[] {"dummy.txt"},
            new byte[][] {"ok".getBytes(StandardCharsets.UTF_8)});
        return "1";
      }
      case "bad-png": {
        File zip = new File(dir, "badpng.zip");
        String txt = "Line one exceeds thirty four characters for truncation\nLine two ok\n";
        writeZip(zip, new String[] {"pack.txt", "pack.png"},
            new byte[][] {txt.getBytes(StandardCharsets.UTF_8), new byte[] {9, 8, 7, 6}});
        return "1";
      }
      case "valid": {
        File zip = new File(dir, "valid.zip");
        String txt = "Worldline custom texture pack description exceeding 34 chars\nSecond line\n";
        byte[] png16 = solidPng(16, 16, 0xFF33AA55);
        byte[] grass = solidPng(256, 256, 0xFF55CC44);
        writeZip(zip, new String[] {"pack.txt", "pack.png", "misc/grasscolor.png"},
            new byte[][] {txt.getBytes(StandardCharsets.UTF_8), png16, grass});
        return "1";
      }
      default:
        throw new IllegalArgumentException("unknown fault texpack mode: " + op[2]);
    }
  }

  private static int readProbe(TexturePackBase pack, String path) throws IOException {
    java.io.InputStream in = pack.getResourceAsStream(path);
    if (in == null) {
      return 0;
    }
    try {
      return in.read() >= 0 ? 1 : 0;
    } finally {
      in.close();
    }
  }

  private static void writeZip(File target, String[] names, byte[][] payloads) throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    ZipOutputStream out = new ZipOutputStream(raw);
    try {
      for (int i = 0; i < names.length; i++) {
        ZipEntry entry = new ZipEntry(names[i]);
        entry.setTime(0L);
        out.putNextEntry(entry);
        out.write(payloads[i]);
        out.closeEntry();
      }
    } finally {
      out.close();
    }
    Files.write(target.toPath(), raw.toByteArray());
    target.setLastModified(0L);
  }

  private static byte[] solidPng(int w, int h, int argb) throws IOException {
    BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    for (int y = 0; y < h; y++) {
      for (int x = 0; x < w; x++) {
        image.setRGB(x, y, argb);
      }
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(image, "png", out);
    return out.toByteArray();
  }
}
