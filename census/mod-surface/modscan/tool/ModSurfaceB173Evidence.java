import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Classifies every extracted vanilla Beta 1.7.3 mod surface against all committed Beta 1.7.3
 * evidence domains (server-simulation, unreachable ledger, subsystem census, run-loop census,
 * Protocol 14 wire transcripts, connect-mode clientstep, saves, rendering, and worldgen).
 */
final class ModSurfaceB173Evidence {
  private final ModSurfaceB173Index index;
  private final Set<String> serverCoveredClasses = new HashSet<String>();
  private final Set<String> serverDeadClasses = new HashSet<String>();
  private final Set<String> serverDeadMethods = new HashSet<String>();
  private final Set<String> clientDeadClasses = new HashSet<String>();
  private final Set<String> clientDeadMethods = new HashSet<String>();
  private final Set<String> wireCoveredClasses = new HashSet<String>();
  private final Map<String, String> censusCoveredClassDomain = new HashMap<String, String>();
  private final Set<String> censusPartialOrUncoveredClasses = new HashSet<String>();
  private final Map<String, String> censusCoveredMemberDomain = new HashMap<String, String>();
  private final Set<String> runLoopClientMembers = new HashSet<String>();
  private final Set<String> runLoopRenderMembers = new HashSet<String>();
  private final Set<String> runLoopClientClasses = new HashSet<String>();
  private final Set<String> runLoopRenderClasses = new HashSet<String>();
  final ModSurfaceB173Jacoco renderJacoco;
  final ModSurfaceB173Jacoco clientJacoco;

  ModSurfaceB173Evidence(
      Path root, ModSurfaceB173Index index,
      List<Path> renderJacocoXmls, List<Path> clientJacocoXmls)
      throws IOException {
    this.index = index;
    ModSurfaceB173EvidenceLoaders.loadServerCoverage(
        root.resolve("evidence/b1.7.3/vanilla/server-simulation/coverage.tsv"), index, serverCoveredClasses);
    ModSurfaceB173EvidenceLoaders.loadUnreachable(
        root.resolve("tools/harness/subsystems/unreachable.tsv"), index,
        serverDeadClasses, serverDeadMethods, clientDeadClasses, clientDeadMethods);
    ModSurfaceB173EvidenceLoaders.loadSubsystemCensus(
        root.resolve("tools/harness/subsystems/census.tsv"),
        censusCoveredClassDomain, censusPartialOrUncoveredClasses, censusCoveredMemberDomain);
    ModSurfaceB173EvidenceLoaders.loadRunLoopCensus(
        root.resolve("quality/run-loop-census.tsv"),
        runLoopClientMembers, runLoopRenderMembers, runLoopClientClasses, runLoopRenderClasses);
    ModSurfaceB173EvidenceLoaders.loadWirePackets(
        root.resolve("evidence/b1.7.3/vanilla/wire/session.trace"), index, wireCoveredClasses);
    ModSurfaceB173EvidenceLoaders.loadWirePackets(
        root.resolve("evidence/b1.7.3/vanilla/wire/multi/session.trace"),
        index, wireCoveredClasses);
    wireCoveredClasses.addAll(ModSurfaceB173EvidenceSets.WIRE_CORE_CLASSES);
    this.renderJacoco = ModSurfaceB173Jacoco.load(renderJacocoXmls, index);
    this.clientJacoco = ModSurfaceB173Jacoco.load(clientJacocoXmls, index);
  }

  String classify(String surface, String kind) {
    int hash = surface.indexOf('#');
    String cls = hash >= 0 ? surface.substring(0, hash) : surface;
    String memberSpec = hash >= 0 ? surface.substring(hash + 1) : null;
    String memberName = extractMemberName(memberSpec);
    boolean inServer = index.serverNamedClasses.contains(cls);
    boolean inClient = index.clientNamedClasses.contains(cls);
    boolean memberInServer = memberSpec == null
        ? inServer : memberExistsOnServer(cls, surface, memberSpec);

    boolean serverMethodDead = memberSpec != null && serverDeadMethods.contains(surface);
    if (memberInServer && !serverMethodDead && !isServerSideRenderHook(memberName)
        && (serverCoveredClasses.contains(cls)
            || ModSurfaceB173EvidenceSets.SERVER_COVERED_INTERFACES.contains(cls))) {
      return "covered-server";
    }
    if (wireCoveredClasses.contains(cls) && (!inServer || cls.contains("/Packet")
        || "net/minecraft/src/DataWatcher".equals(cls)
        || "net/minecraft/src/NetHandler".equals(cls))) {
      return "covered-wire";
    }
    if (ModSurfaceB173EvidenceSets.SAVES_CLASSES.contains(cls) && !serverMethodDead) {
      return "covered-saves";
    }
    String byJacoco = classifyByJacoco(cls, memberSpec, memberName, kind, inServer, inClient);
    if (byJacoco != null) {
      return byJacoco;
    }
    if (memberSpec != null) {
      String byMember = classifyCoveredMember(surface, cls, memberName);
      if (byMember != null) {
        return byMember;
      }
    }
    String byClass = classifyCoveredClassOrField(cls, memberSpec, kind);
    if (byClass != null) {
      return byClass;
    }
    return classifyUncovered(surface, cls, memberName, inServer, inClient,
        memberInServer, serverMethodDead);
  }

  private String classifyByJacoco(
      String cls, String memberSpec, String memberName, String kind,
      boolean inServer, boolean inClient) {
    if (!inClient) {
      return null;
    }
    boolean renderHit = isCoveredByJacoco(renderJacoco, cls, memberSpec, kind);
    boolean clientHit = isCoveredByJacoco(clientJacoco, cls, memberSpec, kind);
    if (!renderHit && !clientHit) {
      return null;
    }
    if (isRenderHook(cls, memberName, inServer)) {
      return renderHit ? "covered-render" : "covered-client";
    }
    return clientHit ? "covered-client" : "covered-render";
  }

  private static boolean isCoveredByJacoco(
      ModSurfaceB173Jacoco jacoco, String cls, String memberSpec, String kind) {
    if (jacoco == null || !jacoco.coveredClasses.contains(cls)) {
      return false;
    }
    if (memberSpec == null || "class".equals(kind) || "field".equals(kind)) {
      return true;
    }
    if ("reflect".equals(kind) && memberSpec.indexOf('(') < 0) {
      return true;
    }
    return jacoco.coveredMethods.contains(cls + "#" + memberSpec);
  }

  private String classifyCoveredMember(String surface, String cls, String memberName) {
    if (clientDeadClasses.contains(cls) || clientDeadMethods.contains(surface)) {
      return null;
    }
    if (runLoopClientMembers.contains(surface)
        || runLoopClientMembers.contains(cls + "#" + memberName)) {
      return "covered-client";
    }
    if (runLoopRenderMembers.contains(surface)
        || runLoopRenderMembers.contains(cls + "#" + memberName)) {
      return "covered-render";
    }
    String memDomain = censusCoveredMemberDomain.get(cls + "#" + memberName);
    return memDomain != null ? domainToStatus(memDomain) : null;
  }

  private String classifyCoveredClassOrField(String cls, String memberSpec, String kind) {
    boolean isClassOrField = "class".equals(kind) || "field".equals(kind)
        || ("reflect".equals(kind) && memberSpec != null && memberSpec.indexOf('(') < 0);
    if (!isClassOrField || censusPartialOrUncoveredClasses.contains(cls)
        || clientDeadClasses.contains(cls)) {
      return null;
    }
    String clsDomain = censusCoveredClassDomain.get(cls);
    if (clsDomain != null) {
      return domainToStatus(clsDomain);
    }
    if (ModSurfaceB173EvidenceSets.CLIENT_PROVEN_CLASSES.contains(cls)
        || ("class".equals(kind) && runLoopClientClasses.contains(cls))) {
      return "covered-client";
    }
    if (ModSurfaceB173EvidenceSets.RENDER_PROVEN_CLASSES.contains(cls)
        || ("class".equals(kind) && runLoopRenderClasses.contains(cls))) {
      return "covered-render";
    }
    return null;
  }

  private String classifyUncovered(
      String surface, String cls, String memberName,
      boolean inServer, boolean inClient, boolean memberInServer, boolean serverMethodDead) {
    boolean clientDead = !inClient || clientDeadClasses.contains(cls)
        || (memberName != null && clientDeadMethods.contains(surface));
    boolean serverDead = !inServer || !memberInServer
        || serverDeadClasses.contains(cls) || serverMethodDead;
    if ((serverDeadClasses.contains(cls) && (!inClient || clientDeadClasses.contains(cls)))
        || (clientDeadClasses.contains(cls) && !inServer)
        || (memberName != null && clientDead && serverDead)) {
      return "uncovered-unreachable-vanilla";
    }
    if (isRenderHook(cls, memberName, inServer)) {
      return "uncovered-render-hook";
    }
    if (inClient && (!inServer || !memberInServer)) {
      return "uncovered-client";
    }
    if (inServer && !serverCoveredClasses.contains(cls)) {
      return "uncovered-server";
    }
    if (serverMethodDead) {
      return inClient && !clientDeadMethods.contains(surface)
          ? "uncovered-client" : "uncovered-unreachable-vanilla";
    }
    return "uncovered-other";
  }

  String explain(String surface, String kind) {
    int hash = surface.indexOf('#');
    String cls = hash >= 0 ? surface.substring(0, hash) : surface;
    String memberSpec = hash >= 0 ? surface.substring(hash + 1) : null;
    String status = classify(surface, kind);
    StringBuilder out = new StringBuilder(status);
    if (isCoveredByJacoco(renderJacoco, cls, memberSpec, kind)) {
      out.append(";jacoco-render");
    }
    if (isCoveredByJacoco(clientJacoco, cls, memberSpec, kind)) {
      out.append(";jacoco-client");
    }
    if (serverDeadClasses.contains(cls) || clientDeadClasses.contains(cls)) {
      out.append(";unreachable-class");
    } else if (memberSpec != null
        && (serverDeadMethods.contains(surface) || clientDeadMethods.contains(surface))) {
      out.append(";unreachable-method-vanilla");
    } else if (censusPartialOrUncoveredClasses.contains(cls)) {
      out.append(";census-partial-or-uncovered");
    }
    return out.toString();
  }

  private boolean memberExistsOnServer(String cls, String fullSurface, String memberSpec) {
    if (index.inter.serverCanonicalSurfaces.contains(fullSurface)) {
      return true;
    }
    Set<String> mems = index.serverNamedMembers.get(cls);
    return mems != null && mems.contains(memberSpec);
  }

  private static String domainToStatus(String domain) {
    if ("rendering".equals(domain)) {
      return "covered-render";
    }
    if ("saves".equals(domain)) {
      return "covered-saves";
    }
    if ("protocol".equals(domain)) {
      return "covered-wire";
    }
    return "server-simulation".equals(domain) ? "covered-server" : "covered-client";
  }

  private static boolean isServerSideRenderHook(String memberName) {
    return memberName != null && ModSurfaceB173EvidenceSets.CLIENT_RENDER_METHODS.contains(memberName);
  }

  private static boolean isRenderHook(String cls, String memberName, boolean inServer) {
    String simple = cls.substring(cls.lastIndexOf('/') + 1);
    if (simple.endsWith("FX") && simple.startsWith("Entity")) {
      return true;
    }
    for (String prefix : ModSurfaceB173EvidenceSets.RENDER_CLASS_PREFIXES) {
      if (simple.startsWith(prefix)) {
        return true;
      }
    }
    return memberName != null && inServer
        && ModSurfaceB173EvidenceSets.CLIENT_RENDER_METHODS.contains(memberName);
  }

  private static String extractMemberName(String memberSpec) {
    if (memberSpec == null) {
      return null;
    }
    int colon = memberSpec.indexOf(':');
    return colon >= 0 ? memberSpec.substring(0, colon) : memberSpec;
  }
}
