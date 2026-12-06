import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;

/**
 * Builds merged client/server method records and resolves inherited intermediary names via the
 * class/interface hierarchy in official b1.7.3 JARs.
 */
public final class LintMethodLookup {
    private LintMethodLookup() { }

    public static Map<String, LintMappings.MemberRec> buildMethods(
            Map<String, LintClassReader.ClassDecl> clientJar,
            Map<String, LintClassReader.ClassDecl> serverJar,
            LintTinyMap.ThreeCol cal,
            LintTinyMap.ThreeCol bab,
            LintTinyMap.TwoCol fea) {
        Map<String, LintMappings.MemberRec> out = new TreeMap<>();
        addSideMethods(true, clientJar, cal, bab, fea, out);
        addSideMethods(false, serverJar, cal, bab, fea, out);
        return out;
    }

    private static void addSideMethods(
            boolean isClient,
            Map<String, LintClassReader.ClassDecl> jar,
            LintTinyMap.ThreeCol cal,
            LintTinyMap.ThreeCol bab,
            LintTinyMap.TwoCol fea,
            Map<String, LintMappings.MemberRec> out) {
        var clsMap = isClient ? cal.clientToInterm() : cal.serverToInterm();
        var calMethods = isClient ? cal.clientMethods() : cal.serverMethods();
        var babMethods = isClient ? bab.clientMethods() : bab.serverMethods();
        for (var entry : jar.entrySet()) {
            String obfCls = entry.getKey();
            String ownerCal = clsMap.get(obfCls);
            if (ownerCal == null) {
                continue;
            }
            for (var mth : entry.getValue().methods()) {
                String calPair = resolveHier(jar, calMethods, obfCls, mth.name(), mth.desc());
                String babPair = resolveHier(jar, babMethods, obfCls, mth.name(), mth.desc());
                String mCal = LintMappings.splitMember(calPair, mth.name());
                String mBab = LintMappings.splitMember(babPair, mth.name());
                String mFea = lookupFeather(fea, calPair, ownerCal, mCal);
                String descCal = LintTinyMap.remapDesc(mth.desc(), clsMap);
                String key = ownerCal + "|" + mCal + "|" + descCal;
                mergeMethod(out, isClient, key, ownerCal, mth, descCal, mCal, mBab, mFea);
            }
        }
    }

    private static void mergeMethod(
            Map<String, LintMappings.MemberRec> out,
            boolean isClient,
            String key,
            String ownerCal,
            LintClassReader.MemberDecl mth,
            String descCal,
            String mCal,
            String mBab,
            String mFea) {
        if (isClient) {
            out.put(key, new LintMappings.MemberRec(key, "client", ownerCal, mth.name(), "-",
                    descCal, mCal, mBab, mFea, mth.flags()));
            return;
        }
        LintMappings.MemberRec prev = out.get(key);
        if (prev != null) {
            String mergedBab = "-".equals(prev.babric()) ? mBab : prev.babric();
            String mergedFea = "-".equals(prev.feather()) ? mFea : prev.feather();
            out.put(key, new LintMappings.MemberRec(key, "both", ownerCal, prev.clientObf(),
                    mth.name(), descCal, mCal, mergedBab, mergedFea,
                    prev.flags() | mth.flags()));
        } else {
            out.put(key, new LintMappings.MemberRec(key, "server", ownerCal, "-",
                    mth.name(), descCal, mCal, mBab, mFea, mth.flags()));
        }
    }

    public static String resolveHier(
            Map<String, LintClassReader.ClassDecl> jar,
            Map<String, String> map,
            String owner,
            String name,
            String desc) {
        if ("<init>".equals(name) || "<clinit>".equals(name)) {
            return null;
        }
        Queue<String> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        queue.add(owner);
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            if (cur == null || !seen.add(cur)) {
                continue;
            }
            String hit = map.get(LintTinyMap.memberKey(cur, name, desc));
            if (hit != null) {
                return hit;
            }
            var decl = jar.get(cur);
            if (decl == null) {
                continue;
            }
            if (decl.superName() != null) {
                queue.add(decl.superName());
            }
            queue.addAll(decl.interfaces());
        }
        return null;
    }

    private static String lookupFeather(
            LintTinyMap.TwoCol fea, String calPair, String ownerCal, String mCal) {
        if (calPair != null) {
            String hit = fea.methods().get(calPair);
            if (hit != null) {
                return hit;
            }
        }
        return fea.methods().getOrDefault(ownerCal + "#" + mCal, "-");
    }
}
