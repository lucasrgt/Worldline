import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Correlates official b1.7.3 client and server JAR classes and fields with Calamus gen2,
 * Feather gen2, and Babric intermediary (all CC0-1.0).
 */
public final class LintMappings {
    static final String CLIENT_JAR = "local/artifacts/minecraft-b1.7.3-client.jar";
    static final String SERVER_JAR = "local/artifacts/minecraft-b1.7.3-server.jar";
    static final String CALAMUS_JAR =
            "local/mappings/calamus-intermediary-gen2-b1.7.3-v2.jar";
    static final String FEATHER_JAR =
            "local/mappings/feather-gen2-b1.7.3-build.2-v2.jar";
    static final String BABRIC_JAR = "local/mods/"
            + "c042865157f4c6adb957b7b191b757419542d8cabbf5b1971125cc19d4566d15/"
            + "intermediary-upstream-b1.7.3-v2.jar";

    public record ClassRec(
            String key,
            String side,
            String clientObf,
            String serverObf,
            String calamus,
            String babric,
            String feather,
            String superClient,
            String superServer,
            String interfaces,
            int flags) { }

    public record MemberRec(
            String sortKey,
            String side,
            String owner,
            String clientObf,
            String serverObf,
            String desc,
            String calamus,
            String babric,
            String feather,
            int flags) { }

    public record IndexData(
            Map<String, String> digests,
            Map<String, ClassRec> classes,
            Map<String, MemberRec> fields,
            Map<String, MemberRec> methods,
            Map<String, LintClassReader.ClassDecl> clientJar,
            Map<String, LintClassReader.ClassDecl> serverJar,
            LintTinyMap.ThreeCol calamus,
            LintTinyMap.ThreeCol babric) { }

    private LintMappings() { }

    public static IndexData load(Path root) throws Exception {
        Path cliPath = root.resolve(CLIENT_JAR);
        Path srvPath = root.resolve(SERVER_JAR);
        Path calPath = root.resolve(CALAMUS_JAR);
        Path feaPath = root.resolve(FEATHER_JAR);
        Path babPath = root.resolve(BABRIC_JAR);

        Map<String, String> digests = new TreeMap<>();
        digests.put("client-jar-sha256", HexDigest.sha256Hex(Files.readAllBytes(cliPath)));
        digests.put("server-jar-sha256", HexDigest.sha256Hex(Files.readAllBytes(srvPath)));
        digests.put("calamus-sha256", HexDigest.sha256Hex(Files.readAllBytes(calPath)));
        digests.put("feather-sha256", HexDigest.sha256Hex(Files.readAllBytes(feaPath)));
        digests.put("babric-sha256", HexDigest.sha256Hex(Files.readAllBytes(babPath)));

        var clientJar = LintClassReader.readJar(cliPath);
        var serverJar = LintClassReader.readJar(srvPath);
        var calamus = LintTinyMap.loadThreeCol(calPath, false, clientJar, serverJar);
        var babric = LintTinyMap.loadThreeCol(babPath, true, clientJar, serverJar);
        var feather = LintTinyMap.loadTwoCol(feaPath);

        Map<String, ClassRec> classes = buildClasses(
                clientJar, serverJar, calamus, babric, feather);
        Map<String, MemberRec> fields = buildFields(
                clientJar, serverJar, calamus, babric, feather);
        Map<String, MemberRec> methods = LintMethodLookup.buildMethods(
                clientJar, serverJar, calamus, babric, feather);
        return new IndexData(digests, classes, fields, methods,
                clientJar, serverJar, calamus, babric);
    }

    private static Map<String, ClassRec> buildClasses(
            Map<String, LintClassReader.ClassDecl> clientJar,
            Map<String, LintClassReader.ClassDecl> serverJar,
            LintTinyMap.ThreeCol cal,
            LintTinyMap.ThreeCol bab,
            LintTinyMap.TwoCol fea) {
        Map<String, ClassRec> out = new TreeMap<>();
        Set<String> allCal = new TreeSet<>(cal.intermToClient().keySet());
        allCal.addAll(cal.intermToServer().keySet());
        for (String cName : allCal) {
            String cli = cal.intermToClient().getOrDefault(cName, "-");
            String srv = cal.intermToServer().getOrDefault(cName, "-");
            var cd = clientJar.get(cli);
            var sd = serverJar.get(srv);
            String side = (cd != null && sd != null) ? "both" : (cd != null ? "client" : "server");
            String babName = firstNonEmpty(
                    bab.clientToInterm().get(cli), bab.serverToInterm().get(srv), "-");
            String feaName = fea.classes().getOrDefault(cName, "-");
            int flags = (cd != null ? cd.flags() : 0) | (sd != null ? sd.flags() : 0);
            out.put(cName, new ClassRec(
                    cName, side, cli, srv, cName, babName, feaName,
                    remapSuper(cd, cal.clientToInterm()),
                    remapSuper(sd, cal.serverToInterm()),
                    collectIfaces(cd, sd, cal), flags));
        }
        for (var entry : clientJar.entrySet()) {
            String cli = entry.getKey();
            if (cal.clientToInterm().containsKey(cli)) {
                continue;
            }
            var cd = entry.getValue();
            String sup = cd.superName() == null ? "-" : cd.superName();
            String ifaces = cd.interfaces().isEmpty() ? "-" : String.join(",", cd.interfaces());
            out.put("client:" + cli, new ClassRec(
                    "client:" + cli, "client", cli, "-", "-", "-", "-",
                    sup, "-", ifaces, cd.flags()));
        }
        return out;
    }

    private static Map<String, MemberRec> buildFields(
            Map<String, LintClassReader.ClassDecl> clientJar,
            Map<String, LintClassReader.ClassDecl> serverJar,
            LintTinyMap.ThreeCol cal,
            LintTinyMap.ThreeCol bab,
            LintTinyMap.TwoCol fea) {
        Map<String, MemberRec> out = new TreeMap<>();
        addSideFields(true, clientJar, cal, bab, fea, out);
        addSideFields(false, serverJar, cal, bab, fea, out);
        return out;
    }

    private static void addSideFields(
            boolean isClient,
            Map<String, LintClassReader.ClassDecl> jar,
            LintTinyMap.ThreeCol cal,
            LintTinyMap.ThreeCol bab,
            LintTinyMap.TwoCol fea,
            Map<String, MemberRec> out) {
        var clsMap = isClient ? cal.clientToInterm() : cal.serverToInterm();
        var calFlds = isClient ? cal.clientFields() : cal.serverFields();
        var babFlds = isClient ? bab.clientFields() : bab.serverFields();
        for (var entry : jar.entrySet()) {
            String obfCls = entry.getKey();
            String ownerCal = clsMap.get(obfCls);
            if (ownerCal == null) {
                continue;
            }
            for (var fld : entry.getValue().fields()) {
                String fCal = splitMember(calFlds.get(
                        LintTinyMap.memberKey(obfCls, fld.name(), fld.desc())), fld.name());
                String fBab = splitMember(babFlds.get(
                        LintTinyMap.memberKey(obfCls, fld.name(), fld.desc())), fld.name());
                String fFea = fea.fields().getOrDefault(ownerCal + "#" + fCal, "-");
                String descCal = LintTinyMap.remapDesc(fld.desc(), clsMap);
                String key = ownerCal + "|" + fCal + "|" + descCal;
                mergeField(out, isClient, key, ownerCal, fld, descCal, fCal, fBab, fFea);
            }
        }
    }

    private static void mergeField(
            Map<String, MemberRec> out,
            boolean isClient,
            String key,
            String ownerCal,
            LintClassReader.MemberDecl fld,
            String descCal,
            String fCal,
            String fBab,
            String fFea) {
        if (isClient) {
            out.put(key, new MemberRec(key, "client", ownerCal, fld.name(), "-",
                    descCal, fCal, fBab, fFea, fld.flags()));
            return;
        }
        MemberRec prev = out.get(key);
        if (prev != null) {
            String mergedBab = "-".equals(prev.babric()) ? fBab : prev.babric();
            String mergedFea = "-".equals(prev.feather()) ? fFea : prev.feather();
            out.put(key, new MemberRec(key, "both", ownerCal, prev.clientObf(),
                    fld.name(), descCal, fCal, mergedBab, mergedFea,
                    prev.flags() | fld.flags()));
        } else {
            out.put(key, new MemberRec(key, "server", ownerCal, "-",
                    fld.name(), descCal, fCal, fBab, fFea, fld.flags()));
        }
    }

    public static String splitMember(String pair, String fallback) {
        if (pair == null) {
            return fallback;
        }
        int hash = pair.indexOf('#');
        return hash >= 0 ? pair.substring(hash + 1) : pair;
    }

    private static String remapSuper(LintClassReader.ClassDecl decl, Map<String, String> map) {
        if (decl == null || decl.superName() == null) {
            return "-";
        }
        return map.getOrDefault(decl.superName(), decl.superName());
    }

    private static String collectIfaces(
            LintClassReader.ClassDecl cd,
            LintClassReader.ClassDecl sd,
            LintTinyMap.ThreeCol cal) {
        Set<String> ifaces = new TreeSet<>();
        if (cd != null) {
            for (String i : cd.interfaces()) {
                ifaces.add(cal.clientToInterm().getOrDefault(i, i));
            }
        }
        if (sd != null) {
            for (String i : sd.interfaces()) {
                ifaces.add(cal.serverToInterm().getOrDefault(i, i));
            }
        }
        return ifaces.isEmpty() ? "-" : String.join(",", ifaces);
    }

    private static String firstNonEmpty(String a, String b, String fallback) {
        if (a != null && !a.isEmpty()) {
            return a;
        }
        if (b != null && !b.isEmpty()) {
            return b;
        }
        return fallback;
    }
}
