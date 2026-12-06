import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Loads CC0-1.0 Tiny v2 mapping archives (Calamus, Feather, Babric intermediary) cleanly
 * without reading MCP or RetroMCP mappings.
 */
public final class LintTinyMap {
    private LintTinyMap() { }

    public record ThreeCol(
            Map<String, String> clientToInterm,
            Map<String, String> serverToInterm,
            Map<String, String> intermToClient,
            Map<String, String> intermToServer,
            Map<String, String> clientFields,
            Map<String, String> serverFields,
            Map<String, String> clientMethods,
            Map<String, String> serverMethods) { }

    public record TwoCol(
            Map<String, String> classes,
            Map<String, String> fields,
            Map<String, String> methods) { }

    public static List<String> readTinyLines(Path jarPath) throws IOException {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            JarEntry entry = jar.getJarEntry("mappings/mappings.tiny");
            if (entry == null) {
                throw new IllegalArgumentException("Missing mappings/mappings.tiny in " + jarPath);
            }
            try (InputStream in = jar.getInputStream(entry)) {
                String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                return text.lines().toList();
            }
        }
    }

    public static ThreeCol loadThreeCol(
            Path jarPath,
            boolean checkValidSide,
            Map<String, LintClassReader.ClassDecl> clientJar,
            Map<String, LintClassReader.ClassDecl> serverJar) throws IOException {
        List<String> lines = readTinyLines(jarPath);
        Map<String, String> c2i = new HashMap<>();
        Map<String, String> s2i = new HashMap<>();
        Map<String, String> i2c = new HashMap<>();
        Map<String, String> i2s = new HashMap<>();
        parseClasses(lines, checkValidSide, clientJar, serverJar, c2i, s2i, i2c, i2s);

        Map<String, String> cliF = new HashMap<>();
        Map<String, String> srvF = new HashMap<>();
        Map<String, String> cliM = new HashMap<>();
        Map<String, String> srvM = new HashMap<>();
        parseMembers(lines, checkValidSide, i2c, i2s, cliF, srvF, cliM, srvM);
        return new ThreeCol(c2i, s2i, i2c, i2s, cliF, srvF, cliM, srvM);
    }

    private static void parseClasses(
            List<String> lines,
            boolean checkSide,
            Map<String, LintClassReader.ClassDecl> clientJar,
            Map<String, LintClassReader.ClassDecl> serverJar,
            Map<String, String> c2i,
            Map<String, String> s2i,
            Map<String, String> i2c,
            Map<String, String> i2s) {
        for (int idx = 1; idx < lines.size(); idx++) {
            String[] p = lines.get(idx).split("\t", -1);
            if (!"c".equals(p[0]) || p.length < 4) {
                continue;
            }
            String it = p[1];
            String cli = p[2];
            String srv = p[3];
            if (checkSide) {
                if (!cli.isEmpty() && !clientJar.containsKey(cli)) {
                    cli = "";
                }
                if (!srv.isEmpty() && !serverJar.containsKey(srv)) {
                    srv = "";
                }
            }
            if (!cli.isEmpty()) {
                c2i.put(cli, it);
                i2c.put(it, cli);
            }
            if (!srv.isEmpty()) {
                s2i.put(srv, it);
                i2s.put(it, srv);
            }
        }
    }

    private static void parseMembers(
            List<String> lines,
            boolean checkSide,
            Map<String, String> i2c,
            Map<String, String> i2s,
            Map<String, String> cliF,
            Map<String, String> srvF,
            Map<String, String> cliM,
            Map<String, String> srvM) {
        String cur = null;
        for (int idx = 1; idx < lines.size(); idx++) {
            String[] p = lines.get(idx).split("\t", -1);
            if ("c".equals(p[0]) && p.length >= 2) {
                cur = p[1];
                continue;
            }
            if (cur == null || !p[0].isEmpty() || p.length < 6) {
                continue;
            }
            String kind = p[1];
            String descI = p[2];
            String it = p[3];
            String mc = p[4];
            String ms = p[5];
            if (checkSide) {
                if (mc.equals(it) && !ms.equals(it)) {
                    mc = "";
                } else if (ms.equals(it) && !mc.equals(it)) {
                    ms = "";
                }
                if (!i2c.containsKey(cur)) {
                    mc = "";
                }
                if (!i2s.containsKey(cur)) {
                    ms = "";
                }
            }
            recordMember(kind, cur, descI, it, mc, ms, i2c, i2s, cliF, srvF, cliM, srvM);
        }
    }

    private static void recordMember(
            String kind,
            String cur,
            String descI,
            String it,
            String mc,
            String ms,
            Map<String, String> i2c,
            Map<String, String> i2s,
            Map<String, String> cliF,
            Map<String, String> srvF,
            Map<String, String> cliM,
            Map<String, String> srvM) {
        if ("f".equals(kind)) {
            if (!mc.isEmpty() && i2c.containsKey(cur)) {
                cliF.put(memberKey(i2c.get(cur), mc, remapDesc(descI, i2c)), cur + "#" + it);
            }
            if (!ms.isEmpty() && i2s.containsKey(cur)) {
                srvF.put(memberKey(i2s.get(cur), ms, remapDesc(descI, i2s)), cur + "#" + it);
            }
        } else if ("m".equals(kind)) {
            if (!mc.isEmpty() && i2c.containsKey(cur)) {
                cliM.put(memberKey(i2c.get(cur), mc, remapDesc(descI, i2c)), cur + "#" + it);
            }
            if (!ms.isEmpty() && i2s.containsKey(cur)) {
                srvM.put(memberKey(i2s.get(cur), ms, remapDesc(descI, i2s)), cur + "#" + it);
            }
        }
    }

    public static TwoCol loadTwoCol(Path jarPath) throws IOException {
        List<String> lines = readTinyLines(jarPath);
        Map<String, String> cls = new HashMap<>();
        Map<String, String> flds = new HashMap<>();
        Map<String, String> mths = new HashMap<>();
        String cur = null;
        for (int idx = 1; idx < lines.size(); idx++) {
            String[] p = lines.get(idx).split("\t", -1);
            if ("c".equals(p[0]) && p.length >= 3) {
                cur = p[1];
                cls.put(cur, p[2]);
            } else if (cur != null && p[0].isEmpty() && p.length >= 5) {
                if ("f".equals(p[1])) {
                    flds.put(cur + "#" + p[3], p[4]);
                } else if ("m".equals(p[1])) {
                    mths.put(cur + "#" + p[3], p[4]);
                }
            }
        }
        return new TwoCol(cls, flds, mths);
    }

    public static String memberKey(String owner, String name, String desc) {
        return owner + "|" + name + "|" + desc;
    }

    public static String remapDesc(String desc, Map<String, String> classMap) {
        StringBuilder out = new StringBuilder(desc.length());
        int i = 0;
        while (i < desc.length()) {
            char ch = desc.charAt(i);
            if (ch == 'L') {
                int end = desc.indexOf(';', i);
                if (end < 0) {
                    out.append(desc.substring(i));
                    break;
                }
                String cls = desc.substring(i + 1, end);
                out.append('L').append(classMap.getOrDefault(cls, cls)).append(';');
                i = end + 1;
            } else {
                out.append(ch);
                i++;
            }
        }
        return out.toString();
    }
}
