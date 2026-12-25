package worldline.atlas;

import java.util.Map;
import java.util.TreeMap;

/** Totals of the frozen cases, the branch account and the Playtest capabilities. */
public final class AtlasProofs {
    private static final String[] BRANCHES = {"branches", "tested", "dead", "listed", "open"};

    private AtlasProofs() {}

    public static String render(AtlasStore store) {
        StringBuilder text = new StringBuilder();
        Map<String, Integer> cases = new TreeMap<String, Integer>();
        Map<String, Integer> changed = new TreeMap<String, Integer>();
        for (AtlasRecord record : store.kind(AtlasKind.CASE)) {
            String key = record.scope() + "\t" + AtlasTaxonomy.control(record.control(), "variant") + "\t"
                    + AtlasTaxonomy.control(record.control(), "proof");
            add(cases, key, 1);
            add(changed, key, AtlasTaxonomy.control(record.control(), "divergence-tick").isEmpty() ? 0 : 1);
        }
        text.append("game\tvariant\tproof\tcases\tdiffer-from-vanilla\n");
        for (Map.Entry<String, Integer> entry : cases.entrySet())
            text.append(entry.getKey()).append('\t').append(entry.getValue()).append('\t')
                    .append(changed.get(entry.getKey())).append('\n');
        code(store, text);
        Map<String, Integer> playtest = new TreeMap<String, Integer>();
        for (AtlasRecord record : store.kind(AtlasKind.CAPABILITY)) add(playtest, record.status(), 1);
        text.append("playtest\tworks=").append(count(playtest, AtlasStatus.STRONG)).append("\tpartial=")
                .append(count(playtest, AtlasStatus.PARTIAL)).append("\tplanned=")
                .append(count(playtest, AtlasStatus.UNKNOWN)).append('\n');
        return text.toString();
    }

    private static void code(AtlasStore store, StringBuilder text) {
        Map<String, Integer> sums = new TreeMap<String, Integer>();
        Map<String, Integer> classes = new TreeMap<String, Integer>();
        for (AtlasRecord record : store.kind(AtlasKind.CODE)) {
            String side = record.scope() + "\t" + AtlasTaxonomy.control(record.control(), "side");
            add(classes, side, 1);
            for (String column : BRANCHES)
                add(sums, side + column, Integer.parseInt(AtlasTaxonomy.control(record.control(), column)));
        }
        text.append("game\tside\tclasses");
        for (String column : BRANCHES) text.append('\t').append(column);
        text.append('\n');
        for (Map.Entry<String, Integer> entry : classes.entrySet()) {
            text.append(entry.getKey()).append('\t').append(entry.getValue());
            for (String column : BRANCHES) text.append('\t').append(sums.get(entry.getKey() + column));
            text.append('\n');
        }
    }

    private static void add(Map<String, Integer> counts, String key, int amount) {
        counts.put(key, count(counts, key) + amount);
    }

    private static int count(Map<String, Integer> counts, String key) {
        Integer value = counts.get(key);
        return value == null ? 0 : value;
    }
}
