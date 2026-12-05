import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Loader and side classification of a fetched MCArchive file, for its {@code index.tsv} row. */
final class ModSurfaceMcArchiveInspect {
  private static final Set<String> LOADER_CLASSES = Set.of(
      "ModLoader.class", "BaseMod.class", "ModLoaderMp.class", "BaseModMp.class");

  private ModSurfaceMcArchiveInspect() {
  }

  /**
   * The loader and side an archive targets, read from its entries and one level of nested
   * archives. Loader: {@code loader} when it defines a mod loader or loader API itself (ModLoader
   * or BaseMod classes, or the Forge or FML API packages), {@code bukkit} for a Bukkit plugin or
   * Bukkit server port, else {@code fabric}, {@code forge}, {@code modloader}, {@code jar-mod},
   * {@code none} without classes, or {@code unreadable} for a truncated or non-zip archive.
   * Side: {@code client}, {@code server}, {@code universal} or {@code unknown}, from the file
   * name, else from references to the client or server main class.
   */
  static String[] inspect(byte[] data, String fileName) {
    Set<String> loaders = new TreeSet<>();
    boolean[] refs = new boolean[2];
    try {
      if (!hasEndRecord(data)) {
        throw new IOException("no zip end record");
      }
      scan(data, loaders, refs, 0);
    } catch (IOException | RuntimeException error) {
      return new String[] {"unreadable", "unknown"};
    }
    String lower = fileName.toLowerCase(Locale.ROOT);
    if (lower.contains("bukkit")) {
      loaders.add("bukkit");
    }
    String loader = loaders.contains("bukkit") ? "bukkit" : loaders.contains("fabric") ? "fabric"
        : loaders.contains("loader") ? "loader" : loaders.contains("forge") ? "forge"
        : loaders.contains("modloader") ? "modloader" : loaders.contains("jar-mod") ? "jar-mod"
        : loaders.contains("unreadable") ? "unreadable" : "none";
    String side = lower.contains("universal") ? "universal"
        : lower.contains("bukkit") ? "server"
        : lower.contains("server") || lower.contains("smp") ? "server"
        : lower.contains("client") || lower.contains("ssp") ? "client"
        : refs[0] && refs[1] ? "universal" : refs[0] ? "client" : refs[1] ? "server" : "unknown";
    return new String[] {loader, side};
  }

  /** True when a zip end-of-central-directory record sits within the archive's last 64 KiB. */
  private static boolean hasEndRecord(byte[] data) {
    for (int i = data.length - 22; i >= Math.max(0, data.length - 65557); i--) {
      if (data[i] == 'P' && data[i + 1] == 'K' && data[i + 2] == 5 && data[i + 3] == 6) {
        return true;
      }
    }
    return false;
  }

  private static void scan(byte[] data, Set<String> loaders, boolean[] refs, int depth)
      throws IOException {
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
      for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
        String name = entry.getName();
        String base = name.substring(name.lastIndexOf('/') + 1);
        String lower = name.toLowerCase(Locale.ROOT);
        if (base.equals("fabric.mod.json")) {
          loaders.add("fabric");
        } else if (base.equals("plugin.yml")) {
          loaders.add("bukkit");
        } else if (base.equals("mcmod.info")) {
          loaders.add("forge");
        } else if (name.endsWith(".class")) {
          boolean topLevel = name.equals(base) || name.equals("net/minecraft/src/" + base);
          if (topLevel && LOADER_CLASSES.contains(base) || name.startsWith("cpw/mods/fml/")
              || name.startsWith("forge/") || name.contains("/src/forge/")
              || name.startsWith("net/minecraftforge/")) {
            loaders.add("loader");
          }
          if (base.startsWith("mod_")) {
            loaders.add("modloader");
          }
          loaders.add("jar-mod");
          String text = new String(zip.readAllBytes(), StandardCharsets.ISO_8859_1);
          if (text.contains("forge/") || text.contains("net/minecraftforge/")) {
            loaders.add("forge");
          }
          refs[0] |= text.contains("net/minecraft/client/Minecraft");
          refs[1] |= text.contains("net/minecraft/server/MinecraftServer");
        } else if (depth == 0 && (lower.endsWith(".jar") || lower.endsWith(".zip"))) {
          scan(zip.readAllBytes(), loaders, refs, depth + 1);
        }
      }
    }
  }
}
