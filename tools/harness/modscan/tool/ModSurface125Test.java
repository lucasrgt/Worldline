import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import jdk.internal.org.objectweb.asm.AnnotationVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;

/**
 * Synthetic unit tests for the 1.2.5 scanner upgrades: Calamus gen2 + Mixin resolution and
 * jar-mod overwrite method-diffing against the vanilla client JAR.
 */
final class ModSurface125Test {
  private static final String OBJ = "java/lang/Object";
  private static final String C1 = "net/minecraft/unmapped/C_1";
  private static final String C2 = "net/minecraft/unmapped/C_2";
  private static final String C3 = "net/minecraft/unmapped/C_3";

  private ModSurface125Test() {
  }

  public static void main(String[] arguments) throws Exception {
    run();
  }

  static void run() throws Exception {
    Path temp = Files.createTempDirectory("modsurf-125-test");
    try {
      Path cliJar = temp.resolve("client.jar");
      Path srvJar = temp.resolve("server.jar");
      Path tiny = temp.resolve("mappings.tiny");
      Path calamus = temp.resolve("calamus.jar");
      writeJar(cliJar, buildVanillaClient());
      writeJar(srvJar, buildVanillaServer());
      Files.write(tiny, retroTiny().getBytes(StandardCharsets.UTF_8));
      writeJar(calamus, Map.of("mappings/mappings.tiny",
          calamusTiny().getBytes(StandardCharsets.UTF_8)));

      TinyMappings mappings = TinyMappings.loadRetroMcp(tiny);
      ModSurface125Index index = new ModSurface125Index(
          cliJar, srvJar, mappings, List.of(calamus));
      ModSurface125Scanner scanner = new ModSurface125Scanner(index);

      testJarModDiffAndResolve(temp, scanner);
      testCalamusAndMixin(temp, scanner, mappings, index);
    } finally {
      ModSurfaceB173ProbesTest.delete(temp);
    }
    System.out.println("  modscan 1.2.5 self-test: passed");
  }

  private static void testJarModDiffAndResolve(Path temp, ModSurface125Scanner scanner)
      throws Exception {
    Path zip = temp.resolve("jarmod.zip");
    writeJar(zip, buildJarModClasses());
    Map<String, Set<String>> surfaces = new TreeMap<String, Set<String>>();
    Map<String, Set<String>> archives = new TreeMap<String, Set<String>>();
    ScanModels.WalkResult walk = ArchiveWalker.walk(List.of(zip), true);
    for (ScanModels.ArchiveUnit unit : walk.archives()) {
      scanner.scanArchive(unit, true, "testjarmod", surfaces, archives);
    }
    require(surfaces.containsKey("net/minecraft/src/TestBase\tclass"), "missing overwritten class");
    require(!surfaces.containsKey("net/minecraft/src/TestBase#m1Cli:()V\toverride"),
        "untouched vanilla method m1 emitted false override");
    require(surfaces.containsKey("net/minecraft/src/TestBase#m1Cli:()V\tmethod"),
        "resolveTarget missed vanilla m1 call through overwritten TestBase");
    require(!surfaces.containsKey("net/minecraft/src/TestHelper#helper:()V\tmethod"),
        "modified m2 leaked pre-existing vanilla helper() call");
    require(surfaces.containsKey("net/minecraft/src/TestBase#m2:()V\toverride"),
        "modified m2 missing override");
    require(surfaces.containsKey("net/minecraft/src/TestHelper#extra:()V\tmethod"),
        "modified m2 missing added extra() call");
    require(surfaces.containsKey("net/minecraft/src/TestHelper#flag:Z\tfield"),
        "added customNew() missing flag field read");
    require(surfaces.containsKey("net/minecraft/src/TestBase#m3:()V\toverride"),
        "subclass of overwritten vanilla class missed override m3");
    require(!surfaces.containsKey("net/minecraft/src/TestBase#customNew:()V\tmethod"),
        "custom non-vanilla method on overwritten class emitted bogus vanilla surface");
  }

  private static void testCalamusAndMixin(
      Path temp, ModSurface125Scanner scanner, TinyMappings mappings, ModSurface125Index index)
      throws Exception {
    Path jar = temp.resolve("calamus-mod.jar");
    Map<String, byte[]> files = new LinkedHashMap<String, byte[]>(buildCalamusModClasses());
    files.put("fabric.mod.json",
        "{\"schemaVersion\":1,\"id\":\"synth-ornithe\"}".getBytes(StandardCharsets.UTF_8));
    writeJar(jar, files);
    Map<String, Set<String>> surfaces = new TreeMap<String, Set<String>>();
    Map<String, Set<String>> archives = new TreeMap<String, Set<String>>();
    ScanModels.WalkResult walk = ArchiveWalker.walk(List.of(jar), true);
    for (ScanModels.ArchiveUnit unit : walk.archives()) {
      require(unit.textEntries().containsKey("fabric.mod.json"), "missing fabric.mod.json");
      scanner.scanIntermediaryArchive(unit, "synthornithe", surfaces, archives);
    }
    require(surfaces.containsKey("net/minecraft/src/TestBase#f1:I\tfield"),
        "Mixin @Shadow missed field f_1");
    require(surfaces.containsKey("net/minecraft/src/TestBase#f1:I\treflect"),
        "Mixin @Accessor missed field f_1");
    require(surfaces.containsKey("net/minecraft/src/TestBase#m1Cli:()V\treflect"),
        "Mixin @Invoker missed m_1");
    require(surfaces.containsKey("net/minecraft/src/TestBase#m2:()V\toverride"),
        "Mixin @Inject missed m_2 override");
    require(surfaces.containsKey("net/minecraft/src/TestBase#m3:()V\toverride"),
        "bridge subclass missed m_3 override");
    require(surfaces.containsKey("net/minecraft/src/TestHelper#extra:()V\tmethod"),
        "intermediary body missed C_2.m_5");
    require(surfaces.containsKey("net/minecraft/src/ServerOnly#tick:()V\tmethod"),
        "intermediary body missed server-only C_3.m_6");

    Path srvCov = temp.resolve("coverage.tsv");
    Files.write(srvCov, (
        "class\tobf\tsubsystem\tmethods\tbranches\tinstructions\n"
            + "TestBase\tab\tcore\t1/3\t0/0\t1/1\n").getBytes(StandardCharsets.UTF_8));
    ModSurface125Evidence ev = new ModSurface125Evidence(
        srvCov, null, null, null, mappings,
        index.clientJar, index.serverJar, index.serverNamedMembers, index.inter);
    require("covered-server".equals(ev.classify("net/minecraft/src/TestBase#m1Cli:()V", "method")),
        "Calamus bridge failed server canonical check for split RetroMCP method name");
    require("uncovered-server".equals(ev.classify("net/minecraft/src/ServerOnly#tick:()V", "method")),
        "server-only uncovered method did not classify as uncovered-server");
  }

  private static Map<String, byte[]> buildVanillaClient() {
    return Map.of("ab.class", makeBaseClass(true, false), "cd.class", makeHelperClass());
  }

  private static Map<String, byte[]> buildVanillaServer() {
    return Map.of("ab.class", makeBaseClass(true, false), "cd.class", makeHelperClass(),
        "sv.class", makeServerOnlyClass());
  }

  private static Map<String, byte[]> buildJarModClasses() {
    Map<String, byte[]> out = new LinkedHashMap<String, byte[]>();
    out.put("ab.class", makeBaseClass(false, true));
    ClassWriter cw = new ClassWriter(0);
    cw.visit(Opcodes.V1_6, Opcodes.ACC_PUBLIC, "ModChild", null, "ab", null);
    emitEmptyMethod(cw, Opcodes.ACC_PUBLIC, "m3", "()V");
    MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "useBase", "(Lab;)V", null, null);
    mv.visitCode();
    mv.visitVarInsn(Opcodes.ALOAD, 1);
    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "ab", "m1", "()V", false);
    mv.visitVarInsn(Opcodes.ALOAD, 1);
    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "ab", "customNew", "()V", false);
    mv.visitInsn(Opcodes.RETURN);
    mv.visitMaxs(1, 2);
    mv.visitEnd();
    cw.visitEnd();
    out.put("ModChild.class", cw.toByteArray());
    return out;
  }

  private static Map<String, byte[]> buildCalamusModClasses() {
    Map<String, byte[]> out = new LinkedHashMap<String, byte[]>();
    ClassWriter mx = new ClassWriter(0);
    mx.visit(Opcodes.V1_6, Opcodes.ACC_PUBLIC, "mod/TestMixin", null, OBJ, null);
    AnnotationVisitor av = mx.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
    AnnotationVisitor vals = av.visitArray("value");
    vals.visit(null, Type.getObjectType(C1));
    vals.visitEnd();
    av.visitEnd();
    mx.visitField(Opcodes.ACC_PRIVATE, "f_1", "I", null, null)
        .visitAnnotation("Lorg/spongepowered/asm/mixin/Shadow;", true).visitEnd();
    annotateAbstract(mx, "getF1", "()I",
        "Lorg/spongepowered/asm/mixin/gen/Accessor;", "f_1");
    annotateAbstract(mx, "invokeM1", "()V",
        "Lorg/spongepowered/asm/mixin/gen/Invoker;", "m_1");
    MethodVisitor mv = mx.visitMethod(Opcodes.ACC_PRIVATE, "onM2", "()V", null, null);
    AnnotationVisitor inj = mv.visitAnnotation(
        "Lorg/spongepowered/asm/mixin/injection/Inject;", true);
    AnnotationVisitor ma = inj.visitArray("method");
    ma.visit(null, "m_2()V");
    ma.visitEnd();
    inj.visitEnd();
    mv.visitCode();
    mv.visitInsn(Opcodes.RETURN);
    mv.visitMaxs(0, 1);
    mv.visitEnd();
    mx.visitEnd();
    out.put("mod/TestMixin.class", mx.toByteArray());

    ClassWriter br = new ClassWriter(0);
    br.visit(Opcodes.V1_6, Opcodes.ACC_PUBLIC, "mod/Bridge", null, C1, null);
    br.visitEnd();
    out.put("mod/Bridge.class", br.toByteArray());

    ClassWriter sub = new ClassWriter(0);
    sub.visit(Opcodes.V1_6, Opcodes.ACC_PUBLIC, "mod/Sub", null, "mod/Bridge", null);
    mv = sub.visitMethod(Opcodes.ACC_PUBLIC, "m_3", "()V", null, null);
    mv.visitCode();
    mv.visitMethodInsn(Opcodes.INVOKESTATIC, C2, "m_5", "()V", false);
    mv.visitMethodInsn(Opcodes.INVOKESTATIC, C3, "m_6", "()V", false);
    mv.visitInsn(Opcodes.RETURN);
    mv.visitMaxs(0, 1);
    mv.visitEnd();
    sub.visitEnd();
    out.put("mod/Sub.class", sub.toByteArray());
    return out;
  }

  private static void annotateAbstract(
      ClassWriter cw, String name, String desc, String annDesc, String val) {
    MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
        name, desc, null, null);
    AnnotationVisitor av = mv.visitAnnotation(annDesc, true);
    av.visit("value", val);
    av.visitEnd();
    mv.visitEnd();
  }

  private static void emitEmptyMethod(ClassWriter cw, int access, String name, String desc) {
    MethodVisitor mv = cw.visitMethod(access, name, desc, null, null);
    mv.visitCode();
    mv.visitInsn(Opcodes.RETURN);
    mv.visitMaxs(0, 1);
    mv.visitEnd();
  }

  private static byte[] makeBaseClass(boolean vanilla, boolean modified) {
    ClassWriter cw = new ClassWriter(0);
    cw.visit(Opcodes.V1_6, Opcodes.ACC_PUBLIC, "ab", null, OBJ, null);
    cw.visitField(Opcodes.ACC_PUBLIC, "f1", "I", null, null).visitEnd();
    emitEmptyMethod(cw, Opcodes.ACC_PUBLIC, "m1", "()V");
    MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m2", "()V", null, null);
    mv.visitCode();
    mv.visitMethodInsn(Opcodes.INVOKESTATIC, "cd", "helper", "()V", false);
    if (modified) {
      mv.visitMethodInsn(Opcodes.INVOKESTATIC, "cd", "extra", "()V", false);
    }
    mv.visitInsn(Opcodes.RETURN);
    mv.visitMaxs(0, 1);
    mv.visitEnd();
    emitEmptyMethod(cw, Opcodes.ACC_PUBLIC, "m3", "()V");
    if (!vanilla) {
      mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "customNew", "()V", null, null);
      mv.visitCode();
      mv.visitFieldInsn(Opcodes.GETSTATIC, "cd", "flag", "Z");
      mv.visitInsn(Opcodes.POP);
      mv.visitInsn(Opcodes.RETURN);
      mv.visitMaxs(1, 1);
      mv.visitEnd();
    }
    cw.visitEnd();
    return cw.toByteArray();
  }

  private static byte[] makeHelperClass() {
    ClassWriter cw = new ClassWriter(0);
    cw.visit(Opcodes.V1_6, Opcodes.ACC_PUBLIC, "cd", null, OBJ, null);
    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "flag", "Z", null, null).visitEnd();
    emitEmptyMethod(cw, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "helper", "()V");
    emitEmptyMethod(cw, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "extra", "()V");
    cw.visitEnd();
    return cw.toByteArray();
  }

  private static byte[] makeServerOnlyClass() {
    ClassWriter cw = new ClassWriter(0);
    cw.visit(Opcodes.V1_6, Opcodes.ACC_PUBLIC, "sv", null, OBJ, null);
    emitEmptyMethod(cw, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "tick", "()V");
    cw.visitEnd();
    return cw.toByteArray();
  }

  private static String retroTiny() {
    return "tiny\t2\t0\tnamed\tclient\tserver\n"
        + "c\tnet/minecraft/src/TestBase\tab\tab\n"
        + "\tf\tI\tf1\tf1\tf1\n"
        + "\tm\t()V\tm1Cli\tm1\t\n"
        + "\tm\t()V\tm1Srv\t\tm1\n"
        + "\tm\t()V\tm2\tm2\tm2\n"
        + "\tm\t()V\tm3\tm3\tm3\n"
        + "c\tnet/minecraft/src/TestHelper\tcd\tcd\n"
        + "\tf\tZ\tflag\tflag\tflag\n"
        + "\tm\t()V\thelper\thelper\thelper\n"
        + "\tm\t()V\textra\textra\textra\n"
        + "c\tnet/minecraft/src/ServerOnly\t\tsv\n"
        + "\tm\t()V\ttick\t\ttick\n";
  }

  private static String calamusTiny() {
    return "tiny\t2\t0\tintermediary\tclientOfficial\tserverOfficial\n"
        + "c\t" + C1 + "\tab\tab\n"
        + "\tf\tI\tf_1\tf1\tf1\n"
        + "\tm\t()V\tm_1\tm1\tm1\n"
        + "\tm\t()V\tm_2\tm2\tm2\n"
        + "\tm\t()V\tm_3\tm3\tm3\n"
        + "c\t" + C2 + "\tcd\tcd\n"
        + "\tf\tZ\tf_2\tflag\tflag\n"
        + "\tm\t()V\tm_4\thelper\thelper\n"
        + "\tm\t()V\tm_5\textra\textra\n"
        + "c\t" + C3 + "\t\tsv\n"
        + "\tm\t()V\tm_6\t\ttick\n";
  }

  private static void writeJar(Path path, Map<String, byte[]> entries) throws IOException {
    try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(path))) {
      for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
        out.putNextEntry(new ZipEntry(entry.getKey()));
        out.write(entry.getValue());
        out.closeEntry();
      }
    }
  }

  private static void require(boolean condition, String message) {
    if (!condition) {
      throw new AssertionError(message);
    }
  }
}
