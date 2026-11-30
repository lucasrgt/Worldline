import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Scans Beta 1.7.3 McRegion (*.mcr) location headers for all present (cx, cz) coordinates. */
final class SavesRegionScan {
  private SavesRegionScan() {
  }

  static List<int[]> presentChunks(File regionDir) throws IOException {
    List<int[]> chunks = new ArrayList<>();
    File[] files = regionDir.listFiles(
        (dir, name) -> name.startsWith("r.") && name.endsWith(".mcr"));
    if (files == null) {
      return chunks;
    }
    Arrays.sort(files, Comparator.comparing(File::getName));
    for (File file : files) {
      String[] parts = file.getName().split("\\.");
      int rx = Integer.parseInt(parts[1]);
      int rz = Integer.parseInt(parts[2]);
      try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
        for (int index = 0; index < 1024; index++) {
          if (raf.readInt() != 0) {
            int lx = index & 31;
            int lz = index >> 5;
            chunks.add(new int[] {(rx << 5) + lx, (rz << 5) + lz});
          }
        }
      }
    }
    chunks.sort(Comparator.comparingInt((int[] c) -> c[0]).thenComparingInt(c -> c[1]));
    return chunks;
  }
}
