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
      "tools/harness/pins/", "tools/harness/crosscheck/", "tools/harness/subsystems/",
      "tools/harness/modscan/", "tools/harness/protocol-audit/", "tools/harness/stationapi/",
      "tools/harness/lockstep/remap/", "tools/harness/render/runner/",
      "tools/harness/clientstep/runner/", "tools/harness/terrain/runner/",
      "tools/harness/saves/inspector/", "tools/harness/wire/proxy/",
      "tools/harness/census/runner/", "tools/harness/mc125/runner/");

  private static final Set<String> HOST_ONLY_FILES = Set.of(
      "tools/harness/render/RenderOracle.java", "tools/harness/render/launcher/RenderRewriter.java",
      "tools/harness/render/launcher/RenderAblation.java",
      "tools/harness/render/launcher/RenderAblationSky.java",
      "tools/harness/clientstep/ClientLockstep.java",
      "tools/harness/clientstep/launcher/ClientstepLauncher.java",
      "tools/harness/clientstep/launcher/ClientstepIntermediaryRemap.java",
      "tools/harness/clientstep/launcher/ClientstepRemap.java",
      "tools/harness/clientstep/launcher/ClientstepRewriter.java",
      "tools/harness/terrain/TerrainOracle.java",
      "tools/harness/terrain/launcher/TerrainLauncher.java",
      "tools/harness/terrain/launcher/TerrainRewriter.java",
      "tools/harness/saves/SavesOracle.java", "tools/harness/saves/launcher/SavesLauncher.java",
      "tools/harness/saves/launcher/SavesRewriter.java",
      "tools/harness/wire/WireOracle.java", "tools/harness/wire/launcher/WireLauncher.java",
      "tools/harness/wire/launcher/WireRewriter.java", "tools/harness/wire/launcher/WireBetaClientRewriter.java",
      "tools/harness/wire/launcher/WireCloseTimerSite.java",
      "tools/harness/census/EntityItemCensus.java",
      "tools/harness/census/launcher/CensusLauncher.java",
      "tools/harness/census/launcher/CensusRewriter.java",
      "tools/harness/mc125/Mc125Smoke.java", "tools/harness/sensitivity/WireBudgetProbe.java");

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
        if (relPath.startsWith("tools/harness/")) checked.add(relPath);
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
    walkJavaNoFollow(root.resolve("tools/harness"), all);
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
    return relPath.startsWith("tools/harness/") && relPath.indexOf('/', "tools/harness/".length()) < 0;
  }

  private static List<Unit> units() {
    String bCli = "local/workspaces/b1.7.3/jars/minecraft.jar";
    String bSrv = "local/workspaces/b1.7.3/jars/minecraft_server.jar";
    String bMapC = "local/workspaces/b1.7.3/minecraft/bin";
    String bMapS = "local/workspaces/b1.7.3/minecraft_server/bin";
    String mCli = "local/workspaces/1.2.5/jars/minecraft.jar";
    String mSrv = "local/workspaces/1.2.5/jars/minecraft_server.jar";
    String mMapC = "local/workspaces/1.2.5/minecraft/bin";
    String mMapS = "local/workspaces/1.2.5/minecraft_server/bin";
    String snd = "local/workspaces/b1.7.3/libraries/com/paulscode/soundsystem/20120107/soundsystem-20120107.jar";
    List<String> none = List.of(), sh = List.of("shared"), rb = List.of("render-bridge");
    List<String> rc = List.of("shared", "render-bridge", "render-gl", "render-common");
    List<String> ls = List.of("shared", "wire-sync", "lockstep-common");
    List<String> ws = List.of("shared", "wire-sync"), wc = List.of("shared", "wire-sync", "wire-headless");
    List<String> tc = List.of("shared", "terrain-common"), sc = List.of("shared", "saves-common");
    return List.of(
        u("shared", none, none, "tools/harness/HexDigest.java", "tools/harness/BoundedSleep.java"),
        u("wire-sync", sh, none, "tools/harness/wire/sync"),
        u("wire-headless", none, none, "adapters/b173-client/headless-src/org/lwjgl/input",
            "adapters/b173-client/headless-src/org/lwjgl/opengl", "tools/harness/wire/headless"),
        u("wire-multihost", List.of("wire-sync"), none,
            "tools/harness/wire/launcher/WireMultiHost.java",
            "tools/harness/wire/launcher/WireMultiRareHost.java",
            "tools/harness/wire/launcher/WireMultiPeer.java"),
        u("wire-server", ws, List.of(bSrv), "tools/harness/wire/server"),
        u("wire-server125", ws, List.of(mSrv), "tools/harness/wire/server125"),
        u("wire-client", wc, List.of(bCli), "tools/harness/wire/client"),
        u("wire-client125", wc, List.of(mCli), "tools/harness/wire/client125"),
        u("render-bridge", none, none, "tools/harness/render/bridge"),
        u("render-gl", rb, none, "tools/harness/render/gl"),
        u("render-launcher", rb, none, "tools/harness/render/launcher/RenderLauncher.java"),
        u("render-common", List.of("shared", "render-bridge", "render-gl"), List.of(snd),
            "tools/harness/render/common"),
        u("render-mapped", rc, List.of(bMapC, snd), "tools/harness/render/mapped"),
        u("render-official", rc, List.of(bCli, snd), "tools/harness/render/official"),
        u("clientstep-headless", none, none, "tools/harness/clientstep/headless"),
        new Unit("clientstep-agent", none, List.of("tools/harness/clientstep/agent"), none, true),
        u("clientstep-scripts", none, none, "tools/harness/clientstep/launcher/ClientstepBlockEpisodes.java",
            "tools/harness/clientstep/launcher/ClientstepPlayerEpisodes.java",
            "tools/harness/clientstep/launcher/ClientstepScriptCatalog.java",
            "tools/harness/clientstep/launcher/ClientstepScripts.java",
            "tools/harness/clientstep/launcher/ClientstepTimeline.java"),
        u("clientstep-driver", List.of("shared", "clientstep-headless", "wire-sync", "wire-client"),
            List.of(bMapC), "tools/harness/clientstep/driver"),
        u("clientstep-driver125", List.of("shared", "clientstep-headless"), List.of(mMapC),
            "tools/harness/clientstep/driver125", "tools/harness/clientstep/driver/ClientstepClock.java",
            "tools/harness/clientstep/driver/ClientstepPeer.java",
            "tools/harness/clientstep/driver/ClientstepReflect.java",
            "tools/harness/clientstep/driver/ClientstepScript.java",
            "tools/harness/clientstep/driver/ClientstepWire.java"),
        u("clientstep-server", List.of("shared", "wire-sync", "wire-server"), List.of(bSrv),
            "tools/harness/clientstep/server"),
        u("clientstep-server125", List.of("shared", "wire-sync", "wire-server125"), List.of(mSrv),
            "tools/harness/clientstep/server125"),
        u("terrain-common", sh, none, "tools/harness/terrain/common"),
        u("terrain-mapped", tc, List.of(bMapS), "tools/harness/terrain/mapped"),
        u("terrain-official", tc, List.of(bSrv), "tools/harness/terrain/official"),
        u("terrain-mapped125", tc, List.of(mMapS), "tools/harness/terrain/mapped125"),
        u("terrain-official125", tc, List.of(mSrv), "tools/harness/terrain/official125"),
        u("saves-common", sh, none, "tools/harness/saves/common"),
        u("saves-mapped", sc, List.of(bMapS), "tools/harness/saves/mapped"),
        u("saves-official", sc, List.of(bSrv), "tools/harness/saves/official"),
        u("saves-mapped125", sc, List.of(mMapS), "tools/harness/saves/mapped125"),
        u("saves-official125", sc, List.of(mSrv), "tools/harness/saves/official125"),
        u("lockstep-launcher", none, none, "tools/harness/lockstep/launcher"),
        u("lockstep-generator", none, none, "tools/harness/lockstep/generator"),
        u("lockstep-common", List.of("shared", "wire-sync", "lockstep-generator"), none,
            "tools/harness/lockstep/common"),
        new Unit("lockstep-agent", none, List.of("tools/harness/lockstep/agent"), none, true),
        u("lockstep-mapped", ls, List.of(bMapS), "tools/harness/lockstep/mapped"),
        u("lockstep-official", ls, List.of(bSrv), "tools/harness/lockstep/official"),
        u("lockstep-mapped125", ls, List.of(mMapS), "tools/harness/lockstep/mapped125"),
        u("lockstep-official125", ls, List.of(mSrv), "tools/harness/lockstep/official125"),
        u("census-common", sh, none, "tools/harness/census/common"),
        u("census-mapped", List.of("shared", "census-common"), List.of(bMapS), "tools/harness/census/mapped"),
        u("census-official", List.of("shared", "census-common"), List.of(bSrv), "tools/harness/census/official"),
        u("mc125-gl", List.of("render-bridge", "render-gl"), none, "tools/harness/mc125/gl"),
        u("mc125-probe", List.of("mc125-gl", "render-gl", "render-bridge"), List.of(mCli),
            "tools/harness/mc125/probe"),
        u("protocol125", sh, none, "tools/harness/protocol125"),
        new Unit("sensitivity-agent", none,
            List.of("tools/harness/lockstep/agent", "tools/harness/sensitivity/agent"), none, true),
        u("sensitivity", none, none, "tools/harness/sensitivity/AtlasHooks.java",
            "tools/harness/sensitivity/AtlasOrderHooks.java", "tools/harness/sensitivity/CatalogHooks.java",
            "tools/harness/sensitivity/DomainHooks.java", "tools/harness/sensitivity/MutationHooks.java"));
  }

  private static Unit u(String name, List<String> deps, List<String> localCp, String... sources) {
    return new Unit(name, deps, List.of(sources), localCp, false);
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

  private static String rel(Path root, Path file) {
    return root.relativize(file).toString().replace('\\', '/');
  }

  private record Unit(String name, List<String> deps, List<String> sources, List<String> localCp,
      boolean syntaxOnly) { }
}
