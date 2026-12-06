import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plans the dedicated-server packs that go with the client builds of
 * {@code ModScan launcherpacks-fetch}: the server zips the legacy Technic launcher's
 * {@code CHECKSUM.md5} lists for a pack build, the {@code serverPackUrl} the Technic Platform API
 * gives for a pack, and the {@code serverPack} the legacy FTB lists give for a pack version.
 * Only the launchers' own hosts are used; a server pack anywhere else is skipped and listed.
 */
final class ModSurfacePackServers {
  private static final Pattern VERSION = Pattern.compile("(?i)_v?(\\d[\\w.]*)\\.zip$");
  private final ModSurfacePackSources sources;

  ModSurfacePackServers(ModSurfacePackSources sources) {
    this.sources = sources;
  }

  List<ModSurfacePackSources.PackBuild> plan(List<ModSurfacePackSources.PackBuild> clients) {
    List<ModSurfacePackSources.PackBuild> out = new ArrayList<>();
    TreeSet<String> planned = new TreeSet<>();
    for (ModSurfacePackSources.PackBuild b : clients) {
      String url = switch (b.source()) {
        case "technic-legacy" -> legacy(b);
        case "ftb" -> sources.serverPacks.getOrDefault("ftb\t" + b.pack() + "\t" + b.build(), "");
        default -> "";
      };
      add(out, planned, b.source() + "-server", b.pack(), b.build(), b.title(), url,
          url.isEmpty() ? null : sources.checksums.get(legacyPath(url)));
    }
    for (Map.Entry<String, String> e : sources.serverPacks.entrySet()) {
      String[] key = e.getKey().split("\t");
      Matcher v = VERSION.matcher(e.getValue());
      if (key[0].equals("technic") && !e.getValue().isEmpty()) {
        add(out, planned, "technic-server", key[1], v.find() ? v.group(1) : "1", key[1],
            e.getValue(), null);
      }
    }
    return out;
  }

  /** The server zip the legacy checksum list names for this pack build, else "". */
  private String legacy(ModSurfacePackSources.PackBuild b) {
    Pattern name = Pattern.compile("servers/" + Pattern.quote(b.pack().toLowerCase(Locale.ROOT))
        + "/[^/]*_server_v?" + Pattern.quote(b.build().toLowerCase(Locale.ROOT)) + "\\.zip");
    for (String path : sources.checksums.keySet()) {
      if (name.matcher(path).matches()) {
        return ModSurfacePackSources.LEGACY + "/" + sources.checksumNames.get(path);
      }
    }
    return "";
  }

  private static String legacyPath(String url) {
    String prefix = ModSurfacePackSources.LEGACY + "/";
    return url.startsWith(prefix) ? url.substring(prefix.length()).toLowerCase(Locale.ROOT) : "";
  }

  private void add(List<ModSurfacePackSources.PackBuild> out, TreeSet<String> planned,
      String source, String pack, String build, String title, String url, String md5) {
    if (url.isEmpty() || !planned.add(source + "\t" + pack + "\t" + build)) {
      return;
    }
    String host = URI.create(url.replace(" ", "%20")).getHost().toLowerCase(Locale.ROOT);
    if (!host.endsWith("technicpack.net") && !host.endsWith("creeper.host")) {
      sources.skipped.add(source + "\t" + pack + "\t" + build + "\tserver pack on " + host
          + ", not a launcher host");
      return;
    }
    out.add(new ModSurfacePackSources.PackBuild(source, pack, build, title + " (server)",
        sources.era, "", List.of(new ModSurfacePackSources.ModRef(pack + "-server", build, url,
            md5, -1, "server", "pack-zip,server-pack"))));
  }
}
