package worldline.atlas;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

/**
 * One record per frozen case of every evidence domain, game version and loader variant, read from
 * {@code evidence/manifest.properties}. The Beta 1.7.3 protocol smokes stay experiment records. An
 * entry this class cannot read fails, so a new domain cannot be missing from the Atlas in silence.
 */
final class AtlasCaseImport {
    static final String MANIFEST = "evidence/manifest.properties";
    private static final String SMOKES = "vanilla/protocol";
    private static final String VANILLA = "vanilla";
    private static final int REASON = 200;

    private AtlasCaseImport() {}

    static List<AtlasRecord> load(Path root) throws IOException {
        Properties manifest = AtlasCaseFiles.properties(root.resolve(MANIFEST));
        List<AtlasCaseFiles.Case> cases = new ArrayList<AtlasCaseFiles.Case>();
        for (String game : AtlasCaseFiles.list(manifest.getProperty("games"))) {
            String prefix = AtlasSchema.SCOPE.equals(game) ? "" : game;
            String entries = prefix.isEmpty() ? "entries" : prefix + ".entries";
            for (String entry : AtlasCaseFiles.list(manifest.getProperty(entries))) {
                if (AtlasSchema.SCOPE.equals(game) && SMOKES.equals(entry)) continue;
                String key = prefix.isEmpty() ? entry : prefix + "/" + entry;
                cases.addAll(AtlasCaseFiles.read(root, manifest, game, entry, key));
            }
        }
        cases.addAll(AtlasRenderCases.read(root));
        return records(root, cases);
    }

    private static List<AtlasRecord> records(Path root, List<AtlasCaseFiles.Case> cases) throws IOException {
        Set<String> ids = new LinkedHashSet<String>();
        for (AtlasCaseFiles.Case item : cases) ids.add(id(item, item.variant));
        List<AtlasRecord> records = new ArrayList<AtlasRecord>();
        String folder = "";
        Properties pin = new Properties();
        for (AtlasCaseFiles.Case item : cases) {
            if (!folder.equals(item.folder())) {
                folder = item.folder();
                Path path = root.resolve(folder).resolve("PIN");
                pin = Files.isRegularFile(path) ? AtlasCaseFiles.properties(path) : new Properties();
            }
            records.add(record(item, pin, ids));
        }
        return Collections.unmodifiableList(records);
    }

    private static AtlasRecord record(AtlasCaseFiles.Case item, Properties pin, Set<String> ids) {
        List<String> evidence = new ArrayList<String>();
        evidence.add("expected.signature=" + item.signature);
        evidence.add(item.source.replace(',', ';'));
        List<String> refs = AtlasTopics.refs(topics(item));
        String original = id(item, VANILLA);
        if (!VANILLA.equals(item.variant) && ids.contains(original)) refs.add(original);
        String control = "game=" + item.game + ";variant=" + item.variant + ";proof=" + item.domain;
        String subject = item.description;
        String tick = pin.getProperty("neutral.divergence." + item.name + ".tick", "").trim();
        if (!tick.isEmpty()) {
            control += ";divergence-tick=" + tick;
            subject = "Differs from vanilla from tick " + tick + ": " + AtlasCaseFiles.text(
                    pin.getProperty("neutral.divergence." + item.name, "no reason recorded"), REASON);
        }
        return AtlasRecord.of(id(item, item.variant), AtlasKind.CASE, AtlasStatus.VERIFIED,
                AtlasSchema.artifact(item.game, side(item.domain)), item.game, subject, control, 0,
                evidence, refs);
    }

    private static Set<String> topics(AtlasCaseFiles.Case item) {
        Set<String> topics = AtlasTopics.ofCase(item.domain, item.name);
        if (!VANILLA.equals(item.variant)) topics.add("mod-ecosystem");
        if (item.variant.contains("stationapi")) topics.add("stationapi");
        return topics;
    }

    private static String id(AtlasCaseFiles.Case item, String variant) {
        return "atlas.case." + item.game + "." + AtlasSchema.token(variant) + "." + item.domain + "."
                + AtlasSchema.token(item.name);
    }

    private static String side(String domain) {
        return domain.startsWith("client-") || "rendering".equals(domain) ? "client" : "server";
    }
}
