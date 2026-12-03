import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parsers for Beta 1.7.3 committed evidence ledgers ({@code coverage.tsv}, {@code unreachable.tsv},
 * {@code census.tsv}, {@code run-loop-census.tsv}, and wire transcripts) used by
 * {@link ModSurfaceB173Evidence}.
 */
final class ModSurfaceB173EvidenceLoaders {
  private static final Pattern HEX_PACKET = Pattern.compile("\\b0x([0-9A-Fa-f]{2})\\b");

  private ModSurfaceB173EvidenceLoaders() {
  }

  static void loadServerCoverage(
      Path tsv, ModSurfaceB173Index index, Set<String> out) throws IOException {
    if (!Files.isRegularFile(tsv)) {
      return;
    }
    for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
      if (line.isEmpty() || line.startsWith("#") || line.startsWith("class\t")) {
        continue;
      }
      String[] c = line.split("\t", -1);
      if (c.length < 4) {
        continue;
      }
      int slash = c[3].indexOf('/');
      if (slash > 0 && Integer.parseInt(c[3].substring(0, slash)) > 0) {
        out.add(ModSurface125Index.mapOrSelf(index.mappings.serverToNamed, c[1]));
      }
    }
  }

  static void loadUnreachable(
      Path tsv,
      ModSurfaceB173Index index,
      Set<String> serverDeadClasses,
      Set<String> serverDeadMethods,
      Set<String> clientDeadClasses,
      Set<String> clientDeadMethods) throws IOException {
    loadUnreachable(tsv, "b1.7.3", index == null ? null : index.inter,
        serverDeadClasses, serverDeadMethods, clientDeadClasses, clientDeadMethods);
  }

  static void loadUnreachable(
      Path tsv,
      String game,
      ModSurfaceB173Intermediary inter,
      Set<String> serverDeadClasses,
      Set<String> serverDeadMethods,
      Set<String> clientDeadClasses,
      Set<String> clientDeadMethods) throws IOException {
    if (tsv == null || !Files.isRegularFile(tsv)) {
      return;
    }
    for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
      if (line.isEmpty() || line.startsWith("#") || line.startsWith("game\t")) {
        continue;
      }
      String[] c = line.split("\t", -1);
      if (c.length < 8 || !game.equals(c[0])) {
        continue;
      }
      boolean server = "server".equals(c[1]);
      if ("class".equals(c[2])) {
        (server ? serverDeadClasses : clientDeadClasses).add(c[4]);
      } else if ("method".equals(c[2]) && c[7].startsWith("dead-method:rta-zero-callers")) {
        String norm = normalizeMethodSurface(c[4]);
        if (server) {
          serverDeadMethods.add(inter != null ? inter.canonicalizeServerSurface(norm) : norm);
        } else {
          clientDeadMethods.add(norm);
        }
      }
    }
  }

  static void loadSubsystemCensus(
      Path tsv,
      Map<String, String> coveredClassDomain,
      Set<String> partialOrUncoveredClasses,
      Map<String, String> coveredMemberDomain) throws IOException {
    if (!Files.isRegularFile(tsv)) {
      return;
    }
    for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
      if (line.isEmpty() || line.startsWith("#") || line.startsWith("subsystem\t")) {
        continue;
      }
      String[] c = line.split("\t", -1);
      if (c.length < 5) {
        continue;
      }
      String target = stripSuffix(stripSuffix(c[2], "["), "->");
      if (target.indexOf('#') < 0) {
        if ("client-file".equals(c[1])) {
          continue;
        }
        if ("COVERED".equals(c[4])) {
          coveredClassDomain.put(target, c[3]);
        } else {
          partialOrUncoveredClasses.add(target);
        }
      } else if ("COVERED".equals(c[4])) {
        coveredMemberDomain.put(target, c[3]);
      }
    }
  }

  static void loadRunLoopCensus(
      Path tsv,
      Set<String> clientMembers,
      Set<String> renderMembers,
      Set<String> clientClasses,
      Set<String> renderClasses) throws IOException {
    if (!Files.isRegularFile(tsv)) {
      return;
    }
    for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
      if (line.isEmpty() || line.startsWith("#") || line.startsWith("loop\t")) {
        continue;
      }
      String[] c = line.split("\t", -1);
      if (c.length < 6) {
        continue;
      }
      boolean cliRep = c[3].startsWith("replayed") || c[5].startsWith("replayed");
      boolean renRep = c[4].startsWith("replayed");
      if (!cliRep && !renRep) {
        continue;
      }
      String call = c[1];
      if ("boundary".equals(c[0])) {
        int slash = call.indexOf('/');
        int dot = slash > 0 ? call.lastIndexOf('.', slash) : -1;
        if (dot > 0) {
          recordLoop(expandClass(call.substring(0, dot)), call.substring(dot + 1, slash),
              cliRep, renRep, clientMembers, renderMembers, clientClasses, renderClasses);
        }
      } else if (call.startsWith("put ")) {
        String raw = call.substring(4);
        int dot = raw.lastIndexOf('.');
        if (dot > 0) {
          recordLoop(expandClass(raw.substring(0, dot)), raw.substring(dot + 1),
              cliRep, renRep, clientMembers, renderMembers, clientClasses, renderClasses);
        }
      } else {
        int lp = call.indexOf('(');
        int dot = lp > 0 ? call.lastIndexOf('.', lp) : -1;
        if (dot > 0) {
          String cls = expandClass(call.substring(0, dot));
          String spec = call.substring(dot + 1, lp) + ":" + expandDesc(call.substring(lp));
          recordLoop(cls, spec, cliRep, renRep,
              clientMembers, renderMembers, clientClasses, renderClasses);
        }
      }
    }
  }

  static void loadWirePackets(
      Path trace, ModSurfaceB173Index index, Set<String> out) throws IOException {
    if (!Files.isRegularFile(trace)) {
      return;
    }
    for (String line : Files.readAllLines(trace, StandardCharsets.UTF_8)) {
      if (!line.startsWith("C2S ") && !line.startsWith("S2C ")) {
        continue;
      }
      Matcher m = HEX_PACKET.matcher(line);
      if (m.find()) {
        String pkt = index.packetIdToNamed.get(Integer.valueOf(Integer.parseInt(m.group(1), 16)));
        if (pkt != null) {
          out.add(pkt);
        }
      }
    }
  }

  private static void recordLoop(
      String cls, String spec, boolean cliRep, boolean renRep,
      Set<String> clientMembers, Set<String> renderMembers,
      Set<String> clientClasses, Set<String> renderClasses) {
    if (cliRep) {
      clientMembers.add(cls + "#" + spec);
      clientClasses.add(cls);
    }
    if (renRep) {
      renderMembers.add(cls + "#" + spec);
      renderClasses.add(cls);
    }
  }

  private static String stripSuffix(String text, String marker) {
    int idx = text.indexOf(marker);
    return idx >= 0 ? text.substring(0, idx) : text;
  }

  private static String normalizeMethodSurface(String raw) {
    int lp = raw.indexOf('(');
    return lp > 0 && raw.charAt(lp - 1) != ':'
        ? raw.substring(0, lp) + ":" + raw.substring(lp) : raw;
  }

  private static String expandClass(String name) {
    if (name.indexOf('/') >= 0) {
      return name;
    }
    return ("Minecraft".equals(name) || "MinecraftApplet".equals(name)
        ? "net/minecraft/client/" : "net/minecraft/src/") + name;
  }

  private static String expandDesc(String desc) {
    if (desc.indexOf('L') < 0) {
      return desc;
    }
    StringBuilder sb = new StringBuilder(desc.length() + 32);
    for (int i = 0; i < desc.length(); i++) {
      char ch = desc.charAt(i);
      if (ch == 'L') {
        int semi = desc.indexOf(';', i);
        if (semi < 0) {
          sb.append(desc.substring(i));
          break;
        }
        sb.append('L').append(expandClass(desc.substring(i + 1, semi))).append(';');
        i = semi;
      } else {
        sb.append(ch);
      }
    }
    return sb.toString();
  }
}
