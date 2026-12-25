package worldline.atlas;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One record per Playtest capability of {@code playtest/parity.tsv}; a planned one is a gap. */
final class AtlasCapabilityImport {
    private static final String TABLE = "playtest/parity.tsv";
    private static final int SURFACE = 240;

    private AtlasCapabilityImport() {}

    static List<AtlasRecord> load(Path root) throws IOException {
        List<AtlasRecord> records = new ArrayList<AtlasRecord>();
        for (AtlasTable.Row row : AtlasTable.read(root.resolve(TABLE))) {
            String engine = row.get("engine");
            List<String> evidence = new ArrayList<String>();
            evidence.add(TABLE);
            evidence.addAll(AtlasCaseFiles.list(row.get("proof")));
            records.add(AtlasRecord.of("atlas.capability." + row.get("capability"), AtlasKind.CAPABILITY,
                    status(row.get("status")), AtlasSchema.WORLDLINE, AtlasSchema.SCOPE,
                    AtlasCaseFiles.text(row.get("sdk_surface"), SURFACE), "engine=" + engine, 0, evidence,
                    Collections.<String>emptyList()));
        }
        return Collections.unmodifiableList(records);
    }

    private static String status(String value) {
        if ("exists".equals(value)) return AtlasStatus.STRONG;
        if ("partial".equals(value)) return AtlasStatus.PARTIAL;
        if ("planned".equals(value)) return AtlasStatus.UNKNOWN;
        throw new IllegalArgumentException("unknown capability status " + value);
    }
}
