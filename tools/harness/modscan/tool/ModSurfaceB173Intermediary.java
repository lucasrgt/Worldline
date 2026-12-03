import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Babric intermediary ({@code net/minecraft/class_N}, {@code method_N}, {@code field_N}) and
 * Ornithe Calamus gen2 intermediary ({@code net/minecraft/unmapped/C_N}, {@code m_N}, {@code f_N})
 * to canonical Beta 1.7.3 RetroMCP symbol bridge across both official client and server JARs,
 * unifying RetroMCP's split client/server member names. The two namespaces use disjoint names,
 * so one bridge holds both.
 */
final class ModSurfaceB173Intermediary {
  final Map<String, String> interToNamed = new HashMap<String, String>();
  final Map<String, List<String>> interSupers = new HashMap<String, List<String>>();
  final Map<String, Map<String, String>> interMembers = new HashMap<String, Map<String, String>>();
  final Map<String, Map<String, String>> interByName = new HashMap<String, Map<String, String>>();
  final Map<String, List<String>> bridgeSupers = new HashMap<String, List<String>>();
  final Set<String> serverCanonicalSurfaces = new HashSet<String>();
  final Map<String, String> serverSurfaceToCanonical = new HashMap<String, String>();

  ModSurfaceB173Intermediary(
      List<Path> intermediaryJars, TinyMappings mappings,
      Map<String, ClassNode> clientJar, Map<String, ClassNode> serverJar,
      Map<String, Set<String>> clientMembers, Map<String, Set<String>> serverMembers)
      throws IOException {
    for (Path jar : intermediaryJars) {
      load(jar, mappings, clientJar, serverJar, clientMembers, serverMembers);
    }
  }

  String canonicalizeServerSurface(String serverSurface) {
    String mapped = serverSurfaceToCanonical.get(serverSurface);
    return mapped != null ? mapped : serverSurface;
  }

  String findDeclaringSurface(String startClass, String rawKey) {
    return lookupHierarchy(startClass, rawKey, interMembers);
  }

  String findByName(String startClass, String kindPrefix, String memberName) {
    return lookupHierarchy(startClass, kindPrefix + memberName, interByName);
  }

  private String lookupHierarchy(
      String startClass, String key, Map<String, Map<String, String>> table) {
    Deque<String> queue = new ArrayDeque<String>();
    Set<String> seen = new HashSet<String>();
    queue.add(startClass);
    while (!queue.isEmpty()) {
      String cur = queue.poll();
      if (!seen.add(cur)) {
        continue;
      }
      Map<String, String> mems = table.get(cur);
      if (mems != null && mems.containsKey(key)) {
        return mems.get(key);
      }
      if (interSupers.containsKey(cur)) {
        queue.addAll(interSupers.get(cur));
      }
      if (bridgeSupers.containsKey(cur)) {
        queue.addAll(bridgeSupers.get(cur));
      }
    }
    return null;
  }

  private void load(
      Path jarPath, TinyMappings mappings,
      Map<String, ClassNode> clientJar, Map<String, ClassNode> serverJar,
      Map<String, Set<String>> clientMembers, Map<String, Set<String>> serverMembers)
      throws IOException {
    List<String> lines = readTinyLines(jarPath);
    Map<String, String> interToCli = new HashMap<String, String>();
    Map<String, String> interToSrv = new HashMap<String, String>();
    Map<String, String> cliToInter = new HashMap<String, String>();
    Map<String, String> srvToInter = new HashMap<String, String>();
    for (int i = 1; i < lines.size(); i++) {
      String[] p = lines.get(i).split("\t", -1);
      if (!"c".equals(p[0]) || p.length < 3) {
        continue;
      }
      if (clientJar.containsKey(p[2])) {
        interToCli.put(p[1], p[2]);
        cliToInter.put(p[2], p[1]);
        interToNamed.put(p[1], ModSurface125Index.mapOrSelf(mappings.clientToNamed, p[2]));
      }
      if (p.length > 3 && serverJar.containsKey(p[3])) {
        interToSrv.put(p[1], p[3]);
        srvToInter.put(p[3], p[1]);
        if (!interToNamed.containsKey(p[1])) {
          interToNamed.put(p[1], ModSurface125Index.mapOrSelf(mappings.serverToNamed, p[3]));
        }
      }
    }
    populateSupers(clientJar, cliToInter);
    populateSupers(serverJar, srvToInter);
    Set<String> mappedClientObf = new HashSet<String>();
    Set<String> mappedServerObf = new HashSet<String>();
    String curInter = "";
    String curCli = null;
    String curSrv = null;
    for (int i = 1; i < lines.size(); i++) {
      String[] p = lines.get(i).split("\t", -1);
      if ("c".equals(p[0]) && p.length >= 2) {
        curInter = p[1];
        curCli = interToCli.get(curInter);
        curSrv = interToSrv.get(curInter);
      } else if (p[0].isEmpty() && p.length >= 5 && ("f".equals(p[1]) || "m".equals(p[1]))) {
        processMemberRow(curInter, curCli, curSrv, p[1], p[2], p[3], p[4],
            p.length > 5 ? p[5] : "", interToCli, interToSrv, mappings,
            clientJar, serverJar, clientMembers, serverMembers, mappedClientObf, mappedServerObf);
      }
    }
    populateUnmapped(clientJar, cliToInter, mappings, true, mappedClientObf);
    populateUnmapped(serverJar, srvToInter, mappings, false, mappedServerObf);
  }

  private void processMemberRow(
      String curInter, String curCli, String curSrv, String kind,
      String interDesc, String interName, String cliName, String srvName,
      Map<String, String> interToCli, Map<String, String> interToSrv,
      TinyMappings mappings, Map<String, ClassNode> clientJar, Map<String, ClassNode> serverJar,
      Map<String, Set<String>> clientMembers, Map<String, Set<String>> serverMembers,
      Set<String> mappedClientObf, Set<String> mappedServerObf) {
    String namedCls = interToNamed.get(curInter);
    if (namedCls == null) {
      return;
    }
    String cliSurf = matchSide(namedCls, curCli, kind, cliName, interDesc, interToCli,
        clientJar, clientMembers, mappings.clientToNamed, mappings.clientFieldToNamed,
        mappings.clientMethodToNamed, mappedClientObf);
    String srvSurf = matchSide(namedCls, curSrv, kind, srvName, interDesc, interToSrv,
        serverJar, serverMembers, mappings.serverToNamed, mappings.serverFieldToNamed,
        mappings.serverMethodToNamed, mappedServerObf);
    String canonical = cliSurf != null ? cliSurf : srvSurf;
    if (canonical == null) {
      return;
    }
    if (srvSurf != null) {
      serverCanonicalSurfaces.add(canonical);
      if (!srvSurf.equals(canonical)) {
        serverSurfaceToCanonical.put(srvSurf, canonical);
      }
    }
    putMap(interMembers, curInter, kind + ":" + interName + ":" + interDesc, canonical);
    putMap(interByName, curInter, kind + ":" + interName, canonical);
  }

  private static String matchSide(
      String namedCls, String obfCls, String kind, String obfName, String interDesc,
      Map<String, String> interToObf, Map<String, ClassNode> jar,
      Map<String, Set<String>> rawMembers, Map<String, String> c2n,
      Map<String, String> f2n, Map<String, String> m2n, Set<String> seenObf) {
    if (obfCls == null || obfName.isEmpty()) {
      return null;
    }
    String obfDesc = TinyMappings.remapDescriptor(interDesc, interToObf);
    Set<String> mems = rawMembers.get(obfCls);
    if (mems == null || !mems.contains(kind + ":" + obfName + ":" + obfDesc)) {
      return null;
    }
    seenObf.add(obfCls + "#" + kind + ":" + obfName + ":" + obfDesc);
    return formatNamed(namedCls, obfCls, kind, obfName, obfDesc, jar, c2n, f2n, m2n);
  }

  private static String formatNamed(
      String namedCls, String obfCls, String kind, String obfName, String obfDesc,
      Map<String, ClassNode> jar, Map<String, String> c2n,
      Map<String, String> f2n, Map<String, String> m2n) {
    String mem = "f".equals(kind)
        ? ModSurface125Index.mapOrSelf(f2n, obfCls + "#" + obfName + ":" + obfDesc, obfName)
        : EraJarIndex.resolveMethodName(obfCls, obfName, obfDesc, jar, m2n);
    return namedCls + "#" + mem + ":" + TinyMappings.remapDescriptor(obfDesc, c2n);
  }

  private void populateUnmapped(
      Map<String, ClassNode> jar, Map<String, String> obfToInter,
      TinyMappings mappings, boolean client, Set<String> mappedObf) {
    Map<String, String> c2n = client ? mappings.clientToNamed : mappings.serverToNamed;
    Map<String, String> f2n = client ? mappings.clientFieldToNamed : mappings.serverFieldToNamed;
    Map<String, String> m2n = client ? mappings.clientMethodToNamed : mappings.serverMethodToNamed;
    for (ClassNode cn : jar.values()) {
      String interCls = obfToInter.get(cn.name);
      if (interCls == null) {
        continue;
      }
      String namedCls = ModSurface125Index.mapOrSelf(c2n, cn.name);
      if (cn.methods != null) {
        for (MethodNode mn : cn.methods) {
          if (!mappedObf.contains(cn.name + "#m:" + mn.name + ":" + mn.desc)) {
            registerUnmapped(interCls, "m", mn.name, mn.desc,
                formatNamed(namedCls, cn.name, "m", mn.name, mn.desc, jar, c2n, f2n, m2n),
                obfToInter, client);
          }
        }
      }
      if (cn.fields != null) {
        for (FieldNode fn : cn.fields) {
          if (!mappedObf.contains(cn.name + "#f:" + fn.name + ":" + fn.desc)) {
            registerUnmapped(interCls, "f", fn.name, fn.desc,
                formatNamed(namedCls, cn.name, "f", fn.name, fn.desc, jar, c2n, f2n, m2n),
                obfToInter, client);
          }
        }
      }
    }
  }

  private void registerUnmapped(
      String interCls, String kind, String name, String desc, String surf,
      Map<String, String> obfToInter, boolean client) {
    if (!client) {
      serverCanonicalSurfaces.add(surf);
    }
    String interDesc = TinyMappings.remapDescriptor(desc, obfToInter);
    putMap(interMembers, interCls, kind + ":" + name + ":" + interDesc, surf);
    putMap(interByName, interCls, kind + ":" + name, surf);
  }

  private void populateSupers(Map<String, ClassNode> jar, Map<String, String> obfToInter) {
    for (ClassNode cn : jar.values()) {
      String inter = obfToInter.get(cn.name);
      if (inter == null) {
        continue;
      }
      List<String> list = interSupers.get(inter);
      if (list == null) {
        list = new ArrayList<String>();
        interSupers.put(inter, list);
      }
      if (cn.superName != null) {
        String s = ModSurface125Index.mapOrSelf(obfToInter, cn.superName);
        if (!list.contains(s)) {
          list.add(s);
        }
      }
      if (cn.interfaces != null) {
        for (String iface : cn.interfaces) {
          String si = ModSurface125Index.mapOrSelf(obfToInter, iface);
          if (!list.contains(si)) {
            list.add(si);
          }
        }
      }
    }
  }

  private static void putMap(
      Map<String, Map<String, String>> outer, String cls, String key, String value) {
    Map<String, String> inner = outer.get(cls);
    if (inner == null) {
      inner = new HashMap<String, String>();
      outer.put(cls, inner);
    }
    if (!inner.containsKey(key)) {
      inner.put(key, value);
    }
  }

  private static List<String> readTinyLines(Path jarPath) throws IOException {
    try (ZipFile zip = new ZipFile(jarPath.toFile(), StandardCharsets.UTF_8)) {
      ZipEntry entry = zip.getEntry("mappings/mappings.tiny");
      if (entry == null) {
        return Collections.emptyList();
      }
      ByteArrayOutputStream baos = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      try (InputStream in = zip.getInputStream(entry)) {
        int n;
        while ((n = in.read(buf)) >= 0) {
          baos.write(buf, 0, n);
        }
      }
      List<String> lines = new ArrayList<String>();
      Collections.addAll(lines, new String(baos.toByteArray(), StandardCharsets.UTF_8).split("\\r?\\n"));
      return lines;
    }
  }
}
