import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Executes Run and native differential protocol rows on the canonical TwinJava JVM. */
final class ProtocolTwinQualify {
  private static final Pattern TESTKIT_IMPORT = Pattern.compile(
      "^import\\s+worldline\\.testkit\\.([A-Za-z0-9_]+)\\s*;", Pattern.MULTILINE);
  private final Path root;

  ProtocolTwinQualify(Path root) {
    this.root = root;
  }

  static boolean supports(String runner) {
    return runner.equals("Run") || runner.equals("NativeInventoryRenderCycle");
  }

  Path prepare(List<String> ids, TwinJava twin, Path out, boolean compileOnly,
      Properties firstRunConfig) throws Exception {
    boolean hasRun = firstRunConfig != null;
    boolean hasNative = false;
    for (String id : ids) {
      Properties p = new Properties();
      DataDrivenSupport.load(root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(id)
              .resolve("smoke.properties"), p);
      if ("oracles/protocol/runners/NativeInventoryRenderCycle.java".equals(p.getProperty("runner.source")))
        hasNative = true;
    }
    if (!hasRun && !hasNative) return null;
    if (hasRun && !compileOnly) {
      DataDrivenSupport.capture(root, List.of("java", "toolchains/Bootstrap.java", "retromcp"));
      DataDrivenSupport.capture(root, List.of("java", "oracles/harness/RuntimeCheck.java", "--required"));
      ensureWorkspace(firstRunConfig);
    }
    if (!compileOnly && twin.major() < 21) {
      return TwinJava.compileMappedRelease8(
          root, "b1.7.3", out.resolve("mapped-r8/minecraft_server/bin"), false);
    }
    return null;
  }

  String check(ExternalConformance host, String id, String runner, Properties config, Path build,
      TwinJava twin, Path mappedBin, boolean compileOnly) throws Exception {
    if (runner.equals("NativeInventoryRenderCycle")) {
      NativeDifferentialCapture.qualify(root, id, config, build, twin, mappedBin, compileOnly,
          (dir, cmd, t) -> host.run(cmd, t, build, 1));
      return "";
    }
    Path workspace = localWorkspace(DataDrivenSupport.value(config, "workspace"));
    Path serverClasses = mappedBin != null ? mappedBin : workspace.resolve("minecraft_server/bin");
    Path serverJar = workspace.resolve("jars/minecraft_server.jar");
    Path contractClasses = resolveContractClasses(host, id, config, build, twin);
    if (compileOnly && (!Files.isRegularFile(serverClasses.resolve("net/minecraft/src/World.class"))
        || !Files.isRegularFile(serverJar))) {
      validateRunDescriptor(id, config);
      return "";
    }
    verifyWorkspaceInputs(workspace, config);
    verifySymbolMap(id, workspace.resolve("conf/mappings.tiny"));
    Path api = DataDrivenSupport.product(root, "api");
    Path trace = DataDrivenSupport.product(root, "trace");
    Path kernel = DataDrivenSupport.product(root, "kernel");
    Path classes = Files.createDirectories(build.resolve("classes"));
    host.javac(joinCp(serverClasses, api, trace, kernel, contractClasses), classes,
        DataDrivenSupport.javaFiles(root.resolve("oracles/protocol/scenarios").resolve(id)
                .resolve("src")));
    verifyControlPath(config, joinCp(classes, api, trace, kernel, contractClasses, serverClasses));
    Path oracle = Files.createDirectories(build.resolve("oracle-classes"));
    host.javac(joinCp(api, trace, contractClasses, serverJar), oracle,
        DataDrivenSupport.javaFiles(root.resolve("oracles/protocol/scenarios").resolve(id)
                .resolve("oracle-src")));
    if (compileOnly) return "";
    int timeout = host.timeout(config);
    String wlMain = DataDrivenSupport.value(config, "worldline.main");
    String orMain = DataDrivenSupport.value(config, "oracle.main");
    String wlCp = joinCp(classes, api, trace, kernel, contractClasses, serverClasses, serverJar);
    String orCp = joinCp(oracle, api, trace, contractClasses, serverJar);
    String[] first = runTwinScenario(host, twin, build, timeout, wlMain, wlCp);
    String[] second = runTwinScenario(host, twin, build, timeout, wlMain, wlCp);
    requireSame(first, second, "Worldline processes");
    String[] offFirst = runTwinScenario(host, twin, build, timeout, orMain, orCp);
    String[] offSecond = runTwinScenario(host, twin, build, timeout, orMain, orCp);
    requireSame(offFirst, offSecond, "official oracle processes");
    requireSame(first, offFirst, "Worldline and official oracle");
    String expected = DataDrivenSupport.value(config, "expected.signature");
    return expected.equals(first[1]) ? "" : "signature=" + first[1];
  }

  private void ensureWorkspace(Properties config) throws Exception {
    Path workspace = localWorkspace(DataDrivenSupport.value(config, "workspace"));
    if (isWorkspaceReady(workspace, config)) return;
    Path lockPath = Files.createDirectories(root.resolve(".worldline/cache"))
        .resolve("b173-workspace.lock");
    try (FileChannel ch = FileChannel.open(lockPath, StandardOpenOption.CREATE,
            StandardOpenOption.WRITE); FileLock lock = ch.lock()) {
      if (!lock.isValid()) throw new IllegalStateException("workspace lock invalid");
      if (isWorkspaceReady(workspace, config)) return;
      Files.createDirectories(workspace.resolve("jars"));
      Files.copy(root.resolve("local/toolchains/retromcp-java/build/libs/RetroMCP-CLI-all.jar"),
          workspace.resolve("RetroMCP-CLI.jar"), StandardCopyOption.REPLACE_EXISTING);
      Files.copy(root.resolve("local/artifacts/minecraft-b1.7.3-client.jar"),
          workspace.resolve("jars/minecraft.jar"), StandardCopyOption.REPLACE_EXISTING);
      Path version = workspace.resolve("conf/version.json");
      if (!Files.isRegularFile(version))
        DataDrivenSupport.capture(workspace, List.of("java", "-jar", "RetroMCP-CLI.jar",
            "setup", DataDrivenSupport.value(config, "version")));
      Path frozen = root.resolve("games/b1.7.3/artifacts/retromcp-b1.7.3-version.json");
      Files.copy(frozen, version, StandardCopyOption.REPLACE_EXISTING);
      verifyWorkspaceInputs(workspace, config);
      Path worldClass = workspace.resolve("minecraft_server/bin/net/minecraft/src/World.class");
      if (!Files.isRegularFile(worldClass))
        DataDrivenSupport.capture(workspace, List.of("java", "-jar", "RetroMCP-CLI.jar",
            "decompile", DataDrivenSupport.value(config, "side")));
      verifyWorkspaceInputs(workspace, config);
    }
  }

  private boolean isWorkspaceReady(Path workspace, Properties config) throws Exception {
    Path worldClass = workspace.resolve("minecraft_server/bin/net/minecraft/src/World.class");
    if (!Files.isRegularFile(worldClass)) return false;
    try {
      verifyWorkspaceInputs(workspace, config);
      return true;
    } catch (Exception ignored) {
      return false;
    }
  }

  private Path resolveContractClasses(ExternalConformance host, String id, Properties config,
      Path build, TwinJava twin) throws Exception {
    String module = config.getProperty("control.contract.module", "api").trim();
    if (twin.major() >= 21 || !"testkit".equals(module))
      return DataDrivenSupport.product(root, module);
    Path testkitDir = root.resolve("playtest/runner/src/main/java/worldline/testkit");
    Set<String> names = new LinkedHashSet<>();
    Path scenarioDir = root.resolve("oracles/protocol/scenarios").resolve(id);
    for (String folder : List.of("src", "oracle-src")) {
      for (String file : DataDrivenSupport.javaFiles(scenarioDir.resolve(folder))) {
        Matcher m = TESTKIT_IMPORT.matcher(Files.readString(Path.of(file), StandardCharsets.UTF_8));
        while (m.find()) names.add(m.group(1));
      }
    }
    List<String> allSiblings = DataDrivenSupport.javaFiles(testkitDir);
    Set<String> added = new LinkedHashSet<>();
    while (added.addAll(names)) {
      for (String name : List.copyOf(added)) {
        String text = Files.readString(testkitDir.resolve(name + ".java"), StandardCharsets.UTF_8);
        for (String sib : allSiblings) {
          String base = Path.of(sib).getFileName().toString().replaceFirst("\\.java$", "");
          if (Pattern.compile("\\b" + Pattern.quote(base) + "\\b").matcher(text).find()) names.add(base);
        }
      }
    }
    List<String> sources = new ArrayList<>();
    for (String name : added) {
      Path src = testkitDir.resolve(name + ".java");
      if (!Files.isRegularFile(src)) throw new IllegalStateException("missing testkit src: " + src);
      sources.add(src.toString());
    }
    Path outDir = Files.createDirectories(build.resolve("contract-classes"));
    host.javac(DataDrivenSupport.product(root, "api").toString(), outDir, sources);
    return outDir;
  }

  private void validateRunDescriptor(String id, Properties config) throws IOException {
    for (String k : List.of("worldline.main", "oracle.main", "control.driver", "control.backend"))
      DataDrivenSupport.value(config, k);
    Path smokeDir = root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(id);
    Path scenarioDir = root.resolve("oracles/protocol/scenarios").resolve(id);
    if (!Files.isRegularFile(smokeDir.resolve("symbols.map"))
        || DataDrivenSupport.javaFiles(scenarioDir.resolve("src")).isEmpty()
        || DataDrivenSupport.javaFiles(scenarioDir.resolve("oracle-src")).isEmpty())
      throw new IllegalStateException("incomplete Run smoke layout: " + id);
  }

  private String[] runTwinScenario(ExternalConformance host, TwinJava twin, Path build,
      int timeout, String mainClass, String cp) throws Exception {
    List<String> cmd = new ArrayList<>();
    cmd.add(twin.executable());
    cmd.addAll(JvmThroughput.flags());
    cmd.addAll(List.of("-Djava.awt.headless=true", "-classpath", cp, mainClass));
    String output = host.run(cmd, timeout, build, 1);
    return new String[] {DataDrivenSupport.line(output, "WORLDLINE_SMOKE_TRACE="),
        DataDrivenSupport.line(output, "WORLDLINE_SMOKE_SIGNATURE=")};
  }

  private void verifyControlPath(Properties config, String cp) throws Exception {
    String driver = DataDrivenSupport.capture(root, List.of(
        "javap", "-classpath", cp, "-c", "-p", DataDrivenSupport.value(config, "control.driver")));
    String backend = DataDrivenSupport.capture(root, List.of(
        "javap", "-classpath", cp, "-c", "-p", DataDrivenSupport.value(config, "control.backend")));
    boolean checkWorld = Boolean.parseBoolean(config.getProperty("control.world-tick", "true"));
    boolean checkEntity = Boolean.parseBoolean(DataDrivenSupport.value(config, "control.entity-tick"));
    if (!driver.contains("InterfaceMethod worldline/api/MinecraftRuntime.tick:()V")
        || (checkWorld && !backend.contains("Method net/minecraft/src/World.tick:()V"))
        || (checkEntity && !backend.contains("Method net/minecraft/src/World.updateEntities:()V")))
      throw new IllegalStateException("compiled smoke breaks runtime -> backend -> World.tick");
  }

  private void verifyWorkspaceInputs(Path workspace, Properties config) throws Exception {
    checkSha256(workspace.resolve("jars/minecraft_server.jar"),
        DataDrivenSupport.value(config, "server.jar.sha256"));
    checkSha256(workspace.resolve("conf/version.json"),
        DataDrivenSupport.value(config, "version.json.sha256"));
    checkSha256(workspace.resolve("conf/mappings.tiny"),
        DataDrivenSupport.value(config, "mappings.tiny.sha256"));
    checkSha256(workspace.resolve("conf/exceptions.exc"),
        DataDrivenSupport.value(config, "exceptions.exc.sha256"));
    Properties client = new Properties();
    DataDrivenSupport.load(root.resolve("games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties"), client);
    checkSha256(workspace.resolve("jars/minecraft.jar"),
        DataDrivenSupport.value(client, "expected.sha256"));
  }

  private void verifySymbolMap(String id, Path mappingsPath) throws IOException {
    List<String> mappings = Files.readAllLines(mappingsPath, StandardCharsets.UTF_8);
    List<String> symbols = Files.readAllLines(
        root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(id).resolve("symbols.map"),
                StandardCharsets.UTF_8);
    for (String row : symbols) {
      if (row.isEmpty() || row.startsWith("#")) continue;
      String[] cols = row.split("\\t", -1);
      if (cols.length != 6) throw new IllegalStateException("invalid symbols.map row: " + row);
      String classRow = "c\t" + cols[0] + "\t";
      int start = -1;
      for (int i = 0; i < mappings.size(); i++)
        if (mappings.get(i).startsWith(classRow)) { start = i; break; }
      if (start < 0) throw new IllegalStateException("mapped owner absent: " + cols[0]);
      int end = start + 1;
      while (end < mappings.size() && !mappings.get(end).startsWith("c\t")) end++;
      String exp = cols[1].equals("c") ? "c\t" + cols[3] + "\t" + cols[4] + "\t" + cols[5]
          : "\t" + cols[1] + "\t" + cols[2] + "\t" + cols[3] + "\t" + cols[4] + "\t" + cols[5];
      if (!mappings.subList(start, end).contains(exp))
        throw new IllegalStateException("mapped symbol absent in " + cols[0] + ": " + exp);
    }
  }

  private Path localWorkspace(String relative) {
    Path local = root.resolve("local").normalize();
    Path path = root.resolve(relative).normalize();
    if (!path.startsWith(local) || path.equals(local))
      throw new IllegalStateException("workspace escapes local/: " + relative);
    return path;
  }

  private static void checkSha256(Path path, String expected) throws Exception {
    if (!Files.isRegularFile(path)) throw new IllegalStateException("missing input: " + path);
    String actual = SmokeSupport.digest(path, "SHA-256");
    if (!actual.equals(expected))
      throw new IllegalStateException("frozen input drift " + path + ": " + actual);
  }

  private static void requireSame(String[] left, String[] right, String label) {
    if (!Arrays.equals(left, right))
      throw new IllegalStateException(label + " produced different canonical traces");
  }

  private static String joinCp(Path... paths) {
    String sep = System.getProperty("path.separator");
    StringBuilder sb = new StringBuilder();
    for (Path p : paths) {
      if (sb.length() > 0) sb.append(sep);
      sb.append(p);
    }
    return sb.toString();
  }
}
