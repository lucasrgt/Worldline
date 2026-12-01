import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Per-mod side-capability telemetry ({@code client-only}, {@code server-capable},
 * {@code server-mod}, or {@code universal/StationAPI}) written strictly to local-only reports.
 */
final class ModSurfaceB173Telemetry {
  final ModSurfaceB173Corpus.ArchiveEntry entry;
  int vanillaOverwrites;
  boolean hasBaseMod;
  boolean hasBaseModMp;
  boolean hasLwjgl;
  boolean hasClientUiOrRender;
  final Set<String> sharedClasses = new TreeSet<String>();
  final Set<String> clientOnlyClasses = new TreeSet<String>();
  final Set<String> serverOnlyClasses = new TreeSet<String>();
  final Set<String> surfaces = new TreeSet<String>();

  ModSurfaceB173Telemetry(ModSurfaceB173Corpus.ArchiveEntry entry) {
    this.entry = entry;
  }

  String sideClass() {
    if (ModSurfaceB173Corpus.NS_INTERMEDIARY.equals(entry.namespace)) {
      return "universal/StationAPI";
    }
    if (ModSurfaceB173Corpus.NS_SERVER.equals(entry.namespace)) {
      return "server-mod";
    }
    if (surfaces.isEmpty()) {
      return "client-only";
    }
    if ((clientOnlyClasses.isEmpty() && !hasLwjgl) || hasBaseModMp) {
      return "server-capable";
    }
    return "client-only";
  }

  String sideDetail() {
    if (ModSurfaceB173Corpus.NS_INTERMEDIARY.equals(entry.namespace)) {
      return "babric-intermediary-universal";
    }
    if (ModSurfaceB173Corpus.NS_SERVER.equals(entry.namespace)) {
      return "dedicated-server-obf";
    }
    if (surfaces.isEmpty()) {
      return "mod-api-glue-no-vanilla-refs";
    }
    if (clientOnlyClasses.isEmpty() && !hasLwjgl) {
      return vanillaOverwrites > 0 ? "pure-shared-jarmod-patch" : "pure-shared-mod";
    }
    if (hasBaseModMp) {
      return "modloadermp-client-mp-capable";
    }
    if (sharedClasses.size() <= 3 && (hasClientUiOrRender || hasLwjgl)) {
      return "pure-client-ui-render";
    }
    return vanillaOverwrites > 0 ? "client-jarmod-sp" : "sp-gameplay-coupled-client";
  }

  void classifyClass(String namedCls, ModSurfaceB173Index index) {
    boolean inSrv = index.serverNamedClasses.contains(namedCls);
    boolean inCli = index.clientNamedClasses.contains(namedCls);
    String simple = namedCls.substring(namedCls.lastIndexOf('/') + 1);
    if (inSrv && inCli) {
      sharedClasses.add(simple);
    } else if (inCli) {
      clientOnlyClasses.add(simple);
      if (simple.startsWith("Gui") || simple.startsWith("Render") || simple.startsWith("Model")
          || "Tessellator".equals(simple) || "FontRenderer".equals(simple)
          || (simple.startsWith("Entity") && simple.endsWith("FX"))) {
        hasClientUiOrRender = true;
      }
    } else if (inSrv) {
      serverOnlyClasses.add(simple);
    }
  }

  void inspectLoadersAndLwjgl(Map<String, ClassNode> nodes) {
    for (ClassNode cn : nodes.values()) {
      if ("BaseMod".equals(cn.superName)) {
        hasBaseMod = true;
      } else if ("BaseModMp".equals(cn.superName)) {
        hasBaseModMp = true;
      }
      if (cn.methods == null) {
        continue;
      }
      for (MethodNode mn : cn.methods) {
        if (mn.instructions == null) {
          continue;
        }
        for (AbstractInsnNode insn = mn.instructions.getFirst();
            insn != null; insn = insn.getNext()) {
          if (insn instanceof MethodInsnNode) {
            String owner = ((MethodInsnNode) insn).owner;
            if (owner.startsWith("org/lwjgl/")) {
              hasLwjgl = true;
            } else if ("ModLoaderMp".equals(owner) || "Packet230ModLoader".equals(owner)) {
              hasBaseModMp = true;
            }
          } else if (insn instanceof FieldInsnNode
              && ((FieldInsnNode) insn).owner.startsWith("org/lwjgl/")) {
            hasLwjgl = true;
          }
        }
      }
    }
  }
}
