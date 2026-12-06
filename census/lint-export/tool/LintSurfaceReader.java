import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Extracts neutral hook taxonomy from {@code contracts/hooks/surface.idl} (stripping provenance),
 * unreachable class/method/handler rows from {@code census/unreachable/unreachable.tsv} (without
 * reading {@code mapped_target}), and verified Worldline case-ID cross-references.
 */
public final class LintSurfaceReader {
    static final String SURFACE_IDL = "contracts/hooks/surface.idl";
    static final String UNREACHABLE_TSV = "census/unreachable/unreachable.tsv";

    public record HookRec(String kind, String name, String ret) { }

    public record UnreachRec(
            String side,
            String kind,
            String target,
            String calamus,
            int deadMethods,
            int deadBranches,
            String proof) { }

    public record CaseRefRec(
            String caseId,
            String domain,
            String evidence,
            String summary) { }

    private LintSurfaceReader() { }

    public static List<HookRec> readHooks(Path root) throws IOException {
        List<String> lines = Files.readAllLines(root.resolve(SURFACE_IDL), StandardCharsets.UTF_8);
        Map<String, HookRec> sorted = new TreeMap<>();
        String curKind = null;
        String curName = null;
        for (String raw : lines) {
            String trimmed = raw.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int indent = raw.length() - stripLeadingSpaces(raw).length();
            String clean = stripProvenance(trimmed);
            if (indent == 0) {
                String[] tok = clean.split("\\s+");
                if (tok.length >= 2 && "event".equals(tok[0])) {
                    curKind = "event";
                    curName = tok[1];
                    putHook(sorted, "event", curName, "-");
                } else if (tok.length >= 2 && "call".equals(tok[0])) {
                    curKind = "call";
                    curName = tok[1];
                    putHook(sorted, "call", curName, extractRet(clean));
                } else if (tok.length >= 2 && "behavior".equals(tok[0])) {
                    curKind = "behavior";
                    curName = tok[1];
                } else {
                    curKind = null;
                    curName = null;
                }
            } else if (indent == 2 && "behavior".equals(curKind) && curName != null) {
                String[] tok = clean.split("\\s+");
                if (tok.length >= 2 && "method".equals(tok[0])) {
                    putHook(sorted, "behavior", curName + "." + tok[1], extractRet(clean));
                }
            }
        }
        return new ArrayList<>(sorted.values());
    }

    public static List<UnreachRec> readUnreachable(
            Path root, LintMappings.IndexData idx) throws IOException {
        List<String> lines = Files.readAllLines(
                root.resolve(UNREACHABLE_TSV), StandardCharsets.UTF_8);
        if (lines.isEmpty()) {
            return List.of();
        }
        String[] hdr = lines.get(0).split("\t", -1);
        int iSide = col(hdr, "side");
        int iKind = col(hdr, "kind");
        int iObf = col(hdr, "obf_target");
        int iDm = col(hdr, "dead_methods");
        int iDb = col(hdr, "dead_branches");
        int iProof = col(hdr, "proof");
        Map<String, UnreachRec> sorted = new TreeMap<>();
        for (int i = 1; i < lines.size(); i++) {
            String[] p = lines.get(i).split("\t", -1);
            String side = p[iSide];
            String kind = p[iKind];
            if (!"class".equals(kind) && !"method".equals(kind) && !"handler".equals(kind)) {
                continue;
            }
            String obf = p[iObf];
            String cal = resolveUnreachTarget(side, kind, obf, idx);
            int dm = Integer.parseInt(p[iDm]);
            int db = Integer.parseInt(p[iDb]);
            String proof = p[iProof].replace(' ', '_');
            String sortKey = side + "|" + kind + "|" + obf + "|" + proof;
            sorted.put(sortKey, new UnreachRec(side, kind, obf, cal, dm, db, proof));
        }
        return new ArrayList<>(sorted.values());
    }

    public static List<CaseRefRec> curatedCaseRefs(Path root) {
        List<CaseRefRec> all = List.of(
                new CaseRefRec("worldline-probe-pd-stationapi-java17", "packdoctor",
                        "loaders/probes/packdoctor/StationApiPdSources.java",
                        "java17-classfile-rejected-on-jre8"),
                new CaseRefRec("worldline-probe-pd-stationapi-mixin-a", "packdoctor",
                        "loaders/probes/packdoctor/README.md",
                        "mixin-overwrite-shadowing-on-same-target"),
                new CaseRefRec("worldline-probe-pd-stationapi-mixin-inject-a", "packdoctor",
                        "loaders/probes/packdoctor/README.md",
                        "stacked-mixin-inject-on-shared-target"),
                new CaseRefRec("worldline-probe-pd-stationapi-bad-tile", "packdoctor",
                        "evidence/b1.7.3/stationapi+packdoctor/server-simulation/outcomes.script",
                        "block-entity-nbt-key-mismatch"),
                new CaseRefRec("worldline-probe-pd-stationapi-mismatch-server", "packdoctor",
                        "evidence/b1.7.3/stationapi+packdoctor/server-simulation/outcomes.script",
                        "client-server-registry-mismatch"),
                new CaseRefRec("worldline-probe-pd-stationapi-collision-a", "packdoctor",
                        "loaders/probes/packdoctor/README.md",
                        "duplicate-block-or-item-identifier"),
                new CaseRefRec("worldline-probe-pd-stationapi-missing-dep", "packdoctor",
                        "loaders/probes/packdoctor/README.md",
                        "missing-declared-mod-dependency"),
                new CaseRefRec("worldline-probe-pd-stationapi-order-dep", "packdoctor",
                        "loaders/probes/packdoctor/README.md",
                        "dependency-loaded-out-of-order"),
                new CaseRefRec("worldline-probe-pd-stationapi-slow-tick", "packdoctor",
                        "evidence/b1.7.3/stationapi+packdoctor/server-simulation/outcomes.script",
                        "unbounded-heavy-loop-in-tick-hook"),
                new CaseRefRec("worldline-probe-pd-stationapi-worldgen", "packdoctor",
                        "evidence/b1.7.3/stationapi+packdoctor/server-simulation/outcomes.script",
                        "worldgen-chunk-decoration-placement"),
                new CaseRefRec("worldline-probe-pd-stationapi-recipe-a", "packdoctor",
                        "evidence/b1.7.3/stationapi+packdoctor/server-simulation/outcomes.script",
                        "identical-shaped-recipe-collision"),
                new CaseRefRec("worldline-probe-pd-stationapi-shift-v1", "packdoctor",
                        "evidence/b1.7.3/stationapi+packdoctor/server-simulation/outcomes.script",
                        "registry-id-shift-across-versions"),
                new CaseRefRec("worldline-probe-pd-mlmp-bad-tile-server", "packdoctor",
                        "evidence/b1.7.3/modloadermp+packdoctor/server-simulation/outcomes.script",
                        "tile-entity-nbt-read-write-mismatch"),
                new CaseRefRec("worldline-probe-pd-mlmp-lab-te-slow-server", "packdoctor",
                        "loaders/probes/packdoctor/ModLoaderPdLabSources.java",
                        "uncached-per-tick-tile-entity-hash"),
                new CaseRefRec("b1.7.3-vanilla-unreachable", "unreachable",
                        "census/unreachable/unreachable.tsv",
                        "rta-proven-dead-classes-and-methods"),
                new CaseRefRec("b1.7.3-stationapi-surfaces", "stationapi",
                        "evidence/b1.7.3/stationapi+probe/server-simulation/probe-surfaces.script",
                        "stationapi-registries-entities-and-c2s"));
        for (CaseRefRec rec : all) {
            if (!Files.exists(root.resolve(rec.evidence()))) {
                throw new IllegalStateException("Missing case evidence: " + rec.evidence());
            }
        }
        return all;
    }

    private static String resolveUnreachTarget(
            String side, String kind, String obf, LintMappings.IndexData idx) {
        boolean isClient = "client".equals(side);
        var clsMap = isClient
                ? idx.calamus().clientToInterm()
                : idx.calamus().serverToInterm();
        if ("class".equals(kind)) {
            return clsMap.getOrDefault(obf, "-");
        }
        int hash = obf.indexOf('#');
        if (hash < 0) {
            return "-";
        }
        String cls = obf.substring(0, hash);
        String calCls = clsMap.get(cls);
        if (calCls == null) {
            return "-";
        }
        String rest = obf.substring(hash + 1);
        int paren = rest.indexOf('(');
        if (!"method".equals(kind) || paren < 0) {
            return calCls;
        }
        String name = rest.substring(0, paren);
        String desc = rest.substring(paren);
        var jar = isClient ? idx.clientJar() : idx.serverJar();
        var mMap = isClient
                ? idx.calamus().clientMethods()
                : idx.calamus().serverMethods();
        String resolved = LintMethodLookup.resolveHier(jar, mMap, cls, name, desc);
        String calM = LintMappings.splitMember(resolved, name);
        return calCls + "#" + calM + LintTinyMap.remapDesc(desc, clsMap);
    }

    private static void putHook(
            Map<String, HookRec> sorted, String kind, String name, String ret) {
        sorted.put(kind + "|" + name, new HookRec(kind, name, ret));
    }

    private static String stripProvenance(String line) {
        int idx = line.indexOf(" from ");
        return (idx >= 0 ? line.substring(0, idx) : line).trim();
    }

    private static String extractRet(String clean) {
        int arrow = clean.indexOf("->");
        if (arrow < 0) {
            return "void";
        }
        return clean.substring(arrow + 2).trim().replace(" ", "");
    }

    private static String stripLeadingSpaces(String s) {
        int i = 0;
        while (i < s.length() && s.charAt(i) == ' ') {
            i++;
        }
        return s.substring(i);
    }

    private static int col(String[] hdr, String name) {
        for (int i = 0; i < hdr.length; i++) {
            if (name.equals(hdr[i])) {
                return i;
            }
        }
        throw new IllegalArgumentException("Missing column: " + name);
    }
}
