import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/**
 * A knot variant that runs Babric-built mods on the Ornithe host through the Lazuli loader's
 * StationAPI bridge. PIN keys:
 * <ul>
 *   <li>{@code loader.bridge}: the bridge archive, on the class path; its launcher remaps the mods
 *   folder from the Babric intermediary to Calamus gen2 before Fabric reads it;</li>
 *   <li>{@code loader.bridge.mappings}: the Babric mappings archive, kept off the class path (Fabric
 *   would read it as the game's mappings);</li>
 *   <li>{@code loader.bridged.N=ID@SHA256}: the bytes the bridge must write for mod archive ID;</li>
 *   <li>{@code bridge.native}: the Babric variant whose frozen traces every case must equal once the
 *   trace's Calamus class names are read back as Babric names (and, for a version-3 script, its
 *   {@code script} line names the native script that differs only in loader and mod lines).</li>
 * </ul>
 */
final class ServerLockstepBridge {
  static final String MAIN = "lazuli.loader.stationapi.bridge.BridgeLaunch";
  static final String OUT = ".lazuli/bridge/mods";
  private static final Pattern CALAMUS = Pattern.compile("net([/.])minecraft\\1unmapped\\1(C_[0-9]+)");

  final String archive, mappings, nativeVariant;
  final Map<String, String> bridged = new TreeMap<>();

  private ServerLockstepBridge(Properties pin) {
    archive = pin.getProperty("loader.bridge").trim();
    mappings = value(pin, "loader.bridge.mappings");
    nativeVariant = value(pin, "bridge.native");
    for (int index = 1; pin.containsKey("loader.bridged." + index); index++) {
      String[] part = pin.getProperty("loader.bridged." + index).trim().split("@");
      require(part.length == 2 && part[1].matches("[0-9a-f]{64}"), "loader.bridged." + index + " is not id@sha256");
      bridged.put(part[0], part[1]);
    }
    require(!bridged.isEmpty(), "a bridge variant names no loader.bridged.N");
  }

  /** The variant's bridge, or null when the PIN names none. */
  static ServerLockstepBridge load(Properties pin) {
    return pin.getProperty("loader.bridge", "").isBlank() ? null : new ServerLockstepBridge(pin);
  }

  /** Policy lines for the archives the bridge writes (archive files by id), verified by the agent when used. */
  List<String> policy(Path world, Map<String, Path> files) {
    List<String> lines = new ArrayList<>();
    for (Map.Entry<String, String> entry : bridged.entrySet()) {
      Path file = files.get(entry.getKey());
      require(file != null, "loader.bridged.N names " + entry.getKey() + ", which the variant does not pin");
      lines.add("bridged " + entry.getKey() + " " + entry.getValue() + " "
          + world.resolve(OUT).resolve(file.getFileName()));
    }
    return lines;
  }

  /** JVM options and main class that put the bridge launcher in front of the host's main. */
  List<String> launch(Path world, Path babric, String hostMain) {
    return List.of("-Dlazuli.bridge.main=" + hostMain, "-Dlazuli.bridge.babric=" + babric,
        "-Dlazuli.bridge.mods=" + world.resolve("mods"), "-Dlazuli.bridge.out=" + world.resolve(OUT), MAIN);
  }

  /** Calamus to Babric class names, joined through the official names both archives carry. */
  static Map<String, String> calamusToBabric(Path calamus, Path babric) throws IOException {
    List<String[]> c = classes(calamus), b = classes(babric);
    Map<String, String> byClient = new HashMap<>(), byServer = new HashMap<>(), out = new HashMap<>();
    for (String[] row : b) {
      byClient.put(row[1], row[0]);
      byServer.put(row[2], row[0]);
    }
    for (String[] row : c) {
      String client = row[1].isEmpty() ? null : byClient.get(row[1]);
      String server = row[2].isEmpty() ? null : byServer.get(row[2]);
      require(client == null || server == null || client.equals(server), row[0] + " joins two Babric classes");
      String name = client != null ? client : server;
      require(name != null && out.put(row[0], name) == null, row[0] + " joins no single Babric class");
    }
    require(out.size() == b.size() && new java.util.HashSet<>(out.values()).size() == b.size(),
        "the Calamus and Babric classes do not pair one to one");
    return out;
  }

  /** The trace text with every Calamus class name read back as its Babric name. */
  static String babricNames(String trace, Map<String, String> names) {
    Matcher matcher = CALAMUS.matcher(trace);
    StringBuilder out = new StringBuilder();
    while (matcher.find()) {
      String babric = names.get("net/minecraft/unmapped/" + matcher.group(2));
      require(babric != null, "the trace names an unknown Calamus class " + matcher.group());
      matcher.appendReplacement(out, Matcher.quoteReplacement(babric.replace('/', matcher.group(1).charAt(0))));
    }
    return matcher.appendTail(out).toString();
  }

  /**
   * The SHA-256 of the bridged trace as the native variant would have written it. When the scripts
   * differ (a version-3 script names its loader and mod archives, and the trace echoes them), they must
   * differ only in those lines: the trace's {@code script} hash, archive lines and {@code end} count
   * are then replaced by the native script's.
   */
  static String nativeHash(Path trace, Path script, Path nativeScript, Map<String, String> names)
      throws IOException {
    String text = babricNames(Files.readString(trace, StandardCharsets.UTF_8), names);
    if (!Files.readAllLines(script).equals(Files.readAllLines(nativeScript))) {
      require(withoutArchives(script).equals(withoutArchives(nativeScript)),
          script + " differs from " + nativeScript + " beyond its loader and mod lines");
      List<String> lines = new ArrayList<>(List.of(text.split("\n", -1)));
      List<String> own = archives(script), theirs = archives(nativeScript);
      if (!echoes(lines, own)) { // the client trace echoes them sorted, the server trace in script order
        java.util.Collections.sort(own);
        java.util.Collections.sort(theirs);
      }
      require(echoes(lines, own), trace + " does not echo the loader and mod lines of " + script);
      int first = lines.indexOf(own.get(0));
      lines.subList(first, first + own.size()).clear();
      lines.addAll(first, theirs);
      require(lines.get(1).equals("script " + sha(script)), trace + " does not name its script");
      lines.set(1, "script " + sha(nativeScript));
      int end = lines.size() - 2; // the text ends with a newline, so the last element is empty
      require(lines.get(end).startsWith("end "), trace + " does not end with its line count");
      lines.set(end, "end " + (Integer.parseInt(lines.get(end).substring(4)) + theirs.size() - own.size()));
      text = String.join("\n", lines);
    }
    return HexDigest.hex(HexDigest.sha256().digest(text.getBytes(StandardCharsets.UTF_8)));
  }

  private static boolean echoes(List<String> lines, List<String> archives) {
    int first = lines.indexOf(archives.get(0));
    return first > 0 && first + archives.size() <= lines.size()
        && lines.subList(first, first + archives.size()).equals(archives);
  }

  private static String sha(Path file) throws IOException {
    return HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(file)));
  }

  private static List<String> archives(Path script) throws IOException {
    List<String> lines = new ArrayList<>(Files.readAllLines(script));
    lines.removeIf(line -> !line.startsWith("loader ") && !line.startsWith("mod "));
    require(!lines.isEmpty(), script + " names no loader or mod archive");
    return lines;
  }

  private static List<String> withoutArchives(Path script) throws IOException {
    List<String> lines = new ArrayList<>(Files.readAllLines(script));
    lines.removeIf(line -> line.startsWith("loader ") || line.startsWith("mod "));
    return lines;
  }

  /** {intermediary, clientOfficial, serverOfficial} of every class row of a Tiny v2 mappings archive. */
  private static List<String[]> classes(Path jar) throws IOException {
    String text;
    try (ZipFile zip = new ZipFile(jar.toFile())) {
      text = new String(zip.getInputStream(zip.getEntry("mappings/mappings.tiny")).readAllBytes(),
          StandardCharsets.UTF_8);
    }
    List<String> header = List.of(text.substring(0, text.indexOf('\n')).split("\t"));
    int i = header.indexOf("intermediary") - 3, c = header.indexOf("clientOfficial") - 3;
    int s = header.indexOf("serverOfficial") - 3;
    require(i >= 0 && c >= 0 && s >= 0, jar + " lacks the intermediary or official namespaces");
    List<String[]> rows = new ArrayList<>();
    for (String line : text.split("\n")) {
      String[] part = line.split("\t", -1);
      if (part[0].equals("c"))
        rows.add(new String[] {part[1 + i], part.length > 1 + c ? part[1 + c] : "", part.length > 1 + s
            ? part[1 + s] : ""});
    }
    return rows;
  }

  private static String value(Properties pin, String key) {
    String value = pin.getProperty(key, "").trim();
    require(!value.isEmpty(), "a bridge variant lacks " + key);
    return value;
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
