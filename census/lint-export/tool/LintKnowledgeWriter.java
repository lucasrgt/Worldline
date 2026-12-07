import java.util.List;
import java.util.Map;

/**
 * Formats {@code lint-knowledge 1} output matching {@code contracts/formats/lint-knowledge.format}.
 */
public final class LintKnowledgeWriter {
    private LintKnowledgeWriter() { }

    public static String format(
            String commitSha,
            LintMappings.IndexData idx,
            List<LintSurfaceReader.HookRec> hooks,
            List<LintSurfaceReader.UnreachRec> unreach,
            List<LintSurfaceReader.CaseRefRec> refs) {
        StringBuilder out = new StringBuilder(1 << 20);
        out.append("lint-knowledge 1\n");
        out.append("# Exported static b1.7.3 knowledge from official JARs and CC0-1.0 mappings.\n");

        record("meta", "era", "b1.7.3", out);
        record("meta", "worldline-commit", sanitizeCommit(commitSha), out);
        for (Map.Entry<String, String> e : idx.digests().entrySet()) {
            record("meta", e.getKey(), e.getValue(), out);
        }

        for (LintMappings.ClassRec c : idx.classes().values()) {
            record("c", c.side(), c.clientObf(), c.serverObf(), c.calamus(), c.babric(),
                    c.feather(), c.superClient(), c.superServer(), c.interfaces(),
                    Integer.toString(c.flags()), out);
        }
        for (LintMappings.MemberRec f : idx.fields().values()) {
            record("f", f.side(), f.owner(), f.clientObf(), f.serverObf(), f.desc(),
                    f.calamus(), f.babric(), f.feather(), Integer.toString(f.flags()), out);
        }
        for (LintMappings.MemberRec m : idx.methods().values()) {
            record("m", m.side(), m.owner(), m.clientObf(), m.serverObf(), m.desc(),
                    m.calamus(), m.babric(), m.feather(), Integer.toString(m.flags()), out);
        }
        for (LintSurfaceReader.HookRec h : hooks) {
            record("hook", h.kind(), h.name(), h.ret(), out);
        }
        for (LintSurfaceReader.UnreachRec u : unreach) {
            record("unreach", u.side(), u.kind(), u.target(), u.calamus(),
                    Integer.toString(u.deadMethods()), Integer.toString(u.deadBranches()),
                    u.proof(), out);
        }
        for (LintSurfaceReader.CaseRefRec r : refs) {
            record("ref", r.caseId(), r.domain(), r.evidence(), r.summary(), out);
        }
        return out.toString();
    }

    private static String sanitizeCommit(String sha) {
        if (sha == null || sha.isBlank()) {
            return "unknown";
        }
        return sha.trim().replace(' ', '_');
    }

    private static void record(String tag, String a, String b, StringBuilder out) {
        out.append(tag).append(' ').append(chk(a)).append(' ').append(chk(b)).append('\n');
    }

    private static void record(
            String tag, String a, String b, String c, StringBuilder out) {
        out.append(tag).append(' ').append(chk(a)).append(' ').append(chk(b))
                .append(' ').append(chk(c)).append('\n');
    }

    private static void record(
            String tag, String a, String b, String c, String d, StringBuilder out) {
        out.append(tag).append(' ').append(chk(a)).append(' ').append(chk(b))
                .append(' ').append(chk(c)).append(' ').append(chk(d)).append('\n');
    }

    private static void record(
            String tag, String a, String b, String c, String d, String e,
            String f, String g, StringBuilder out) {
        out.append(tag).append(' ').append(chk(a)).append(' ').append(chk(b))
                .append(' ').append(chk(c)).append(' ').append(chk(d)).append(' ')
                .append(chk(e)).append(' ').append(chk(f)).append(' ').append(chk(g))
                .append('\n');
    }

    private static void record(
            String tag, String a, String b, String c, String d, String e,
            String f, String g, String h, String i, StringBuilder out) {
        out.append(tag).append(' ').append(chk(a)).append(' ').append(chk(b))
                .append(' ').append(chk(c)).append(' ').append(chk(d)).append(' ')
                .append(chk(e)).append(' ').append(chk(f)).append(' ').append(chk(g))
                .append(' ').append(chk(h)).append(' ').append(chk(i)).append('\n');
    }

    private static void record(
            String tag, String a, String b, String c, String d, String e,
            String f, String g, String h, String i, String j, StringBuilder out) {
        out.append(tag).append(' ').append(chk(a)).append(' ').append(chk(b))
                .append(' ').append(chk(c)).append(' ').append(chk(d)).append(' ')
                .append(chk(e)).append(' ').append(chk(f)).append(' ').append(chk(g))
                .append(' ').append(chk(h)).append(' ').append(chk(i)).append(' ')
                .append(chk(j)).append('\n');
    }

    private static String chk(String tok) {
        if (tok == null || tok.isEmpty() || tok.indexOf(' ') >= 0 || tok.indexOf('\t') >= 0) {
            throw new IllegalArgumentException("Invalid token: " + tok);
        }
        return tok;
    }
}
