import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * Compiles all cross-JDK harness twin, driver, launcher, and shared units at {@code --release 8}
 * so JDK 9+ syntax or APIs never regress Java 8 twin execution. Game-classpath units always run a
 * {@code --release 8} AST parse check (CI-safe without {@code local/}) plus full
 * {@code --release 8} compilation whenever their local Minecraft JAR/classes are present.
 */
final class HarnessRelease8Check {
  private static final List<String> HOST_ONLY_PREFIXES = List.of(
      "gate/pins/", "gate/crosscheck/", "census/subsystems/", "census/unreachable/",
      "gate/docvalues/", "census/mod-surface/modscan/", "census/lint-export/", "oracles/protocol/audit/",
      "loaders/stationapi/headless/", "oracles/server-simulation/remap/", "oracles/rendering/runner/",
      "oracles/client-simulation/runner/", "oracles/worldgen/runner/",
      "oracles/saves/inspector/", "oracles/wire/proxy/",
      "census/functional/recorder/runner/", "games/1.2.5/adapters/boot/runner/", "oracles/realtime/",
      "oracles/server-simulation/projection/", "oracles/harness/jdkcause/");

  private static final Set<String> HOST_ONLY_FILES = Set.of(
      "oracles/rendering/RenderOracle.java", "oracles/rendering/launcher/RenderRewriter.java",
      "oracles/rendering/launcher/RenderAblation.java", "oracles/rendering/launcher/RenderAblationSky.java",
      "oracles/rendering/launcher/RenderAblationVulkan.java", "oracles/client-simulation/ClientLockstep.java",
      "oracles/client-simulation/launcher/ClientstepLauncher.java",
      "oracles/client-simulation/launcher/ClientstepIntermediaryRemap.java",
      "oracles/client-simulation/launcher/ClientstepRemap.java",
      "oracles/client-simulation/launcher/ClientstepAwtRewriter.java",
      "oracles/client-simulation/launcher/ClientstepRewriter.java",
      "oracles/worldgen/TerrainOracle.java",
      "oracles/worldgen/launcher/TerrainLauncher.java",
      "oracles/worldgen/launcher/TerrainRewriter.java",
      "oracles/saves/SavesOracle.java", "oracles/saves/launcher/SavesLauncher.java",
      "oracles/saves/launcher/SavesRewriter.java",
      "oracles/wire/WireOracle.java", "oracles/wire/launcher/WireLauncher.java",
      "oracles/wire/launcher/WireRewriter.java", "oracles/wire/launcher/WireBetaClientRewriter.java",
      "oracles/wire/launcher/WireCloseTimerSite.java",
      "census/functional/recorder/EntityItemCensus.java",
      "census/functional/recorder/launcher/CensusLauncher.java",
      "census/functional/recorder/launcher/CensusRewriter.java",
      "games/1.2.5/adapters/boot/Mc125Smoke.java", "oracles/harness/sensitivity/WireBudgetProbe.java");

  private HarnessRelease8Check() {
  }

  static void execute(Path root, Path build) throws Exception {
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    if (compiler == null) throw new IllegalStateException("JDK compiler unavailable");
    Path outRoot = build.resolve("harness-release8");
    if (Files.exists(outRoot, LinkOption.NOFOLLOW_LINKS)) SafeTreeDelete.delete(outRoot);
    Files.createDirectories(outRoot);
    Map<String, Path> outputs = new LinkedHashMap<>();
    Set<String> checked = new LinkedHashSet<>();
    int standalone = 0, twinCompiled = 0, twinParsed = 0;
    for (Unit unit : units()) {
      List<Path> sources = resolveSources(root, unit.sources);
      if (sources.isEmpty()) throw new IllegalStateException("empty release-8 unit: " + unit.name);
      for (Path source : sources) {
        String relPath = rel(root, source);
        if (HarnessLayout.harness(relPath)) checked.add(relPath);
      }
      if (unit.syntaxOnly) { parseRelease8(compiler, root, unit.name, sources); twinParsed++; // and, with the
        GameJdk.compileOnCanonical(root, unit.name, sources, outRoot.resolve(unit.name)); continue; } // JDK 8 API
      List<Path> cp = new ArrayList<>();
      boolean ready = true;
      for (String dep : unit.deps) {
        Path depOut = outputs.get(dep);
        if (depOut == null) ready = false;
        else cp.add(depOut);
      }
      if (unit.localCp.isEmpty()) {
        Path out = outRoot.resolve(unit.name);
        compileRelease8(compiler, root, unit.name, sources, cp, out);
        outputs.put(unit.name, out);
        standalone++;
      } else {
        parseRelease8(compiler, root, unit.name, sources);
        for (String relCp : unit.localCp) {
          Path gameCp = root.resolve(relCp);
          if (Files.exists(gameCp)) cp.add(gameCp);
          else ready = false;
        }
        if (ready) {
          Path out = outRoot.resolve(unit.name);
          compileRelease8(compiler, root, unit.name, sources, cp, out);
          outputs.put(unit.name, out);
          twinCompiled++;
        } else twinParsed++;
      }
    }
    int hostOnly = verifyClosedCoverage(root, checked);
    System.out.println("  harness release-8: " + checked.size() + " files across " + standalone
        + " standalone + " + twinCompiled + " compiled/" + twinParsed + " parsed twin units ("
        + hostOnly + " JDK-21 host files)");
  }

  static void compileRelease8(JavaCompiler compiler, Path root, String label, List<Path> sources,
      List<Path> classpath, Path outDir) throws IOException {
    Files.createDirectories(outDir);
    DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
    try (StandardJavaFileManager fm = compiler.getStandardFileManager(
        diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
      List<String> options = new ArrayList<>(List.of("-encoding", "UTF-8", "--release", "8",
          "-Xlint:all,-options", "-Werror", "-d", outDir.toString()));
      if (!classpath.isEmpty()) {
        List<String> entries = new ArrayList<>();
        for (Path entry : classpath) entries.add(entry.toString());
        options.add("-cp");
        options.add(String.join(File.pathSeparator, entries));
      }
      Boolean ok = compiler.getTask(
          null, fm, diagnostics, options, null, fm.getJavaFileObjectsFromPaths(sources)).call();
      if (!Boolean.TRUE.equals(ok))
        throw new IllegalStateException("release-8 compile failed in " + label + ":\n" + fmt(diagnostics));
    }
  }

  static void parseRelease8(JavaCompiler compiler, Path root, String label, List<Path> sources)
      throws IOException {
    DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
    try (StandardJavaFileManager fm = compiler.getStandardFileManager(
        diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
      List<String> options = List.of("-encoding", "UTF-8", "--release", "8", "-Xlint:-options", "-proc:none");
      JavacTask task = (JavacTask) compiler.getTask(
          null, fm, diagnostics, options, null, fm.getJavaFileObjectsFromPaths(sources));
      Iterable<? extends CompilationUnitTree> parsed = task.parse();
      List<String> problems = new ArrayList<>();
      for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics())
        if (d.getKind() == Diagnostic.Kind.ERROR || d.getKind() == Diagnostic.Kind.WARNING)
          problems.add(fmtOne(d));
      for (CompilationUnitTree cu : parsed) {
        new TreeScanner<Void, Void>() {
          @Override
          public Void visitVariable(VariableTree node, Void unused) {
            if (node.getType() instanceof IdentifierTree id && id.getName().contentEquals("var"))
              problems.add(cu.getSourceFile().getName() + ": 'var' is not allowed in Java 8");
            return super.visitVariable(node, unused);
          }
        }.scan(cu, null);
      }
      if (!problems.isEmpty())
        throw new IllegalStateException("release-8 syntax check failed in " + label + ":\n"
            + String.join("\n", problems));
    }
  }

  private static int verifyClosedCoverage(Path root, Set<String> checked) throws IOException {
    List<Path> all = new ArrayList<>();
    for (String tree : HarnessLayout.HARNESS) walkJavaNoFollow(root.resolve(tree), all);
    all.removeIf(file -> !HarnessLayout.harness(rel(root, file)));
    Set<String> existing = new LinkedHashSet<>();
    int hostOnly = 0;
    for (Path file : all) {
      String relPath = rel(root, file);
      existing.add(relPath);
      if (checked.contains(relPath)) continue;
      if (isHostOnly(relPath)) { hostOnly++; continue; }
      throw new IllegalStateException("unclassified harness source outside release-8 ratchet: " + relPath);
    }
    for (String allowed : HOST_ONLY_FILES)
      if (!existing.contains(allowed) || checked.contains(allowed))
        throw new IllegalStateException("stale host-only allowlist entry: " + allowed);
    return hostOnly;
  }

  private static boolean isHostOnly(String relPath) {
    if (HOST_ONLY_FILES.contains(relPath)) return true;
    for (String prefix : HOST_ONLY_PREFIXES) if (relPath.startsWith(prefix)) return true;
    return HarnessLayout.topLevel(relPath);
  }

  private static List<Unit> units() {
    String b = "local/workspaces/b1.7.3/", m = "local/workspaces/1.2.5/";
    String bCli = b + "jars/minecraft.jar", bMapC = b + "minecraft/bin";
    String bSrv = b + "jars/minecraft_server.jar", bMapS = b + "minecraft_server/bin";
    String mCli = m + "jars/minecraft.jar", mMapC = m + "minecraft/bin";
    String mSrv = m + "jars/minecraft_server.jar", mMapS = m + "minecraft_server/bin";
    String snd = b + "libraries/com/paulscode/soundsystem/20120107/soundsystem-20120107.jar";
    String cs = "oracles/client-simulation/", sn = "oracles/harness/sensitivity/", cd = cs + "driver/";
    List<String> none = List.of(), sh = List.of("shared"), rb = List.of("render-bridge");
    List<String> rc = List.of("shared", "render-bridge", "render-gl", "render-common");
    List<String> ls = List.of("shared", "wire-sync", "direct", "lockstep-common");
    List<String> ws = List.of("shared", "wire-sync"), wc = List.of("shared", "wire-sync", "wire-headless");
    List<String> tc = List.of("shared", "terrain-common"), sc = List.of("shared", "saves-common");
    return List.of(
        u("shared", none, none, "oracles/harness/HexDigest.java", "oracles/harness/BoundedSleep.java"),
        u("direct", none, none, "oracles/harness/direct"),
        u("wire-sync", sh, none, "oracles/wire/sync"),
        u("wire-headless", none, none, "games/b1.7.3/adapters/client/headless-src/org/lwjgl/input",
            "games/b1.7.3/adapters/client/headless-src/org/lwjgl/opengl", "oracles/wire/headless"),
        u("wire-multihost", List.of("wire-sync"), none,
            "oracles/wire/launcher/WireMultiHost.java",
            "oracles/wire/launcher/WireMultiRareHost.java",
            "oracles/wire/launcher/WireMultiCrowdHost.java",
            "oracles/wire/launcher/WireMultiPeer.java"),
        u("wire-server", ws, List.of(bSrv), "oracles/wire/server"),
        u("wire-server125", ws, List.of(mSrv), "oracles/wire/server125"),
        u("wire-client", wc, List.of(bCli), "oracles/wire/client"),
        u("wire-client125", wc, List.of(mCli), "oracles/wire/client125"),
        u("render-bridge", none, none, "oracles/rendering/bridge"),
        u("render-gl", rb, none, "oracles/rendering/gl"),
        u("render-launcher", rb, none, "oracles/rendering/launcher/RenderLauncher.java"),
        u("render-common", List.of("shared", "render-bridge", "render-gl"), List.of(snd),
            "oracles/rendering/common"),
        u("render-mapped", rc, List.of(bMapC, snd), "oracles/rendering/mapped"),
        u("render-official", rc, List.of(bCli, snd), "oracles/rendering/official"),
        u("clientstep-headless", none, none, "oracles/client-simulation/headless"),
        new Unit("clientstep-agent", none, List.of("oracles/client-simulation/agent"), none, true),
        u("clientstep-scripts", none, none, cs + "launcher/ClientstepBlockEpisodes.java",
            cs + "launcher/ClientstepPlayerEpisodes.java", cs + "launcher/ClientstepScriptCatalog.java",
            cs + "launcher/ClientstepScripts.java", cs + "launcher/ClientstepTimeline.java"),
        u("clientstep-driver", List.of("shared", "direct", "clientstep-headless", "wire-sync", "wire-client"),
            List.of(bMapC), cs + "driver"),
        u("clientstep-driver125", List.of("shared", "clientstep-headless"), List.of(mMapC), cs + "driver125",
            cd + "ClientstepAwt.java", cd + "ClientstepAwtArea.java", cd + "ClientstepClock.java",
            cd + "ClientstepJava8Reflect.java", cd + "ClientstepPeer.java", cd + "ClientstepReflect.java",
            cd + "ClientstepScript.java", cd + "ClientstepSeamOps.java", cd + "ClientstepWire.java"),
        u("clientstep-server", List.of("shared", "wire-sync", "wire-server"), List.of(bSrv),
            "oracles/client-simulation/server"),
        u("clientstep-server125", List.of("shared", "wire-sync", "wire-server125"), List.of(mSrv),
            "oracles/client-simulation/server125"),
        u("terrain-common", sh, none, "oracles/worldgen/common"),
        u("terrain-mapped", tc, List.of(bMapS), "oracles/worldgen/mapped"),
        u("terrain-official", tc, List.of(bSrv), "oracles/worldgen/official"),
        u("terrain-mapped125", tc, List.of(mMapS), "oracles/worldgen/mapped125"),
        u("terrain-official125", tc, List.of(mSrv), "oracles/worldgen/official125"),
        u("saves-common", sh, none, "oracles/saves/common"),
        u("saves-mapped", sc, List.of(bMapS), "oracles/saves/mapped"),
        u("saves-official", sc, List.of(bSrv), "oracles/saves/official"),
        u("saves-mapped125", sc, List.of(mMapS), "oracles/saves/mapped125"),
        u("saves-official125", sc, List.of(mSrv), "oracles/saves/official125"),
        u("lockstep-launcher", none, none, "oracles/server-simulation/launcher"),
        u("lockstep-generator", none, none, "oracles/server-simulation/generator"),
        u("lockstep-common", List.of("shared", "direct", "wire-sync", "lockstep-generator"), none,
            "oracles/server-simulation/common"),
        new Unit("lockstep-agent", none, List.of("oracles/server-simulation/agent"), none, true),
        u("lockstep-mapped", ls, List.of(bMapS), "oracles/server-simulation/mapped"),
        u("lockstep-official", ls, List.of(bSrv), "oracles/server-simulation/official"),
        u("lockstep-mapped125", ls, List.of(mMapS), "oracles/server-simulation/mapped125"),
        u("lockstep-official125", ls, List.of(mSrv), "oracles/server-simulation/official125"),
        u("census-common", sh, none, "census/functional/recorder/common"),
        u("census-mapped", List.of("shared", "census-common"), List.of(bMapS), "census/functional/recorder/mapped"),
        u("census-official", List.of("shared", "census-common"), List.of(bSrv),
                "census/functional/recorder/official"),
        u("mc125-gl", List.of("render-bridge", "render-gl"), none, "games/1.2.5/adapters/boot/gl"),
        u("mc125-probe", List.of("mc125-gl", "render-gl", "render-bridge"), List.of(mCli),
            "games/1.2.5/adapters/boot/probe"),
        u("protocol125", sh, none, "oracles/protocol/protocol125"),
        new Unit("sensitivity-agent", none, List.of("oracles/server-simulation/agent", sn + "agent"), none, true),
        u("sensitivity", none, none, sn + "AtlasHooks.java", sn + "AtlasOrderHooks.java", sn + "CatalogHooks.java",
            sn + "AtlasLazuliHooks.java", sn + "DomainHooks.java", sn + "MutationHooks.java"));
  }

  private static Unit u(String n, List<String> d, List<String> cp, String... s) {
    return new Unit(n, d, List.of(s), cp, false);
  }

  private static List<Path> resolveSources(Path root, List<String> entries) throws IOException {
    List<Path> out = new ArrayList<>();
    for (String entry : entries) {
      Path target = root.resolve(entry);
      if (Files.isRegularFile(target)) out.add(target);
      else walkJavaNoFollow(target, out);
    }
    Collections.sort(out);
    return out;
  }

  private static void walkJavaNoFollow(Path current, List<Path> out) throws IOException {
    if (!Files.exists(current, LinkOption.NOFOLLOW_LINKS)) return;
    BasicFileAttributes attrs = Files.readAttributes(current, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    if (attrs.isSymbolicLink() || attrs.isOther()) return;
    if (attrs.isRegularFile()) { if (current.toString().endsWith(".java")) out.add(current); }
    else if (attrs.isDirectory()) {
      try (DirectoryStream<Path> children = Files.newDirectoryStream(current)) {
        for (Path child : children) walkJavaNoFollow(child, out);
      }
    }
  }

  private static String fmt(DiagnosticCollector<JavaFileObject> d) {
    List<String> lines = new ArrayList<>();
    for (Diagnostic<? extends JavaFileObject> item : d.getDiagnostics()) lines.add(fmtOne(item));
    return String.join("\n", lines);
  }

  private static String fmtOne(Diagnostic<? extends JavaFileObject> d) {
    return (d.getSource() == null ? "-" : d.getSource().getName()) + ":" + d.getLineNumber()
        + ": " + d.getKind() + ": " + d.getMessage(Locale.ROOT);
  }

  private static String rel(Path root, Path file) { return root.relativize(file).toString().replace('\\', '/'); }

  private record Unit(String name, List<String> deps, List<String> sources, List<String> localCp,
      boolean syntaxOnly) { }
}
