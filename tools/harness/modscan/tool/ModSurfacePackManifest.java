import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Pack-build manifests of {@code ModScan launcherpacks-fetch}: one JSON file per build with the
 * exact mod list the launcher installs (name, version, URL, MD5), what each download produced and
 * where each stored unit lives. A rerun reads its era's manifests back as a download cache, so a
 * file is fetched once however many builds list it; downloads that failed with a transient error
 * are retried.
 */
final class ModSurfacePackManifest {
  private ModSurfacePackManifest() {
  }

  static void write(Path file, ModSurfacePackSources.PackBuild b, String era,
      Map<ModSurfacePackSources.ModRef, ModSurfacePackFetch.Download> results, String mismatch)
      throws IOException {
    StringBuilder s = new StringBuilder("{\n");
    field(s, 1, "source", b.source()).append(",\n");
    field(s, 1, "pack", b.pack()).append(",\n");
    field(s, 1, "build", b.build()).append(",\n");
    field(s, 1, "title", b.title()).append(",\n");
    field(s, 1, "era", era).append(",\n");
    field(s, 1, "minecraft", b.minecraft()).append(",\n");
    field(s, 1, "forge", b.forge()).append(",\n");
    field(s, 1, "era_mismatch", mismatch == null ? "" : mismatch).append(",\n");
    s.append("  \"mods\": [");
    String sep = "\n";
    for (Map.Entry<ModSurfacePackSources.ModRef, ModSurfacePackFetch.Download> e
        : results.entrySet()) {
      ModSurfacePackSources.ModRef m = e.getKey();
      ModSurfacePackFetch.Download d = e.getValue();
      s.append(sep).append("    {\n");
      sep = ",\n";
      field(s, 3, "name", m.name()).append(",\n");
      field(s, 3, "version", m.version()).append(",\n");
      field(s, 3, "url", m.url()).append(",\n");
      field(s, 3, "md5", m.md5() == null ? "" : m.md5()).append(",\n");
      field(s, 3, "size", Long.toString(m.size())).append(",\n");
      field(s, 3, "pack_side", m.side()).append(",\n");
      field(s, 3, "note", m.note()).append(",\n");
      field(s, 3, "status", d.status()).append(",\n");
      field(s, 3, "download_bytes", Long.toString(d.bytes())).append(",\n");
      field(s, 3, "download_sha256", d.sha256()).append(",\n");
      field(s, 3, "era_mismatch", d.eraMismatch() == null ? "" : d.eraMismatch()).append(",\n");
      s.append("      \"notes\": [");
      String ns = "";
      for (String n : d.notes()) {
        s.append(ns).append(quote(n));
        ns = ", ";
      }
      s.append("],\n      \"units\": [");
      String us = "\n";
      for (ModSurfacePackStore.Unit u : d.units()) {
        s.append(us).append("        {");
        us = ",\n";
        field(s, 0, "file", u.file()).append(", ");
        field(s, 0, "sha256", u.sha256()).append(", ");
        field(s, 0, "path", u.path()).append(", ");
        field(s, 0, "entry", u.entry()).append(", ");
        field(s, 0, "side", u.side()).append(", ");
        field(s, 0, "note", u.note()).append(", ");
        field(s, 0, "bytes", Long.toString(u.bytes())).append("}");
      }
      s.append(d.units().isEmpty() ? "]\n" : "\n      ]\n").append("    }");
    }
    s.append("\n  ]\n}\n");
    Files.writeString(file, s.toString(), StandardCharsets.UTF_8);
  }

  /** Download outcomes recorded by earlier runs, keyed like {@link ModSurfacePackFetch#key}. */
  static Map<String, ModSurfacePackFetch.Download> readCache(Path dir, String era)
      throws IOException {
    Map<String, ModSurfacePackFetch.Download> cache = new TreeMap<>();
    if (!Files.isDirectory(dir)) {
      return cache;
    }
    List<Path> files;
    try (Stream<Path> list = Files.list(dir)) {
      files = list.filter(p -> p.toString().endsWith(".json")).sorted().toList();
    }
    Path localRoot = dir.getParent().getParent();
    for (Path f : files) {
      Map<?, ?> root = JsonLite.asObject(JsonLite.parse(Files.readString(f)));
      if (!era.equals(ModSurfacePackSources.str(root.get("era")))) {
        continue;
      }
      for (Object o : ModSurfacePackSources.list(root.get("mods"))) {
        Map<?, ?> m = JsonLite.asObject(o);
        String status = ModSurfacePackSources.str(m.get("status"));
        if (status.equals("planned") || status.startsWith("retry:")) {
          continue;
        }
        List<ModSurfacePackStore.Unit> units = new ArrayList<>();
        boolean present = true;
        for (Object uo : ModSurfacePackSources.list(m.get("units"))) {
          Map<?, ?> u = JsonLite.asObject(uo);
          String path = ModSurfacePackSources.str(u.get("path"));
          present &= Files.isRegularFile(localRoot.resolve(path));
          units.add(new ModSurfacePackStore.Unit(ModSurfacePackSources.str(u.get("file")),
              ModSurfacePackSources.str(u.get("sha256")), path,
              ModSurfacePackSources.str(u.get("entry")), ModSurfacePackSources.str(u.get("side")),
              ModSurfacePackSources.str(u.get("note")),
              Long.parseLong(ModSurfacePackSources.str(u.get("bytes")))));
        }
        List<String> notes = new ArrayList<>();
        for (Object n : ModSurfacePackSources.list(m.get("notes"))) {
          notes.add(ModSurfacePackSources.str(n));
        }
        String mismatch = ModSurfacePackSources.str(m.get("era_mismatch"));
        ModSurfacePackSources.ModRef ref = new ModSurfacePackSources.ModRef("",
            "", ModSurfacePackSources.str(m.get("url")), ModSurfacePackSources.str(m.get("md5")),
            -1, "", "");
        if (present) {
          // A failed download is remembered for its URL only: a mirror with the same MD5 may work.
          cache.put(status.equals("ok") ? ModSurfacePackFetch.key(ref) : "url:" + ref.url(),
              new ModSurfacePackFetch.Download(status,
              Long.parseLong(ModSurfacePackSources.str(m.get("download_bytes"))),
              ModSurfacePackSources.str(m.get("download_sha256")), units, notes,
              mismatch.isEmpty() ? null : mismatch));
        }
      }
    }
    return cache;
  }

  private static StringBuilder field(StringBuilder s, int indent, String key, String value) {
    return s.append("  ".repeat(indent)).append(quote(key)).append(": ").append(quote(value));
  }

  static String quote(String v) {
    StringBuilder q = new StringBuilder("\"");
    for (char c : v.toCharArray()) {
      if (c == '"' || c == '\\') {
        q.append('\\').append(c);
      } else if (c < 0x20) {
        q.append(String.format("\\u%04x", (int) c));
      } else {
        q.append(c);
      }
    }
    return q.append('"').toString();
  }
}
