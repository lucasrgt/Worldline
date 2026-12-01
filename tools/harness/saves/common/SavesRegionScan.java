import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Scans McRegion (*.mcr) or Anvil (*.mca) location headers for all present (cx, cz) coords. */
final class SavesRegionScan {
  private SavesRegionScan() {
  }

  static List<int[]> presentChunks(File regionDir) throws IOException {
    return presentChunks(regionDir, ".mcr");
  }

  static List<int[]> presentChunks(File regionDir, final String extension) throws IOException {
    List<int[]> chunks = new ArrayList<int[]>();
    File[] files = regionDir.listFiles(new FilenameFilter() {
      @Override
      public boolean accept(File dir, String name) {
        return name.startsWith("r.") && name.endsWith(extension);
      }
    });
    if (files == null) {
      return chunks;
    }
    Arrays.sort(files, new Comparator<File>() {
      @Override
      public int compare(File a, File b) {
        return a.getName().compareTo(b.getName());
      }
    });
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
    Collections.sort(chunks, new Comparator<int[]>() {
      @Override
      public int compare(int[] a, int[] b) {
        int c = Integer.compare(a[0], b[0]);
        return c != 0 ? c : Integer.compare(a[1], b[1]);
      }
    });
    return chunks;
  }
}
