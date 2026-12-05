import java.io.ByteArrayInputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Plans the pack builds of {@code ModScan launcherpacks-fetch} from the APIs the classic
 * launchers read: the Technic Platform API and the packs' Solder servers (current Technic
 * launcher), the legacy Technic launcher mirror ({@code modpacks.yml}, {@code modpack.yml},
 * {@code CHECKSUM.md5}), the legacy FTB launcher's {@code modpacks.xml} and
 * {@code thirdparty.xml}, and the ATLauncher API with each version's {@code Configs.json}. Each
 * build lists exactly the files that launcher downloads for it, minus the game itself.
 */
final class ModSurfacePackSources {
  static final String PLATFORM = "https://api.technicpack.net";
  static final String LEGACY = "https://mirror.technicpack.net/Technic";
  static final String FTB = "https://dist.creeper.host/FTB2";
  static final String ATL_API = "https://api.atlauncher.com/v1";
  static final String ATL_FILES = "https://download.nodecdn.net/containers/atl";
  /**
   * Search terms typed into the Technic launcher's modpack search to find era packs. The titles
   * the legacy launcher lists in its {@code modpacks.yml} are searched too, alone and after
   * "classic".
   */
  static final List<String> SEARCHES = List.of("1.2.5", "125", "b1.7.3", "beta 1.7.3", "1.7.3",
      "beta", "beta 1.7", "b1.7", "173", "classic", "retro", "nostalgia", "nostalgic",
      "old school", "vintage", "legacy", "technic", "technic 1.2.5", "1.2.5 modpack",
      "1.2.5 pack", "forge 1.2.5", "smp 1.2.5", "beta pack", "old beta", "beta modpack",
      "minecraft beta");
  private static final Pattern BETA_173 =
      Pattern.compile("(?i)(\\bb(eta)?[ _.-]?1[._]7[._]3\\b|\\bb173\\b|beta-173)");

  record ModRef(String name, String version, String url, String md5, long size, String side,
      String note) {
  }

  record PackBuild(String source, String pack, String build, String title, String minecraft,
      String forge, List<ModRef> mods) {
    String id() {
      return source + "." + pack + "-" + build;
    }
  }

  private final ModSurfacePackHttp http;
  final String era;
  final List<String> skipped = new ArrayList<>();
  /** Legacy launcher checksums by lower-case mirror path, and server pack URLs by pack key. */
  final Map<String, String> checksums = new TreeMap<>();
  final Map<String, String> checksumNames = new TreeMap<>();
  final Map<String, String> serverPacks = new TreeMap<>();

  ModSurfacePackSources(ModSurfacePackHttp http, String era) {
    this.http = http;
    this.era = era;
  }

  List<PackBuild> plan(List<String> sources) throws Exception {
    List<PackBuild> out = new ArrayList<>();
    if (sources.contains("technic-legacy")) {
      out.addAll(technicLegacy());
    }
    if (sources.contains("technic")) {
      out.addAll(technicPlatform());
    }
    if (sources.contains("ftb-legacy")) {
      out.addAll(ftbLegacy());
    }
    if (sources.contains("atlauncher")) {
      out.addAll(atLauncher());
    }
    if (sources.contains("servers")) {
      out.addAll(new ModSurfacePackServers(this).plan(out));
    }
    return out;
  }

  private List<PackBuild> technicLegacy() throws Exception {
    Map<String, String> md5 = checksums;
    for (String line : http.text(LEGACY + "/CHECKSUM.md5").split("\r?\n")) {
      int bar = line.indexOf('|');
      if (bar > 0) {
        String path = line.substring(bar + 1).replace('\\', '/');
        md5.put(path.toLowerCase(Locale.ROOT), line.substring(0, bar).toLowerCase(Locale.ROOT));
        checksumNames.put(path.toLowerCase(Locale.ROOT), path);
      }
    }
    List<PackBuild> out = new ArrayList<>();
    Matcher packs = Pattern.compile("(?m)^ {2,4}([A-Za-z0-9_-]+):\\s*'([^']*)'")
        .matcher(http.text(LEGACY + "/modpacks.yml"));
    while (packs.find()) {
      String pack = packs.group(1);
      String yml;
      try {
        yml = http.text(LEGACY + "/" + pack + "/modpack.yml");
      } catch (ModSurfacePackHttp.Failure f) {
        skipped.add("technic-legacy\t" + pack + "\t-\tno modpack.yml (" + f.status + ")");
        continue;
      }
      for (Map.Entry<String, Map<String, String>> b : legacyBuilds(yml).entrySet()) {
        Map<String, String> v = b.getValue();
        if (!era.equals(v.get(" minecraft"))) {
          continue;
        }
        List<ModRef> mods = new ArrayList<>();
        for (Map.Entry<String, String> m : v.entrySet()) {
          if (!m.getKey().startsWith(" ")) {
            String file = "mods/" + m.getKey() + "/" + m.getKey() + "-" + m.getValue() + ".zip";
            mods.add(new ModRef(m.getKey(), m.getValue(), LEGACY + "/" + file,
                md5.get(file.toLowerCase(Locale.ROOT)), -1, "", ""));
          }
        }
        out.add(new PackBuild("technic-legacy", pack, b.getKey(), packs.group(2),
            v.get(" minecraft"), v.getOrDefault(" forge", ""), mods));
      }
    }
    return out;
  }

  /** Builds of a legacy {@code modpack.yml}: mod name to version, plus " minecraft"/" forge". */
  static Map<String, Map<String, String>> legacyBuilds(String yml) {
    Map<String, Map<String, String>> builds = new LinkedHashMap<>();
    Map<String, String> current = null;
    boolean inBuilds = false;
    boolean inMods = false;
    for (String raw : yml.split("\r?\n")) {
      String line = raw.replaceAll("\\s+#.*$", "").replaceAll("\\s+$", "");
      if (line.isBlank() || line.trim().startsWith("#")) {
        continue;
      }
      int indent = line.length() - line.stripLeading().length();
      String[] kv = line.trim().split(":\\s*", 2);
      String key = unquote(kv[0]);
      String value = kv.length > 1 ? unquote(kv[1]) : "";
      if (indent == 0) {
        inBuilds = key.equals("builds");
      } else if (inBuilds && indent == 4) {
        current = new LinkedHashMap<>();
        builds.put(key, current);
      } else if (inBuilds && current != null && indent == 8) {
        inMods = key.equals("mods");
        if (!inMods && !value.isEmpty()) {
          current.put(" " + key, value);
        }
      } else if (inBuilds && current != null && inMods && indent >= 12 && !value.isEmpty()) {
        current.put(key, value);
      }
    }
    return builds;
  }

  private List<PackBuild> technicPlatform() throws Exception {
    TreeSet<String> slugs = new TreeSet<>();
    List<String> searches = new ArrayList<>(SEARCHES);
    Matcher titles = Pattern.compile("(?m)^ {2,4}[A-Za-z0-9_-]+:\\s*'([^']*)'")
        .matcher(http.text(LEGACY + "/modpacks.yml"));
    while (titles.find()) {
      searches.add(titles.group(1));
      searches.add("classic " + titles.group(1));
    }
    for (String q : searches) {
      Map<?, ?> hits = JsonLite.asObject(JsonLite.parse(http.text(PLATFORM
          + "/search?build=999&q=" + URLEncoder.encode(q, StandardCharsets.UTF_8))));
      for (Object hit : list(hits.get("modpacks"))) {
        slugs.add(JsonLite.asString(JsonLite.asObject(hit).get("slug")));
      }
    }
    List<PackBuild> out = new ArrayList<>();
    for (String slug : slugs) {
      Map<?, ?> p = JsonLite.asObject(JsonLite.parse(http.text(PLATFORM + "/modpack/" + slug
          + "?build=999")));
      String mc = str(p.get("minecraft"));
      String title = str(p.get("displayName"));
      String solder = str(p.get("solder"));
      String url = str(p.get("url"));
      if (!solder.isEmpty() && versionAtMost(mc, "1.4.7")) {
        List<PackBuild> builds = solderBuilds(solder.endsWith("/") ? solder : solder + "/", slug,
            title);
        out.addAll(builds);
        serverPacks.put("technic\t" + slug, builds.isEmpty() ? "" : str(p.get("serverPackUrl")));
      } else if (solder.isEmpty() && !url.isEmpty() && platformEra(mc, slug + " " + title)) {
        serverPacks.put("technic\t" + slug, str(p.get("serverPackUrl")));
        out.add(new PackBuild("technic", slug, str(p.get("version")).isEmpty() ? "1"
            : str(p.get("version")).replaceAll("[^A-Za-z0-9._-]", "_"), title, mc, "",
            List.of(new ModRef(slug, str(p.get("version")), url, null, -1, "", "pack-zip"))));
      }
    }
    return out;
  }

  private boolean platformEra(String mc, String text) {
    return "1.2.5".equals(era) ? "1.2.5".equals(mc)
        : (mc.equals("1.0") || mc.startsWith("b")) && BETA_173.matcher(text).find();
  }

  private List<PackBuild> solderBuilds(String solder, String slug, String title)
      throws Exception {
    List<PackBuild> out = new ArrayList<>();
    Map<?, ?> pack = JsonLite.asObject(JsonLite.parse(http.text(solder + "modpack/" + slug)));
    for (Object b : list(pack.get("builds"))) {
      String build = str(b);
      Map<?, ?> m = JsonLite.asObject(JsonLite.parse(http.text(solder + "modpack/" + slug + "/"
          + URLEncoder.encode(build, StandardCharsets.UTF_8) + "?include=mods")));
      if (!era.equals(str(m.get("minecraft")))) {
        continue;
      }
      List<ModRef> mods = new ArrayList<>();
      for (Object o : list(m.get("mods"))) {
        Map<?, ?> mod = JsonLite.asObject(o);
        String size = str(mod.get("filesize"));
        mods.add(new ModRef(str(mod.get("name")), str(mod.get("version")), str(mod.get("url")),
            str(mod.get("md5")).toLowerCase(Locale.ROOT),
            size.matches("\\d+") ? Long.parseLong(size) : -1, "", ""));
      }
      out.add(new PackBuild("technic", slug, build, title, era, str(m.get("forge")), mods));
    }
    return out;
  }

  private List<PackBuild> ftbLegacy() throws Exception {
    List<PackBuild> out = new ArrayList<>();
    for (String list : List.of("modpacks.xml", "thirdparty.xml")) {
      DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
      f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
      NodeList packs = f.newDocumentBuilder().parse(new ByteArrayInputStream(
          http.text(FTB + "/static/" + list).getBytes(StandardCharsets.UTF_8)))
          .getElementsByTagName("modpack");
      for (int i = 0; i < packs.getLength(); i++) {
        Element e = (Element) packs.item(i);
        if (!era.equals(e.getAttribute("mcVersion"))) {
          continue;
        }
        TreeSet<String> versions = new TreeSet<>(List.of(e.getAttribute("oldVersions")
            .split(";")));
        versions.add(e.getAttribute("repoVersion"));
        versions.remove("");
        for (String v : versions) {
          String url = FTB + "/modpacks/" + e.getAttribute("dir") + "/" + v.replace('.', '_')
              + "/" + e.getAttribute("url");
          serverPacks.put("ftb\t" + e.getAttribute("dir") + "\t" + v, e.getAttribute("serverPack")
              .isEmpty() ? "" : url.substring(0, url.lastIndexOf('/') + 1)
              + e.getAttribute("serverPack"));
          out.add(new PackBuild("ftb", e.getAttribute("dir"), v, e.getAttribute("name"), era,
              "", List.of(new ModRef(e.getAttribute("dir"), v, url, null, -1, "", "pack-zip"))));
        }
      }
    }
    return out;
  }

  private List<PackBuild> atLauncher() throws Exception {
    List<PackBuild> out = new ArrayList<>();
    Map<?, ?> all = JsonLite.asObject(JsonLite.parse(http.text(ATL_API + "/packs/full/all")));
    for (Object o : list(all.get("data"))) {
      Map<?, ?> pack = JsonLite.asObject(o);
      String safe = str(pack.get("safeName"));
      for (Object vo : list(pack.get("versions"))) {
        Map<?, ?> v = JsonLite.asObject(vo);
        if (!era.equals(str(v.get("minecraft")))) {
          continue;
        }
        if (!"public".equals(str(pack.get("type")))) {
          skipped.add("atlauncher\t" + safe + "\t" + str(v.get("version")) + "\tnot public");
          continue;
        }
        out.add(atlVersion(safe, str(pack.get("name")), str(v.get("version"))));
      }
    }
    return out;
  }

  private PackBuild atlVersion(String safe, String title, String version) throws Exception {
    Map<?, ?> cfg = JsonLite.asObject(JsonLite.parse(http.text(ATL_FILES + "/packs/" + safe
        + "/versions/" + URLEncoder.encode(version, StandardCharsets.UTF_8) + "/Configs.json")));
    List<ModRef> mods = new ArrayList<>();
    for (Object o : list(cfg.get("mods"))) {
      Map<?, ?> m = JsonLite.asObject(o);
      String download = str(m.get("download"));
      String url = str(m.get("url"));
      boolean client = !"false".equals(str(m.get("client")));
      boolean server = "true".equals(str(m.get("server")));
      String side = client && server ? "both" : server ? "server" : "client";
      String note = "true".equals(str(m.get("optional"))) ? "optional" : "";
      String size = str(m.get("filesize"));
      mods.add(new ModRef(str(m.get("name")), str(m.get("version")),
          "server".equals(download) ? ATL_FILES + "/" + url : url,
          str(m.get("md5")).toLowerCase(Locale.ROOT),
          size.matches("\\d+") ? Long.parseLong(size) : -1, side,
          "browser".equals(download) ? "manual-download" : note));
    }
    return new PackBuild("atlauncher", safe, version, title, era, "", mods);
  }

  static boolean versionAtMost(String version, String limit) {
    String[] a = version.split("\\.");
    String[] b = limit.split("\\.");
    for (int i = 0; i < Math.max(a.length, b.length); i++) {
      int x = i < a.length && a[i].matches("\\d+") ? Integer.parseInt(a[i]) : 0;
      int y = i < b.length ? Integer.parseInt(b[i]) : 0;
      if (x != y) {
        return x < y;
      }
    }
    return true;
  }

  private static String unquote(String s) {
    String t = s.trim();
    return t.length() >= 2 && (t.startsWith("'") && t.endsWith("'")
        || t.startsWith("\"") && t.endsWith("\"")) ? t.substring(1, t.length() - 1) : t;
  }

  static String str(Object o) {
    String s = o == null ? "" : o.toString().replace('\t', ' ').replace('\n', ' ').trim();
    return s.equals("null") ? "" : s;
  }

  static List<?> list(Object o) {
    return o instanceof List<?> l ? l : List.of();
  }
}
