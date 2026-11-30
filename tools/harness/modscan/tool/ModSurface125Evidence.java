import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jdk.internal.org.objectweb.asm.tree.ClassNode;

/**
 * Classifies each vanilla Minecraft 1.2.5 mod-used surface against frozen 1.2.5 evidence
 * (server-simulation JaCoCo table, Protocol 29 wire transcripts, and optional 1.2.5 official
 * client JaCoCo XML report).
 */
final class ModSurface125Evidence {
  private static final Set<String> RENDER_CLASS_PREFIXES = Collections.unmodifiableSet(
      new HashSet<String>(Arrays.asList(
          "ActiveRenderInfo", "ChestItemRenderHelper", "Colorizer", "EffectRenderer",
          "EntityFX", "FontRenderer", "GLAllocation", "Model", "OpenGlHelper", "Render",
          "ScaledResolution", "Tessellator", "Texture", "TileEntityRenderer",
          "TileEntitySpecialRenderer")));

  private static final Set<String> WIRE_CLASSES = Collections.unmodifiableSet(
      new HashSet<String>(Arrays.asList(
          "net/minecraft/src/NetClientHandler",
          "net/minecraft/src/WorldClient",
          "net/minecraft/src/Packet",
          "net/minecraft/src/Packet3Chat",
          "net/minecraft/src/DataWatcher")));

  private static final Set<String> SERVER_COVERED_INTERFACES = Collections.unmodifiableSet(
      new HashSet<String>(Arrays.asList(
          "net/minecraft/src/IBlockAccess",
          "net/minecraft/src/IChunkProvider",
          "net/minecraft/src/ICrafting",
          "net/minecraft/src/IInventory",
          "net/minecraft/src/IMob",
          "net/minecraft/src/IRecipe",
          "net/minecraft/src/ISaveHandler")));

  private static final Set<String> CLIENT_RENDER_METHODS = Collections.unmodifiableSet(
      new HashSet<String>(Arrays.asList(
          "getBlockTexture", "getBlockTextureFromSide", "getBlockTextureFromSideAndMetadata",
          "shouldSideBeRendered", "colorMultiplier", "getBlockColor", "getRenderColor",
          "getRenderBlockPass", "randomDisplayTick", "getBlockBrightness",
          "getMixedBrightnessForBlock", "getIconIndex", "getIconFromDamage",
          "getIconFromDamageForRenderPass", "getColorFromDamage", "requiresMultipleRenderPasses",
          "hasEffect", "getEntityTexture", "getBrightnessForRender", "getShadowSize",
          "isInRangeToRenderDist", "isInRangeToRenderVec3D", "getTexture",
          "renderAsNormalBlock", "getRenderType")));

  private final Set<String> serverCoveredClasses = new HashSet<String>();
  private final Set<String> serverClasses;
  private final Map<String, Set<String>> serverNamedMembers;
  private final Set<String> clientClasses;
  private final Set<String> clientCoveredClasses = new HashSet<String>();
  private final Set<String> clientCoveredMethods = new HashSet<String>();
  private final boolean hasClientCoverage;

  ModSurface125Evidence(
      Path serverCoverageTsv,
      Path clientJacocoXml,
      TinyMappings mappings,
      Map<String, ClassNode> clientJar,
      Map<String, ClassNode> serverJar,
      Map<String, Set<String>> serverNamedMembers) throws IOException {
    this.serverNamedMembers = serverNamedMembers;
    this.serverClasses = new HashSet<String>();
    for (String obf : serverJar.keySet()) {
      String named = mappings.serverToNamed.get(obf);
      this.serverClasses.add(named != null ? named : obf);
    }
    this.clientClasses = new HashSet<String>();
    for (String obf : clientJar.keySet()) {
      String named = mappings.clientToNamed.get(obf);
      this.clientClasses.add(named != null ? named : obf);
    }
    loadServerCoverage(serverCoverageTsv);
    if (clientJacocoXml != null && Files.isRegularFile(clientJacocoXml)) {
      loadClientJacocoXml(clientJacocoXml, mappings, clientJar);
      this.hasClientCoverage = true;
    } else {
      this.hasClientCoverage = false;
    }
  }

  String classify(String surface, String kind) {
    int hash = surface.indexOf('#');
    String cls = hash >= 0 ? surface.substring(0, hash) : surface;
    String memberSpec = hash >= 0 ? surface.substring(hash + 1) : null;
    boolean inServer = serverClasses.contains(cls);
    boolean inClient = clientClasses.contains(cls);
    boolean memberInServer = memberSpec == null ? inServer : memberExistsOnServer(cls, memberSpec);

    if (WIRE_CLASSES.contains(cls) && (!inServer || "net/minecraft/src/Packet3Chat".equals(cls)
        || "net/minecraft/src/Packet".equals(cls)
        || "net/minecraft/src/DataWatcher".equals(cls))) {
      return "covered-wire";
    }
    if (memberInServer && (serverCoveredClasses.contains(cls)
        || SERVER_COVERED_INTERFACES.contains(cls))) {
      return "covered-server";
    }
    if (hasClientCoverage && inClient && isCoveredByClient125(cls, memberSpec, kind)) {
      return "covered-client-1.2.5";
    }
    if (isRenderHook(cls, memberSpec, inServer)) {
      return "uncovered-render-hook";
    }
    if (inClient && !"net/minecraft/src/Packet250CustomPayload".equals(cls)) {
      return "uncovered-client";
    }
    return "uncovered-other";
  }

  private boolean isCoveredByClient125(String cls, String memberSpec, String kind) {
    if (!clientCoveredClasses.contains(cls)) {
      return false;
    }
    if (memberSpec == null || "class".equals(kind) || "field".equals(kind)) {
      return true;
    }
    if ("reflect".equals(kind) && memberSpec.indexOf('(') < 0) {
      return true;
    }
    return clientCoveredMethods.contains(cls + "#" + memberSpec);
  }

  private boolean memberExistsOnServer(String cls, String memberSpec) {
    Set<String> members = serverNamedMembers.get(cls);
    return members != null && members.contains(memberSpec);
  }

  private static boolean isRenderHook(String cls, String memberSpec, boolean inServer) {
    String simple = cls.substring(cls.lastIndexOf('/') + 1);
    if (simple.endsWith("FX") && simple.startsWith("Entity")) {
      return true;
    }
    for (String prefix : RENDER_CLASS_PREFIXES) {
      if (simple.startsWith(prefix)) {
        return true;
      }
    }
    if (memberSpec != null && !inServer) {
      return false;
    }
    if (memberSpec != null) {
      int colon = memberSpec.indexOf(':');
      String name = colon >= 0 ? memberSpec.substring(0, colon) : memberSpec;
      if (CLIENT_RENDER_METHODS.contains(name)) {
        return true;
      }
    }
    return false;
  }

  private void loadServerCoverage(Path tsv) throws IOException {
    if (tsv == null || !Files.isRegularFile(tsv)) {
      return;
    }
    List<String> lines = Files.readAllLines(tsv, StandardCharsets.UTF_8);
    for (String line : lines) {
      if (line.isEmpty() || line.startsWith("#") || line.startsWith("class\t")) {
        continue;
      }
      String[] cols = line.split("\t", -1);
      if (cols.length < 4) {
        continue;
      }
      String official = cols[1];
      String methods = cols[3];
      int slash = methods.indexOf('/');
      if (slash > 0) {
        int covered = Integer.parseInt(methods.substring(0, slash));
        if (covered > 0) {
          serverCoveredClasses.add(official);
        }
      }
    }
  }

  private void loadClientJacocoXml(
      Path xmlPath, TinyMappings mappings, Map<String, ClassNode> clientJar) throws IOException {
    String xml = new String(Files.readAllBytes(xmlPath), StandardCharsets.UTF_8);
    int pos = 0;
    while ((pos = xml.indexOf("<class name=\"", pos)) >= 0) {
      int end = xml.indexOf("</class>", pos);
      if (end < 0) {
        break;
      }
      String body = xml.substring(pos, end);
      String obfCls = attr(body, "name");
      String namedCls = mappings.clientToNamed.get(obfCls);
      if (namedCls == null) {
        namedCls = obfCls;
      }
      if (classInstrCovered(body) > 0) {
        clientCoveredClasses.add(namedCls);
      }
      int mpos = 0;
      while ((mpos = body.indexOf("<method ", mpos)) >= 0) {
        int mend = body.indexOf("</method>", mpos);
        if (mend < 0) {
          break;
        }
        String mbody = body.substring(mpos, mend);
        if (methodInstrCovered(mbody) > 0) {
          String obfName = attr(mbody, "name");
          String obfDesc = attr(mbody, "desc");
          String namedMethod = EraJarIndex.resolveMethodName(
              obfCls, obfName, obfDesc, clientJar, mappings.clientMethodToNamed);
          String namedDesc = TinyMappings.remapDescriptor(obfDesc, mappings.clientToNamed);
          clientCoveredMethods.add(namedCls + "#" + namedMethod + ":" + namedDesc);
        }
        mpos = mend + 9;
      }
      pos = end + 8;
    }
  }

  private static long classInstrCovered(String body) {
    int at = body.lastIndexOf("<counter type=\"INSTRUCTION\"");
    if (at < 0) {
      return 0L;
    }
    int close = body.indexOf("/>", at);
    return Long.parseLong(attr(body.substring(at, close), "covered"));
  }

  private static long methodInstrCovered(String mbody) {
    int at = mbody.indexOf("<counter type=\"INSTRUCTION\"");
    if (at < 0) {
      return 0L;
    }
    int close = mbody.indexOf("/>", at);
    return Long.parseLong(attr(mbody.substring(at, close), "covered"));
  }

  private static String attr(String xmlTag, String name) {
    String key = name + "=\"";
    int start = xmlTag.indexOf(key) + key.length();
    int end = xmlTag.indexOf('"', start);
    return xmlTag.substring(start, end).replace("&lt;", "<").replace("&gt;", ">");
  }
}
