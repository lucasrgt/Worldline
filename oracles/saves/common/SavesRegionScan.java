import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.zip.GZIPInputStream;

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

  static int regionHeaderEntry(File regionFile, int localX, int localZ) throws IOException {
    int slot = (localX & 31) + ((localZ & 31) << 5);
    try (RandomAccessFile raf = new RandomAccessFile(regionFile, "r")) {
      raf.seek(slot * 4L);
      return raf.readInt();
    }
  }

  /**
   * Reads a gzipped {@code level.dat*} file and returns {@code version=<v> time=<t>
   * player=<bool> name=<levelName>} without failing on optional fields.
   */
  static String summarizeLevelDat(File file) throws IOException {
    try (DataInputStream in = new DataInputStream(new GZIPInputStream(new FileInputStream(file)))) {
      if (in.readByte() != 10) {
        throw new IOException("expected root TAG_Compound");
      }
      skipString(in);
      int version = -1;
      long time = -1L;
      boolean hasPlayer = false;
      String levelName = "";
      int rootTag;
      while ((rootTag = in.readByte() & 0xFF) != 0) {
        String key = readString(in);
        if (rootTag == 10 && "Data".equals(key)) {
          int dataTag;
          while ((dataTag = in.readByte() & 0xFF) != 0) {
            String dk = readString(in);
            if (dataTag == 3 && "version".equals(dk)) {
              version = in.readInt();
            } else if (dataTag == 4 && "Time".equals(dk)) {
              time = in.readLong();
            } else if (dataTag == 8 && "LevelName".equals(dk)) {
              levelName = readString(in);
            } else if (dataTag == 10 && "Player".equals(dk)) {
              hasPlayer = true;
              skipPayload(in, dataTag);
            } else {
              skipPayload(in, dataTag);
            }
          }
        } else {
          skipPayload(in, rootTag);
        }
      }
      return "v=" + version + ":time=" + time + ":player=" + hasPlayer + ":name=" + levelName;
    }
  }

  private static String readString(DataInputStream in) throws IOException {
    int len = in.readUnsignedShort();
    byte[] bytes = new byte[len];
    in.readFully(bytes);
    return new String(bytes, StandardCharsets.UTF_8);
  }

  private static void skipString(DataInputStream in) throws IOException {
    int len = in.readUnsignedShort();
    in.skipBytes(len);
  }

  private static void skipPayload(DataInputStream in, int type) throws IOException {
    switch (type) {
      case 1: in.readByte(); break;
      case 2: in.readShort(); break;
      case 3: in.readInt(); break;
      case 4: in.readLong(); break;
      case 5: in.readFloat(); break;
      case 6: in.readDouble(); break;
      case 7: in.skipBytes(in.readInt()); break;
      case 8: skipString(in); break;
      case 9:
        int et = in.readByte() & 0xFF;
        int n = in.readInt();
        for (int i = 0; i < n; i++) {
          skipPayload(in, et);
        }
        break;
      case 10:
        int nt;
        while ((nt = in.readByte() & 0xFF) != 0) {
          skipString(in);
          skipPayload(in, nt);
        }
        break;
      case 11: in.skipBytes(in.readInt() * 4); break;
      default: throw new IOException("unknown NBT tag " + type);
    }
  }
}
