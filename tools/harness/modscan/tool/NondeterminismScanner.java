import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Bytecode nondeterminism scanner walking every method instruction of every class and
 * aggregating findings deterministically by {@code class#method:descriptor}.
 */
final class NondeterminismScanner {
  private static final Set<String> TICK_METHOD_NAMES = Set.of(
      "onTickInGame", "onTickInGUI", "updateEntity", "onUpdate", "updateTick",
      "tick", "onTick", "doTick", "updateBlocks", "b_", "g_", "m_", "w_");

  private NondeterminismScanner() {
  }

  static List<ScanModels.Finding> scanAll(List<ScanModels.ArchiveUnit> archives) {
    Map<ScanModels.FindingKey, Integer> counts = new TreeMap<>();
    for (ScanModels.ArchiveUnit unit : archives) {
      for (byte[] bytecode : unit.classes().values()) {
        scanClass(unit, bytecode, counts);
      }
    }
    List<ScanModels.Finding> findings = new ArrayList<>(counts.size());
    for (Map.Entry<ScanModels.FindingKey, Integer> entry : counts.entrySet()) {
      findings.add(new ScanModels.Finding(entry.getKey(), entry.getValue()));
    }
    return findings;
  }

  private static void scanClass(
      ScanModels.ArchiveUnit unit,
      byte[] bytecode,
      Map<ScanModels.FindingKey, Integer> counts) {
    ClassNode node = new ClassNode();
    try {
      new ClassReader(bytecode).accept(node, 0);
    } catch (Exception ignored) {
      return;
    }
    HashOrderCheck hashCheck = new HashOrderCheck(node);
    if (node.methods == null) return;
    for (MethodNode method : node.methods) {
      if (method.instructions == null) continue;
      String site = node.name + "#" + method.name + ":" + method.desc;
      String context = classifyContext(node.name, method);
      scanMethod(unit, method, site, context, hashCheck, counts);
    }
  }

  private static void scanMethod(
      ScanModels.ArchiveUnit unit,
      MethodNode method,
      String site,
      String context,
      HashOrderCheck hashCheck,
      Map<ScanModels.FindingKey, Integer> counts) {
    int sinceClock = 99;
    for (AbstractInsnNode insn = method.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (!(insn instanceof MethodInsnNode call)) {
        sinceClock++;
        continue;
      }
      if ("java/lang/System".equals(call.owner)
          && ("currentTimeMillis".equals(call.name) || "nanoTime".equals(call.name))) {
        sinceClock = 0;
      } else {
        sinceClock++;
      }
      NondeterminismRules.Match match = NondeterminismRules.classify(
          method, call, context, sinceClock <= 5, hashCheck);
      if (match != null) {
        ScanModels.FindingKey key = new ScanModels.FindingKey(
            unit.archiveId(), unit.displayName(), unit.role(), site,
            match.category(), match.severity(), match.target(), match.detail());
        counts.merge(key, 1, Integer::sum);
      }
    }
  }

  private static String classifyContext(String className, MethodNode method) {
    if (TICK_METHOD_NAMES.contains(method.name)
        || (method.name.equals("a") && method.desc.contains("Ljava/util/Random;"))) {
      return "tick";
    }
    String lowerClass = className.toLowerCase(Locale.ROOT);
    String lowerMethod = method.name.toLowerCase(Locale.ROOT);
    if (lowerClass.contains("render") || lowerClass.contains("gui") || lowerClass.contains("model")
        || lowerMethod.startsWith("render") || lowerMethod.startsWith("draw")) {
      return "render";
    }
    if ("<clinit>".equals(method.name) || "<init>".equals(method.name)
        || lowerMethod.contains("init") || lowerMethod.contains("load")
        || lowerMethod.contains("config") || lowerMethod.contains("register")
        || lowerClass.contains("config") || lowerClass.contains("prop")) {
      return "init";
    }
    return "runtime";
  }
}
