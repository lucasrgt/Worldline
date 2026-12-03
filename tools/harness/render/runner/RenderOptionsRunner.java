import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Verifies and freezes Beta 1.7.3 client {@code options.txt} save + cold-JVM reload across 4
 * fresh JVM processes (official save/reload + mapped save/reload).
 */
final class RenderOptionsRunner {
  private static final String SCHEMA = """
      client-options-schema 1
      # Beta 1.7.3 GameSettings (net.minecraft.src.GameSettings / kv) persisted options.txt schema
      # Format: <key>:<value> separated by platform line separator (LF on Linux), written in exact order
      # Note: Beta 1.7.3 has NO brightness/gamma slider and NO standalone clouds toggle.
      # Non-persisted runtime fields in GameSettings: hideGUI, thirdPersonView, showDebugInfo, smoothCamera
      01 music float default=1.0 range=[0.0,1.0] mutated=0.35
      02 sound float default=1.0 range=[0.0,1.0] mutated=0.65
      03 invertYMouse boolean default=false values={false,true} mutated=true
      04 mouseSensitivity float default=0.5 range=[0.0,1.0] mutated=0.75
      05 viewDistance int default=0 values={0=Far,1=Normal,2=Short,3=Tiny} mutated=2
      06 guiScale int default=0 values={0=Auto,1=Small,2=Normal,3=Large} mutated=3
      07 bobView boolean default=true values={false,true} mutated=false
      08 anaglyph3d boolean default=false values={false,true} mutated=true
      09 advancedOpengl boolean default=false values={false,true} mutated=true
      10 fpsLimit int default=1 values={0=Max,1=Balanced,2=PowerSaver} mutated=2
      11 difficulty int default=2 values={0=Peaceful,1=Easy,2=Normal,3=Hard} mutated=3
      12 fancyGraphics boolean default=true values={false,true} mutated=false
      13 ao boolean default=true values={false,true} mutated=false
      14 skin string default=Default mutated=worldline-procedural.zip
      15 lastServer string default= encoding=colon-as-underscore mutated=play.example.invalid_25565
      16 key_key.forward int default=17 key=W mutated=23
      17 key_key.left int default=30 key=A mutated=36
      18 key_key.back int default=31 key=S mutated=37
      19 key_key.right int default=32 key=D mutated=38
      20 key_key.jump int default=57 key=SPACE mutated=54
      21 key_key.sneak int default=42 key=LSHIFT mutated=29
      22 key_key.drop int default=16 key=Q mutated=34
      23 key_key.inventory int default=18 key=E mutated=15
      24 key_key.chat int default=20 key=T mutated=28
      25 key_key.fog int default=33 key=F mutated=47
      end 31
      """;

  private RenderOptionsRunner() {
  }

  static void run(Path root, Path workDir, Path evidenceDir, boolean freeze) throws Exception {
    RenderBuilder.BuildOutput build = new RenderBuilder(root, workDir).build();
    if (freeze && !build.twin().recordsEvidence()) {
      throw new IllegalStateException("options-" + GameJdk.FREEZE);
    }
    Path optWork = workDir.resolve("options-roundtrip");
    RenderBuilder.cleanDir(optWork);
    Path offRun = optWork.resolve("official-game");
    Path offOut = optWork.resolve("official-out");
    Path mapRun = optWork.resolve("mapped-game");
    // fast mode runs only the official save and reload; the mapped reads then see the official output
    Path mapOut = VerifyMode.fast() ? offOut : optWork.resolve("mapped-out");

    RenderProcess.runOptions(root, build, true, "save", offRun, offOut, "official-opt-save",
        List.of());
    RenderProcess.runOptions(root, build, true, "reload", offRun, offOut, "official-opt-reload",
        List.of());
    if (!VerifyMode.fast()) {
      RenderProcess.runOptions(root, build, false, "save", mapRun, mapOut, "mapped-opt-save",
          List.of());
      RenderProcess.runOptions(root, build, false, "reload", mapRun, mapOut, "mapped-opt-reload",
          List.of());
    }

    String offTxt = read(offOut.resolve("options.txt"));
    String offRe = read(offOut.resolve("options-reloaded.txt"));
    String mapTxt = read(mapOut.resolve("options.txt"));
    String mapRe = read(mapOut.resolve("options-reloaded.txt"));
    requireEq("options.txt", "official-save", offTxt, "mapped-save", mapTxt);
    requireEq("options-reloaded.txt", "official-save", offTxt, "official-reload", offRe);
    requireEq("options-reloaded.txt", "official-save", offTxt, "mapped-reload", mapRe);

    String offSt1 = read(offOut.resolve("state-save.txt"));
    String offSt2 = read(offOut.resolve("state-reload.txt"));
    String mapSt1 = read(mapOut.resolve("state-save.txt"));
    String mapSt2 = read(mapOut.resolve("state-reload.txt"));
    requireEq("state", "official-save", offSt1, "official-reload", offSt2);
    requireEq("state", "official-save", offSt1, "mapped-save", mapSt1);
    requireEq("state", "official-save", offSt1, "mapped-reload", mapSt2);

    String optSha = HexDigest.sha256Hex(offTxt.getBytes(StandardCharsets.UTF_8));
    String schemaSha = HexDigest.sha256Hex(SCHEMA.getBytes(StandardCharsets.UTF_8));
    String stateSha = HexDigest.sha256Hex(offSt1.getBytes(StandardCharsets.UTF_8));
    String noWin = firstLine(offSt1);
    String evidence = "client-options-evidence 1\n"
        + "client_jar_sha256 " + build.officialJarSha() + "\n"
        + noWin + "\n"
        + "keys 25\n"
        + "options_txt_sha256 " + optSha + "\n"
        + "schema_sha256 " + schemaSha + "\n"
        + "reloaded_state_sha256 " + stateSha + "\n"
        + "roundtrip_idempotent true\n"
        + "end 9\n";

    Path frozenTxt = evidenceDir.resolve("client-options.txt");
    Path frozenSchema = evidenceDir.resolve("client-options.schema");
    Path frozenEv = evidenceDir.resolve("client-options.evidence");
    java.util.Map<String, String> observed = new java.util.TreeMap<>(), differ = new java.util.TreeMap<>();
    observed.put("client-options.txt", optSha);
    observed.put("client-options.evidence", HexDigest.sha256Hex(evidence.getBytes(StandardCharsets.UTF_8)));
    for (Path file : List.of(frozenTxt, frozenEv)) {
      String name = file.getFileName().toString();
      String sha = Files.isRegularFile(file) ? HexDigest.sha256Hex(Files.readAllBytes(file)) : null;
      if (!freeze && sha != null && !sha.equals(observed.get(name)))
        differ.put(name, sha);
    }
    ObservedHashes.write(root, "render#options", freeze ? "options-freeze" : "options-verify",
        build.twin().version(), observed, differ);
    if (freeze) {
      Files.createDirectories(evidenceDir);
      Files.writeString(frozenTxt, offTxt, StandardCharsets.UTF_8);
      Files.writeString(frozenSchema, SCHEMA, StandardCharsets.UTF_8);
      Files.writeString(frozenEv, evidence, StandardCharsets.UTF_8);
      System.out.println("FROZEN  client-options  4/4 MATCH  options_sha256=" + optSha
          + "  state_sha256=" + stateSha);
    } else {
      requireEq("frozen options.txt", "frozen", read(frozenTxt), "live-4x", offTxt);
      requireEq("frozen schema", "frozen", read(frozenSchema), "live", SCHEMA);
      requireEq("frozen evidence", "frozen", read(frozenEv), "live-4x", evidence);
      System.out.println("PASS    client-options  " + (VerifyMode.fast() ? "official save+reload "
          + VerifyMode.MARK : "4/4") + " MATCH  options_sha256=" + optSha
          + "  state_sha256=" + stateSha);
    }
  }

  private static String read(Path path) throws Exception {
    if (!Files.isRegularFile(path)) {
      throw new IllegalStateException("missing file: " + path);
    }
    return Files.readString(path, StandardCharsets.UTF_8);
  }

  private static String firstLine(String text) {
    int nl = text.indexOf('\n');
    return nl >= 0 ? text.substring(0, nl) : text;
  }

  private static void requireEq(String what, String aLabel, String a, String bLabel, String b) {
    if (!a.equals(b)) {
      throw new IllegalStateException(
          "MISMATCH in " + what + " (" + aLabel + " != " + bLabel + ")");
    }
  }
}
