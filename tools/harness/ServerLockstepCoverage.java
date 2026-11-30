import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Optional JaCoCo coverage of the official server JAR during a lockstep run
 * ({@code WORLDLINE_LOCKSTEP_COVERAGE=1}). The first official process runs with the JaCoCo agent
 * from {@code local/jacoco/} (never committed) and dumps every game class exactly as the lockstep
 * class loader defined it, so execution data matches the rewritten bytes; classes the run never
 * loaded are added from the JAR so totals cover all of it. The report lists each official method
 * that ran, translated to mapped names through RetroMCP conf/mappings.tiny.
 */
final class ServerLockstepCoverage {
  private static final String VERSION = "0.8.12";
  private static final Pattern DESCRIPTOR_CLASS = Pattern.compile("L([^;]+);");

  private ServerLockstepCoverage() {
  }

  static boolean enabled() {
    return "1".equals(System.getenv("WORLDLINE_LOCKSTEP_COVERAGE"));
  }

  static Path agentJar(Path root) {
    return jar(root, "org.jacoco.agent-" + VERSION + "-runtime.jar");
  }

  static List<String> agentOptions(Path root, Path out, String name) throws IOException {
    Path agent = agentJar(root);
    Path directory = out.resolve("coverage");
    if (Files.exists(directory.resolve(name + "-classes")))
      SafeTreeDelete.delete(directory.resolve(name + "-classes"));
    String options = "=destfile=" + directory.resolve(name + ".exec")
        + ",append=false,inclnolocationclasses=true,excludes=Lockstep*:Official*:Mapped*:HexDigest*";
    return List.of("-javaagent:" + agent + options, "-Dlockstep.dump=" + directory.resolve(name + "-classes"));
  }

  static void report(Path root, Path out, String name, Path officialJar) throws Exception {
    Path directory = out.resolve("coverage");
    Path classfiles = reportClasses(directory, name + "-report-classes", List.of(name), officialJar);
    Path xml = directory.resolve(name + ".xml");
    ProcessCapture.require(root, List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx1g",
        "-jar", jar(root, "org.jacoco.cli-" + VERSION + "-nodeps.jar").toString(), "report",
        directory.resolve(name + ".exec").toString(), "--classfiles", classfiles.toString(),
        "--xml", xml.toString(), "--html", directory.resolve(name + "-html").toString()), 300);
    Map<String, String[]> names = mappings(root.resolve("local/workspaces/b1.7.3/conf/mappings.tiny"));
    var factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    Element report = factory.newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
    StringBuilder rows = new StringBuilder("method\tofficial\tinstructions\tbranches\n");
    int ran = 0, total = 0;
    NodeList classes = report.getElementsByTagName("class");
    for (int c = 0; c < classes.getLength(); c++) {
      Element type = (Element) classes.item(c);
      String owner = type.getAttribute("name");
      NodeList methods = type.getElementsByTagName("method");
      for (int m = 0; m < methods.getLength(); m++) {
        Element method = (Element) methods.item(m);
        total++;
        int[] instructions = counter(method, "INSTRUCTION"), branches = counter(method, "BRANCH");
        if (instructions[1] == 0)
          continue;
        ran++;
        String key = owner + "." + method.getAttribute("name") + method.getAttribute("desc");
        String[] mapped = names.getOrDefault(key, new String[] {
            names.getOrDefault(owner, new String[] {owner})[0], method.getAttribute("name")});
        rows.append(mapped[0]).append('.').append(mapped[1]).append('\t').append(key).append('\t')
            .append(instructions[1]).append('/').append(instructions[0] + instructions[1]).append('\t')
            .append(branches[1]).append('/').append(branches[0] + branches[1]).append('\n');
      }
    }
    Path tsv = directory.resolve(name + "-methods.tsv");
    Files.writeString(tsv, rows.toString(), StandardCharsets.UTF_8);
    int[] instructions = counter(report, "INSTRUCTION"), branches = counter(report, "BRANCH");
    int[] simulation = subsystemBranches(report, names).get("simulation");
    System.out.println("  coverage " + name + ": " + ran + "/" + total + " methods ran, instructions "
        + instructions[1] + "/" + (instructions[0] + instructions[1]) + ", branches " + branches[1] + "/"
        + (branches[0] + branches[1]) + ", simulation branches " + simulation[1] + "/"
        + (simulation[0] + simulation[1]) + " (" + percent(simulation) + "); " + root.relativize(tsv));
  }

  /**
   * Merges the execution data of every named run and reports it against the union of their
   * dumped classes: overall and per-subsystem method and branch coverage, the largest uncovered
   * simulation classes, and a per-class TSV (class, official, subsystem, methods, branches,
   * instructions as covered/total) written to {@code tsv}.
   */
  static void aggregate(Path root, Path out, List<String> runs, Path officialJar, Path tsv) throws Exception {
    Path directory = out.resolve("coverage");
    Path classes = reportClasses(directory, "aggregate-classes", runs, officialJar);
    Path merged = directory.resolve("aggregate.exec");
    Files.deleteIfExists(merged);
    List<String> merge = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "-Xmx1g", "-jar", jar(root, "org.jacoco.cli-" + VERSION + "-nodeps.jar").toString(), "merge"));
    runs.forEach(run -> merge.add(directory.resolve(run + ".exec").toString()));
    merge.addAll(List.of("--destfile", merged.toString()));
    ProcessCapture.require(root, merge, 300);
    Path xml = directory.resolve("aggregate.xml");
    ProcessCapture.require(root, List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx1g",
        "-jar", jar(root, "org.jacoco.cli-" + VERSION + "-nodeps.jar").toString(), "report",
        directory.resolve("aggregate.exec").toString(), "--classfiles", classes.toString(),
        "--xml", xml.toString(), "--html", directory.resolve("aggregate-html").toString()), 300);
    Map<String, String[]> names = mappings(root.resolve("local/workspaces/b1.7.3/conf/mappings.tiny"));
    var factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    Element report = factory.newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
    List<String[]> rows = new ArrayList<>();
    NodeList types = report.getElementsByTagName("class");
    for (int c = 0; c < types.getLength(); c++) {
      Element type = (Element) types.item(c);
      String official = type.getAttribute("name");
      String mapped = names.getOrDefault(official, new String[] {official})[0];
      int[] methods = counter(type, "METHOD"), branches = counter(type, "BRANCH"),
          instructions = counter(type, "INSTRUCTION");
      rows.add(new String[] {mapped, official, subsystem(mapped), methods[1] + "/" + (methods[0] + methods[1]),
          branches[1] + "/" + (branches[0] + branches[1]),
          instructions[1] + "/" + (instructions[0] + instructions[1]), Integer.toString(branches[0])});
    }
    rows.sort((left, right) -> left[0].compareTo(right[0]));
    StringBuilder text = new StringBuilder(
        "# Aggregate JaCoCo coverage of the official server JAR over every lockstep evidence script.\n"
            + "# Regenerate: WORLDLINE_LOCKSTEP_COVERAGE=1 java tools/harness/Gate.java --server-lockstep verify\n"
            + "class\tofficial\tsubsystem\tmethods\tbranches\tinstructions\n");
    for (String[] row : rows)
      text.append(String.join("\t", java.util.Arrays.copyOf(row, 6))).append('\n');
    Files.writeString(tsv, text.toString(), StandardCharsets.UTF_8);
    int[] methods = counter(report, "METHOD"), branches = counter(report, "BRANCH");
    System.out.println("  coverage aggregate of " + runs.size() + " runs: methods " + methods[1] + "/"
        + (methods[0] + methods[1]) + ", branches " + branches[1] + "/" + (branches[0] + branches[1]) + " ("
        + percent(branches) + "); " + root.relativize(tsv));
    Map<String, int[]> groups = subsystemBranches(report, names);
    for (Map.Entry<String, int[]> group : groups.entrySet())
      System.out.println("    " + group.getKey() + ": branches " + group.getValue()[1] + "/"
          + (group.getValue()[0] + group.getValue()[1]) + " (" + percent(group.getValue()) + "), methods "
          + group.getValue()[3] + "/" + (group.getValue()[2] + group.getValue()[3]));
    rows.removeIf(row -> !SIMULATION.contains(row[2]));
    rows.sort((left, right) -> Integer.compare(Integer.parseInt(right[6]), Integer.parseInt(left[6])));
    StringBuilder top = new StringBuilder("    largest uncovered simulation classes (missed branches):");
    for (String[] row : rows.subList(0, Math.min(15, rows.size())))
      top.append(' ').append(row[0]).append('=').append(row[6]);
    System.out.println(top);
  }

  /** Subsystems whose branches the coverage ratchet targets. */
  static final List<String> SIMULATION = List.of("world", "block", "entity", "chunk", "spawner");

  /**
   * Subsystem of a mapped server class. "excluded" is network I/O, protocol packets, console,
   * GUI, threads, startup and save-file formats: code the oracle never reaches by design.
   */
  static String subsystem(String name) {
    // never instantiated by a dedicated server: WorldServer overrides World.getChunkProvider, and
    // only dimensions 0 and -1 exist (WorldProviderSky is dimension 1)
    if (List.of("ChunkProvider", "ChunkProviderSky", "WorldProviderSky").contains(name))
      return "excluded";
    if (name.startsWith("Packet") || name.startsWith("Network") || name.startsWith("Thread")
        || name.startsWith("Gui") || name.startsWith("ServerGui") || name.startsWith("Console")
        || name.startsWith("NBT") || name.startsWith("Region") || name.startsWith("Save")
        || List.of("NetHandler", "NetLoginHandler", "NetworkManager", "MinecraftServer", "ServerGUI",
            "ServerCommand", "ICommandListener", "PropertyManager", "ConvertProgressUpdater", "PlayerListBox",
            "ServerWindowAdapter", "IUpdatePlayerListBox", "CompressedStreamTools", "ChunkLoader",
            "McRegionChunkLoader", "PlayerNBTManager", "IPlayerFileData", "ISaveHandler", "ISaveFormat",
            "IChunkLoader", "ChunkFile", "ChunkFilePattern", "ChunkFolderPattern", "ChunkFileComparator",
            "MapStorage", "WorldSavedData", "ChatAllowedCharacters", "StatCollector", "StringTranslate",
            "StatList", "StatBase", "StatBasic", "StatCrafting", "StatBlock", "StatItem", "Achievement",
            "AchievementList", "IStatType", "StatTypeSimple", "StatTypeTime", "StatTypeDistance")
            .contains(name)
        || name.startsWith("MinecraftServer") || name.startsWith("ServerConfigurationManager$")
        || name.startsWith("Stat") || name.startsWith("Achievement"))
      return "excluded";
    if (name.startsWith("SpawnerAnimals") || name.equals("SpawnListEntry"))
      return "spawner";
    if (name.startsWith("ChunkProvider") || name.equals("Chunk") || name.equals("EmptyChunk")
        || name.equals("NibbleArray") || name.equals("IChunkProvider") || name.startsWith("MapGen")
        || name.startsWith("WorldGen") || name.startsWith("Noise") || name.startsWith("BiomeGen")
        || name.startsWith("WorldChunkManager") || name.equals("ChunkCoordIntPair") || name.equals("ChunkPosition"))
      return "chunk";
    if (name.startsWith("Entity") && !name.startsWith("EntityTracker") || name.startsWith("Path")
        || name.equals("Pathfinder") || name.equals("MCHash") || name.equals("MCHashEntry"))
      return "entity";
    if (name.startsWith("Block") || name.equals("Material") || name.startsWith("Material")
        || name.equals("StepSound") || name.startsWith("StepSound") || name.equals("RedstoneUpdateInfo"))
      return "block";
    if (name.startsWith("World") || name.equals("NextTickListEntry") || name.equals("Explosion")
        || name.equals("MetadataChunkBlock") || name.equals("ChunkCache") || name.equals("Teleporter")
        || name.startsWith("EnumSkyBlock") || name.equals("IBlockAccess") || name.equals("IWorldAccess"))
      return "world";
    if (name.startsWith("Item") || name.startsWith("Container") || name.startsWith("Slot")
        || name.startsWith("Inventory") || name.startsWith("Crafting") || name.startsWith("Recipe")
        || name.endsWith("Recipes") || name.startsWith("ShapedRecipes") || name.startsWith("ShapelessRecipes")
        || name.startsWith("TileEntity") || name.equals("IInventory") || name.equals("IRecipe")
        || name.startsWith("MapData") || name.startsWith("MapInfo") || name.startsWith("MapCoord"))
      return "items";
    if (name.startsWith("EntityTracker") || name.startsWith("PlayerManager") || name.startsWith("PlayerInstance")
        || name.startsWith("ServerConfigurationManager") || name.startsWith("NetServerHandler")
        || name.equals("ItemInWorldManager") || name.equals("WorldManager"))
      return "server";
    return "other";
  }

  /** {missed, covered} branches and {missed, covered} methods per subsystem, plus "simulation". */
  private static Map<String, int[]> subsystemBranches(Element report, Map<String, String[]> names) {
    Map<String, int[]> groups = new java.util.TreeMap<>();
    NodeList types = report.getElementsByTagName("class");
    for (int c = 0; c < types.getLength(); c++) {
      Element type = (Element) types.item(c);
      String group = subsystem(names.getOrDefault(type.getAttribute("name"),
          new String[] {type.getAttribute("name")})[0]);
      int[] branches = counter(type, "BRANCH"), methods = counter(type, "METHOD");
      for (String key : SIMULATION.contains(group) ? List.of(group, "simulation") : List.of(group)) {
        int[] sum = groups.computeIfAbsent(key, k -> new int[4]);
        sum[0] += branches[0];
        sum[1] += branches[1];
        sum[2] += methods[0];
        sum[3] += methods[1];
      }
    }
    groups.computeIfAbsent("simulation", k -> new int[4]);
    return groups;
  }

  private static String percent(int[] counts) {
    int total = counts[0] + counts[1];
    return total == 0 ? "-" : String.format(java.util.Locale.ROOT, "%.1f%%", 100.0 * counts[1] / total);
  }

  /**
   * Builds a class directory for a report: the classes every run dumped exactly as the lockstep
   * loader defined them (rewritten bytes match their execution data), then every other JAR class.
   */
  private static Path reportClasses(Path directory, String target, List<String> runs, Path officialJar)
      throws IOException {
    Path classes = directory.resolve(target);
    if (Files.exists(classes))
      SafeTreeDelete.delete(classes);
    Files.createDirectories(classes);
    for (String run : runs) {
      Path dump = directory.resolve(run + "-classes");
      try (var files = Files.walk(dump)) {
        for (Path file : files.filter(Files::isRegularFile).toList()) {
          Path copy = classes.resolve(dump.relativize(file).toString());
          Files.createDirectories(copy.getParent());
          Files.copy(file, copy, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
      }
    }
    addUnloaded(officialJar, classes);
    return classes;
  }

  /** Adds every official class the run never loaded, so totals cover the whole JAR. */
  private static void addUnloaded(Path jar, Path classes) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        Path target = classes.resolve(entry.getName()).normalize();
        if (entry.getName().endsWith(".class") && target.startsWith(classes) && !Files.exists(target)) {
          Files.createDirectories(target.getParent());
          Files.write(target, zip.readAllBytes());
        }
      }
    }
  }

  /** {missed, covered} of the direct counter child of {@code element}. */
  private static int[] counter(Element element, String type) {
    NodeList children = element.getChildNodes();
    for (int index = 0; index < children.getLength(); index++)
      if (children.item(index) instanceof Element child && child.getTagName().equals("counter")
          && child.getAttribute("type").equals(type))
        return new int[] {Integer.parseInt(child.getAttribute("missed")),
            Integer.parseInt(child.getAttribute("covered"))};
    return new int[] {0, 0};
  }

  /**
   * Official {@code owner.name(desc)} to mapped {class, method}, and official class to mapped
   * {class}, from RetroMCP tiny v2 (namespaces named, client, server).
   */
  private static Map<String, String[]> mappings(Path tiny) throws IOException {
    Map<String, String> classes = new HashMap<>();
    List<String[]> methods = new ArrayList<>();
    String current = null;
    for (String line : Files.readAllLines(tiny, StandardCharsets.UTF_8)) {
      String[] column = line.split("\t", -1);
      if (column[0].equals("c") && column.length > 3) {
        current = column[1];
        if (!column[3].isEmpty())
          classes.put(current, column[3]);
      } else if (current != null && column.length > 5 && column[1].equals("m") && !column[5].isEmpty()) {
        methods.add(new String[] {current, column[2], column[3], column[5]});
      }
    }
    Map<String, String[]> result = new HashMap<>();
    classes.forEach((named, official) ->
        result.put(official, new String[] {named.substring(named.lastIndexOf('/') + 1)}));
    for (String[] method : methods) {
      String owner = classes.get(method[0]);
      if (owner == null)
        continue;
      Matcher matcher = DESCRIPTOR_CLASS.matcher(method[1]);
      StringBuilder descriptor = new StringBuilder();
      while (matcher.find())
        matcher.appendReplacement(descriptor,
            Matcher.quoteReplacement("L" + classes.getOrDefault(matcher.group(1), matcher.group(1)) + ";"));
      matcher.appendTail(descriptor);
      String simple = method[0].substring(method[0].lastIndexOf('/') + 1);
      result.put(owner + "." + method[3] + descriptor, new String[] {simple, method[2]});
    }
    return result;
  }

  private static Path jar(Path root, String name) {
    Path jar = root.resolve("local/jacoco").resolve(name);
    if (!Files.isRegularFile(jar))
      throw new IllegalStateException("coverage needs " + root.relativize(jar)
          + " (Maven Central org.jacoco " + VERSION + "; keep it under local/)");
    return jar;
  }
}
