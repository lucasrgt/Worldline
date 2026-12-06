import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/** Run headless Mesa EGL scenes for a Beta 1.7.3 client pack through RenderOracle components. */
final class PackRenderTrial {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private static final Path MESA_EGL_ICD = Path.of("/usr/share/glvnd/egl_vendor.d/50_mesa.json");
  private static final String SHIM = "OfficialPackRenderReflect";

  private PackRenderTrial() {}

  public static void main(String[] args) throws Exception {
    if (args.length < 3 || Runtime.version().feature() != 21) {
      throw new IllegalArgumentException("expected JDK 21 and OUT_DIR PACK_PROPS SCENE...");
    }
    Path root = Path.of("").toAbsolutePath().normalize();
    Path outDir = Path.of(args[0]).toAbsolutePath().normalize();
    if (!outDir.startsWith(root.resolve("local/pack-doctor").toRealPath())) {
      throw new IllegalArgumentException("output directory must live under local/pack-doctor");
    }
    Files.createDirectories(outDir);
    Path propsFile = Path.of(args[1]).toRealPath();
    Properties props = new Properties();
    try (var in = Files.newInputStream(propsFile)) {
      props.load(in);
    }
    RenderBuilder.BuildOutput build = new RenderBuilder(root, root.resolve(".worldline/render")).build();
    Path driverDir = compilePackDriver(root, build);

    rewriteModFolder(outDir.resolve(".minecraft/mods"));
    Path rewrittenOverlays = outDir.resolve("rewritten-overlays");
    Files.createDirectories(rewrittenOverlays);
    List<String> sceneCp = new ArrayList<>();
    sceneCp.add(build.glDir().toString());
    sceneCp.add(driverDir.toString());
    int overlayCount = Integer.parseInt(props.getProperty("overlays.count", "0"));
    for (int i = 0; i < overlayCount; i++) {
      Path srcJar = Path.of(props.getProperty("overlay." + i)).toRealPath();
      Path dstJar = rewrittenOverlays.resolve(i + "-" + srcJar.getFileName().toString());
      rewriteJar(srcJar, dstJar);
      sceneCp.add(dstJar.toString());
    }
    sceneCp.add(build.officialDir().toString());
    sceneCp.add(build.officialJar().toString());
    for (Path jar : build.soundJars()) {
      sceneCp.add(jar.toString());
    }

    String parentCp = build.bridgeDir() + File.pathSeparator + build.launcherDir()
        + (build.twin().isModular() ? File.pathSeparator + build.rewriterDir() : "");
    List<String> cmd = new ArrayList<>(List.of(
        build.twin().executable(), "-Xmx1g", "-Djava.awt.headless=true",
        "-Duser.home=" + outDir));
    if (build.twin().isModular()) {
      cmd.addAll(List.of(
          "--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED",
          "--add-opens", "java.base/java.lang=ALL-UNNAMED",
          "--add-opens", "java.base/java.net=ALL-UNNAMED",
          "--add-opens", "java.base/java.util=ALL-UNNAMED",
          "--add-opens", "java.base/jdk.internal.reflect=ALL-UNNAMED"));
    } else {
      cmd.add("-Dworldline.render.prerewritten=true");
    }
    // The optimization lab's phase clock and JFR options, one per line; absent for every other run.
    Path extra = outDir.resolve("jvm.options");
    if (Files.isRegularFile(extra)) {
      Files.readAllLines(extra).stream().filter(line -> !line.isBlank()).forEach(cmd::add);
    }
    String entry = props.getProperty("driver.main", "OfficialPackRenderMain");
    if (!List.of("OfficialPackRenderMain", "PackJourneyMain").contains(entry)) {
      throw new IllegalArgumentException("unknown render driver: " + entry);
    }
    cmd.addAll(List.of(
        "-cp", parentCp, "RenderLauncher",
        build.nativeLib().toString(), String.join(File.pathSeparator, sceneCp),
        entry, outDir.toString(), "-", build.officialJarSha()));
    cmd.addAll(Arrays.asList(args).subList(2, args.length));

    ProcessBuilder pb = new ProcessBuilder(JvmThroughput.command(cmd)).directory(root.toFile());
    pb.redirectErrorStream(true).redirectOutput(outDir.resolve("render.log").toFile());
    Map<String, String> env = pb.environment();
    env.remove("DISPLAY");
    env.remove("WAYLAND_DISPLAY");
    env.remove("XAUTHORITY");
    env.put("LIBGL_ALWAYS_SOFTWARE", "1");
    env.put("GALLIUM_DRIVER", "llvmpipe");
    env.put("LP_NUM_THREADS", "1");
    env.put("EGL_LOG_LEVEL", "fatal");
    if (Files.isRegularFile(MESA_EGL_ICD)) {
      env.put("__EGL_VENDOR_LIBRARY_FILENAMES", MESA_EGL_ICD.toString());
    }
    Process process = GameSlots.start(pb, "pack-doctor render");
    if (!process.waitFor(1200, TimeUnit.SECONDS)) {
      process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
          .forEach(ProcessHandle::destroyForcibly);
      process.destroyForcibly();
      throw new IllegalStateException("pack-doctor render timed out");
    }
    System.exit(process.exitValue());
  }

  private static void rewriteModFolder(Path modsDir) throws IOException {
    if (!Files.isDirectory(modsDir)) return;
    try (var stream = Files.list(modsDir)) {
      for (Path p : stream.toList()) {
        if (!Files.isRegularFile(p)) continue;
        String name = p.getFileName().toString();
        if (name.endsWith(".jar") || name.endsWith(".zip")) {
          Path tmp = modsDir.resolve(name + ".tmp");
          rewriteJar(p, tmp);
          Files.move(tmp, p, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
      }
    }
  }

  private static void rewriteJar(Path src, Path dst) throws IOException {
    try (ZipInputStream in = new ZipInputStream(Files.newInputStream(src));
         ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(dst))) {
      for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
        ZipEntry next = new ZipEntry(e.getName());
        out.putNextEntry(next);
        byte[] raw = in.readAllBytes();
        if (!e.isDirectory() && e.getName().endsWith(".class") && raw.length >= 8) {
          raw = rewriteReflection(raw);
        }
        out.write(raw);
        out.closeEntry();
      }
    }
  }

  private static byte[] rewriteReflection(byte[] bytes) {
    ClassNode node = new ClassNode();
    new ClassReader(bytes).accept(node, 0);
    int replaced = 0;
    for (MethodNode m : node.methods) {
      for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
        int op = insn.getOpcode();
        if (op == Opcodes.INVOKESTATIC && insn instanceof MethodInsnNode call
            && "java/lang/Class".equals(call.owner) && "forName".equals(call.name)
            && "(Ljava/lang/String;)Ljava/lang/Class;".equals(call.desc)) {
          MethodInsnNode shim = new MethodInsnNode(Opcodes.INVOKESTATIC, SHIM, "forName", call.desc, false);
          m.instructions.set(call, shim);
          insn = shim;
          replaced++;
        } else if (op == Opcodes.INVOKEVIRTUAL && insn instanceof MethodInsnNode call) {
          String desc = null;
          if ("java/lang/Class".equals(call.owner) && "getPackage".equals(call.name)) {
            desc = "(Ljava/lang/Class;)Ljava/lang/Package;";
          } else if ("java/lang/Class".equals(call.owner) && "getDeclaredField".equals(call.name)) {
            desc = "(Ljava/lang/Class;Ljava/lang/String;)Ljava/lang/reflect/Field;";
          } else if ("java/lang/reflect/Field".equals(call.owner) && "getInt".equals(call.name)) {
            desc = "(Ljava/lang/reflect/Field;Ljava/lang/Object;)I";
          } else if ("java/lang/reflect/Field".equals(call.owner) && "setInt".equals(call.name)) {
            desc = "(Ljava/lang/reflect/Field;Ljava/lang/Object;I)V";
          } else if ("java/lang/reflect/Field".equals(call.owner) && "set".equals(call.name)) {
            desc = "(Ljava/lang/reflect/Field;Ljava/lang/Object;Ljava/lang/Object;)V";
          }
          if (desc != null) {
            MethodInsnNode shim = new MethodInsnNode(Opcodes.INVOKESTATIC, SHIM, call.name, desc, false);
            m.instructions.set(call, shim);
            insn = shim;
            replaced++;
          }
        }
      }
    }
    if (replaced == 0) return bytes;
    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
    node.accept(writer);
    return writer.toByteArray();
  }

  private static Path compilePackDriver(Path root, RenderBuilder.BuildOutput build) throws Exception {
    Path driverDir = root.resolve(".worldline/pack-render-driver");
    Path srcMain = root.resolve("loaders/packdoctor/OfficialPackRenderMain.java");
    Path srcGame = root.resolve("loaders/packdoctor/OfficialPackRenderGame.java");
    Path srcRefl = root.resolve("loaders/packdoctor/OfficialPackRenderReflect.java");
    Path srcJourney = root.resolve("loaders/packdoctor/PackJourneyMain.java");
    Path srcHealth = root.resolve("loaders/packdoctor/RenderHealthFrame.java");
    CompileStamp stamp = new CompileStamp(driverDir,
        List.of(srcMain, srcGame, srcRefl, srcJourney, srcHealth, build.officialDir()));
    if (stamp.current() && Files.isRegularFile(driverDir.resolve("PackJourneyMain.class"))) {
      return driverDir;
    }
    stamp.invalidate();
    RenderBuilder.cleanDir(driverDir);
    Files.createDirectories(driverDir);
    String cp = String.join(File.pathSeparator,
        build.bridgeDir().toString(), build.glDir().toString(),
        build.officialDir().toString(), build.officialJar().toString());
    List<String> javac = List.of(
        Path.of(System.getProperty("java.home"), "bin/javac").toString(),
        "-J-Xmx1g", "-encoding", "UTF-8", "--release", "8", "-nowarn",
        "-cp", cp, "-d", driverDir.toString(), srcMain.toString(), srcGame.toString(), srcRefl.toString(),
        srcJourney.toString(), srcHealth.toString());
    Process p = new ProcessBuilder(javac).directory(root.toFile()).inheritIO().start();
    if (!p.waitFor(120, TimeUnit.SECONDS) || p.exitValue() != 0) {
      throw new IllegalStateException("failed to compile OfficialPackRender*");
    }
    stamp.write();
    return driverDir;
  }
}
