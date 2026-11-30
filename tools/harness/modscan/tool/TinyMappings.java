import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Loads RetroMCP Tiny v2 mappings ({@code named}, {@code client}, {@code server}) and optional
 * Beta 1.7.3 Calamus + Nostalgia/Feather Tiny v2 JARs for cross-era symbol resolution.
 */
final class TinyMappings {
  final Map<String, String> clientToNamed = new HashMap<>();
  final Map<String, String> serverToNamed = new HashMap<>();
  final Map<String, String> namedToClient = new HashMap<>();
  final Map<String, String> namedToServer = new HashMap<>();
  final Map<String, String> clientFieldToNamed = new HashMap<>();
  final Map<String, String> clientMethodToNamed = new HashMap<>();
  final Map<String, String> serverFieldToNamed = new HashMap<>();
  final Map<String, String> serverMethodToNamed = new HashMap<>();
  final Map<String, Set<String>> extraClientFieldNames = new HashMap<>();
  final Map<String, Set<String>> extraClientMethodNames = new HashMap<>();
  final Map<String, Set<String>> extraServerFieldNames = new HashMap<>();
  final Map<String, Set<String>> extraServerMethodNames = new HashMap<>();

  private TinyMappings() {
  }

  static TinyMappings loadRetroMcp(Path tinyFile) throws IOException {
    TinyMappings map = new TinyMappings();
    List<String> lines = Files.readAllLines(tinyFile, StandardCharsets.UTF_8);
    if (lines.isEmpty() || !lines.get(0).startsWith("tiny\t2\t")) {
      throw new IllegalArgumentException("not a Tiny v2 mapping file: " + tinyFile);
    }
    for (int i = 1; i < lines.size(); i++) {
      String[] parts = lines.get(i).split("\t", -1);
      if ("c".equals(parts[0]) && parts.length >= 2) {
        String named = parts[1];
        String cli = parts.length > 2 ? parts[2] : "";
        String srv = parts.length > 3 ? parts[3] : "";
        if (!cli.isEmpty()) {
          map.clientToNamed.put(cli, named);
          map.namedToClient.put(named, cli);
        }
        if (!srv.isEmpty()) {
          map.serverToNamed.put(srv, named);
          map.namedToServer.put(named, srv);
        }
      }
    }
    String curCli = "";
    String curSrv = "";
    for (int i = 1; i < lines.size(); i++) {
      String[] parts = lines.get(i).split("\t", -1);
      if ("c".equals(parts[0])) {
        curCli = parts.length > 2 ? parts[2] : "";
        curSrv = parts.length > 3 ? parts[3] : "";
      } else if (parts[0].isEmpty() && parts.length >= 4) {
        String kind = parts[1];
        if (!"f".equals(kind) && !"m".equals(kind)) continue;
        String namedDesc = parts[2];
        String namedName = parts[3];
        String cliName = parts.length > 4 ? parts[4] : "";
        String srvName = parts.length > 5 ? parts[5] : "";
        if (!curCli.isEmpty() && !cliName.isEmpty()) {
          String key = curCli + "#" + cliName + ":" + remapDescriptor(namedDesc, map.namedToClient);
          if ("f".equals(kind)) map.clientFieldToNamed.put(key, namedName);
          else map.clientMethodToNamed.put(key, namedName);
        }
        if (!curSrv.isEmpty() && !srvName.isEmpty()) {
          String key = curSrv + "#" + srvName + ":" + remapDescriptor(namedDesc, map.namedToServer);
          if ("f".equals(kind)) map.serverFieldToNamed.put(key, namedName);
          else map.serverMethodToNamed.put(key, namedName);
        }
      }
    }
    return map;
  }

  /** Augments Beta 1.7.3 obfuscated members with Nostalgia and Feather names via Calamus. */
  void attachB173AltMappings(Path mappingsDir) throws IOException {
    if (mappingsDir == null || !Files.isDirectory(mappingsDir)) return;
    Path calamus = mappingsDir.resolve("calamus-intermediary-gen2-b1.7.3-v2.jar");
    if (!Files.isRegularFile(calamus)) return;
    List<String> calLines = readTinyFromJar(calamus);
    if (calLines.isEmpty()) return;

    Map<String, String> interToCli = new HashMap<>();
    Map<String, String> interToSrv = new HashMap<>();
    for (int i = 1; i < calLines.size(); i++) {
      String[] p = calLines.get(i).split("\t", -1);
      if ("c".equals(p[0]) && p.length >= 3) {
        if (!p[2].isEmpty()) interToCli.put(p[1], p[2]);
        if (p.length > 3 && !p[3].isEmpty()) interToSrv.put(p[1], p[3]);
      }
    }

    Map<String, Set<String>> interMemNames = new HashMap<>();
    for (String jarName : List.of(
        "nostalgia-b1.7.3-build.60-v2.jar",
        "feather-gen2-b1.7.3-build.1-v2.jar")) {
      Path jar = mappingsDir.resolve(jarName);
      if (!Files.isRegularFile(jar)) continue;
      loadIntermediaryNames(readTinyFromJar(jar), interMemNames);
    }
    if (interMemNames.isEmpty()) return;

    String curInter = "";
    String curCli = "";
    String curSrv = "";
    for (int i = 1; i < calLines.size(); i++) {
      String[] p = calLines.get(i).split("\t", -1);
      if ("c".equals(p[0])) {
        curInter = p[1];
        curCli = p.length > 2 ? p[2] : "";
        curSrv = p.length > 3 ? p[3] : "";
      } else if (p[0].isEmpty() && p.length >= 5) {
        String kind = p[1];
        if (!"f".equals(kind) && !"m".equals(kind)) continue;
        Set<String> names = interMemNames.get(curInter + "|" + kind + "|" + p[3]);
        if (names == null || names.isEmpty()) continue;
        String cliName = p[4];
        String srvName = p.length > 5 ? p[5] : "";
        if (!curCli.isEmpty() && !cliName.isEmpty()) {
          String key = curCli + "#" + cliName + ":" + remapDescriptor(p[2], interToCli);
          Map<String, Set<String>> dst = "f".equals(kind)
              ? extraClientFieldNames : extraClientMethodNames;
          dst.computeIfAbsent(key, k -> new TreeSet<>()).addAll(names);
        }
        if (!curSrv.isEmpty() && !srvName.isEmpty()) {
          String key = curSrv + "#" + srvName + ":" + remapDescriptor(p[2], interToSrv);
          Map<String, Set<String>> dst = "f".equals(kind)
              ? extraServerFieldNames : extraServerMethodNames;
          dst.computeIfAbsent(key, k -> new TreeSet<>()).addAll(names);
        }
      }
    }
  }

  private static void loadIntermediaryNames(
      List<String> lines, Map<String, Set<String>> out) {
    String curInter = "";
    for (int i = 1; i < lines.size(); i++) {
      String[] p = lines.get(i).split("\t", -1);
      if ("c".equals(p[0]) && p.length >= 2) {
        curInter = p[1];
      } else if (p[0].isEmpty() && p.length >= 5
          && ("f".equals(p[1]) || "m".equals(p[1])) && !p[4].isEmpty()) {
        out.computeIfAbsent(curInter + "|" + p[1] + "|" + p[3], k -> new TreeSet<>()).add(p[4]);
      }
    }
  }

  private static List<String> readTinyFromJar(Path jar) throws IOException {
    try (ZipFile zip = new ZipFile(jar.toFile(), StandardCharsets.UTF_8)) {
      ZipEntry entry = zip.getEntry("mappings/mappings.tiny");
      if (entry == null) return List.of();
      String text = new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8);
      return text.lines().toList();
    }
  }

  static String remapDescriptor(String desc, Map<String, String> classMap) {
    if (desc == null || desc.indexOf('L') < 0) return desc;
    StringBuilder out = new StringBuilder(desc.length() + 16);
    for (int i = 0; i < desc.length(); i++) {
      char ch = desc.charAt(i);
      if (ch == 'L') {
        int semi = desc.indexOf(';', i);
        if (semi < 0) {
          out.append(desc.substring(i));
          break;
        }
        String internal = desc.substring(i + 1, semi);
        out.append('L').append(classMap.getOrDefault(internal, internal)).append(';');
        i = semi;
      } else {
        out.append(ch);
      }
    }
    return out.toString();
  }
}
