import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Axis 4: Saved NBT schemas and index digests compared across b1.7.3 saves, 1.2.5 saves, the
 * functional entity census, protocol persistence smokes, and lockstep NBT canonicalization.
 */
final class CrossCheckNbt {
    private static final String AXIS = "nbt";
    private static final Map<String, String> ENTITY_BASE = Map.of(
            "id", "TAG_String",
            "Pos", "TAG_List<TAG_Double>",
            "Motion", "TAG_List<TAG_Double>",
            "Rotation", "TAG_List<TAG_Float>",
            "FallDistance", "TAG_Float",
            "Fire", "TAG_Short",
            "Air", "TAG_Short",
            "OnGround", "TAG_Byte");
    private static final Map<String, String> LIVING_EXTRA = Map.of(
            "Health", "TAG_Short",
            "HurtTime", "TAG_Short",
            "AttackTime", "TAG_Short",
            "DeathTime", "TAG_Short");
    private static final Map<String, String> TILE_BASE = Map.of(
            "id", "TAG_String",
            "x", "TAG_Int",
            "y", "TAG_Int",
            "z", "TAG_Int");

    private CrossCheckNbt() {
    }

    static List<CrossCheckModel.CheckResult> run(Path root) throws IOException {
        List<CrossCheckModel.CheckResult> results = new ArrayList<>();
        results.add(checkSavesIndexAndContinuity(root));
        results.add(checkB173EntitySchemasVsCensusAndProtocol(root));
        results.add(checkB173TileSchemasVsProtocol(root));
        results.add(new CrossCheckModel.CheckResult(
                "nbt.saves-vs-lockstep-nbt-gap", AXIS,
                "saves vs server-simulation (b1.7.3 & 1.2.5)",
                "evidence/b1.7.3/vanilla/saves/schemas/*; tools/harness/lockstep/common/LockstepNbt.java; "
                        + "tools/harness/saves/inspector/NbtModel.java",
                CrossCheckModel.Status.HASH_ONLY_GAP,
                "lockstep v3/v4 te/nbt= traces commit only SHA-256 digests, and LockstepNbt writes "
                        + "compound key before value-type (no root name, 16 hex) whereas saves NbtModel writes "
                        + "standard NBT type-before-key with root name (64 hex); pass --traces-dir to verify "
                        + "local lockstep te names against saves tile-*.schema"));
        return results;
    }

    static CrossCheckModel.CheckResult checkSavesIndexAndContinuity(Path root) throws IOException {
        Path b173Dir = root.resolve("evidence/b1.7.3/vanilla/saves");
        Path v125Dir = root.resolve("evidence/1.2.5/vanilla/saves");
        List<String> issues = new ArrayList<>();
        int b173Entries = verifyIndex(b173Dir, issues);
        int v125Entries = verifyIndex(v125Dir, issues);
        Path b173Schemas = b173Dir.resolve("schemas");
        Path v125Schemas = v125Dir.resolve("schemas");
        int sharedChecked = 0;
        for (String file : CrossCheckModel.listSortedNames(b173Schemas, ".schema")) {
            Path target125 = v125Schemas.resolve(file);
            if (!Files.isRegularFile(target125)) {
                // Entity schemas follow which mobs a world spawned; only fixed formats must exist in both.
                if (!file.startsWith("entity-")) issues.add("1.2.5 saves missing b1.7.3 schema " + file);
                continue;
            }
            Map<String, String> s1 = parseSchema(b173Schemas.resolve(file));
            Map<String, String> s2 = parseSchema(target125);
            sharedChecked++;
            for (Map.Entry<String, String> e : s1.entrySet()) {
                if ("chunk.schema".equals(file) && "Level.HeightMap".equals(e.getKey())) {
                    if (!"TAG_Byte_Array".equals(e.getValue())
                            || !"TAG_Int_Array".equals(s2.get("Level.HeightMap"))) {
                        issues.add("chunk.schema HeightMap expected TAG_Byte_Array->TAG_Int_Array");
                    }
                    continue;
                }
                String other = s2.get(e.getKey());
                if (other != null && !e.getValue().equals(other)) {
                    issues.add(file + " key " + e.getKey() + " type drift: b1.7.3=" + e.getValue()
                            + " vs 1.2.5=" + other);
                }
            }
        }
        return new CrossCheckModel.CheckResult("nbt.saves.index-digests-and-continuity", AXIS,
                "saves b1.7.3 vs saves 1.2.5",
                "saves/evidence/{index.txt,schemas/*}; 1.2.5/vanilla/saves/{index.txt,schemas/*}",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? b173Entries + " b1.7.3 + " + v125Entries + " 1.2.5 index hashes verified; "
                        + sharedChecked + "/" + sharedChecked
                        + " shared schemas keep identical NBT tag types across eras"
                        : String.join("; ", issues));
    }

    static CrossCheckModel.CheckResult checkB173EntitySchemasVsCensusAndProtocol(Path root) throws IOException {
        Path schemasDir = root.resolve("evidence/b1.7.3/vanilla/saves/schemas");
        Path attrsTsv = root.resolve("behavior/functional-census/entities/attributes.tsv");
        Path persistSmoke = root
                .resolve("evidence/b1.7.3/vanilla/protocol/smokes/b173-entity-persistence-envelope-cycle")
                .resolve("smoke.properties");
        Map<String, String[]> censusEntities = loadCensusEntities(attrsTsv);
        Properties persistProps = StrictProperties.load(persistSmoke);
        List<String> issues = new ArrayList<>();
        String persistSig = persistProps.getProperty("expected.signal", "");
        if (!persistSig.contains("subjects=23") || !persistSig.contains("nbt-exact=23")) {
            issues.add("entity-persistence-envelope smoke missing subjects=23,nbt-exact=23");
        }
        int checked = 0;
        for (String file : CrossCheckModel.listSortedNames(schemasDir, ".schema")) {
            if (!file.startsWith("entity-")) {
                continue;
            }
            checked++;
            String entityName = file.substring("entity-".length(), file.length() - ".schema".length());
            String[] census = censusEntities.get(entityName);
            if (census == null) {
                issues.add("saves schema entity-" + entityName + " absent from census attributes.tsv");
                continue;
            }
            if (!"true".equals(census[0])) {
                issues.add("saves schema entity-" + entityName + " is non-instantiable in census");
            }
            Map<String, String> fields = parseSchema(schemasDir.resolve(file));
            checkRequiredTags(file, fields, ENTITY_BASE, issues);
            boolean living = "hostile".equals(census[1]) || "passive".equals(census[1])
                    || "water".equals(census[1]);
            if (living) {
                checkRequiredTags(file, fields, LIVING_EXTRA, issues);
            } else {
                for (String disallowed : Set.of("HurtTime", "AttackTime", "DeathTime")) {
                    if (fields.containsKey(disallowed)) {
                        issues.add(file + " object entity unexpectedly carries living tag " + disallowed);
                    }
                }
            }
        }
        if (checked == 0) {
            issues.add("no b1.7.3 entity-*.schema files found");
        }
        return new CrossCheckModel.CheckResult("nbt.b173.saves-entities-vs-census-and-protocol", AXIS,
                "saves vs census vs protocol entity-persistence (b1.7.3)",
                "saves/evidence/schemas/entity-*.schema; census/entities/attributes.tsv; "
                        + "evidence/b1.7.3/vanilla/protocol/smokes/b173-entity-persistence-envelope-cycle/"
                        + "smoke.properties",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? checked + "/" + checked + " entity schemas match census categories and "
                        + "Entity/EntityLiving NBT contracts (23 concrete entities in persistence smoke)"
                        : String.join("; ", issues));
    }

    static CrossCheckModel.CheckResult checkB173TileSchemasVsProtocol(Path root) throws IOException {
        Path schemasDir = root.resolve("evidence/b1.7.3/vanilla/saves/schemas");
        Path suite = root.resolve("evidence/b1.7.3/vanilla/protocol/suite.tsv");
        Path roundtrip = root.resolve("evidence/b1.7.3/vanilla/saves/roundtrip-diff.txt");
        Map<String, String> signals = CrossCheckModel.loadSuiteSignals(suite);
        List<String> issues = new ArrayList<>();
        Map<String, Map<String, String>> expected = new LinkedHashMap<>();
        expected.put("Chest", Map.of("Items", "TAG_List<TAG_Compound>", "Items[].id", "TAG_Short"));
        expected.put("Furnace", Map.of("BurnTime", "TAG_Short", "CookTime", "TAG_Short",
                "Items", "TAG_List<TAG_Compound>"));
        expected.put("MobSpawner", Map.of("EntityId", "TAG_String", "Delay", "TAG_Short"));
        expected.put("Music", Map.of("note", "TAG_Byte"));
        expected.put("Piston", Map.of("blockId", "TAG_Int", "blockData", "TAG_Int",
                "facing", "TAG_Int", "progress", "TAG_Float", "extending", "TAG_Byte"));
        expected.put("RecordPlayer", Map.of("Record", "TAG_Int"));
        expected.put("Sign", Map.of("Text1", "TAG_String", "Text2", "TAG_String",
                "Text3", "TAG_String", "Text4", "TAG_String"));
        expected.put("Trap", Map.of("Items", "TAG_List<TAG_Compound>", "Items[].Count", "TAG_Byte"));
        for (Map.Entry<String, Map<String, String>> entry : expected.entrySet()) {
            String file = "tile-" + entry.getKey() + ".schema";
            Path path = schemasDir.resolve(file);
            if (!Files.isRegularFile(path)) {
                issues.add("missing saves schema " + file);
                continue;
            }
            Map<String, String> fields = parseSchema(path);
            checkRequiredTags(file, fields, TILE_BASE, issues);
            checkRequiredTags(file, fields, entry.getValue(), issues);
        }
        String furnaceSig = signals.getOrDefault("b173-furnace-subsystem-conformance-cycle", "");
        String spawnerSig = signals.getOrDefault("b173-mob-spawner-subsystem-conformance-cycle", "");
        if (!furnaceSig.contains("persistence=chunk-nbt-progress")
                || !spawnerSig.contains("persistence=Zombie:37")) {
            issues.add("protocol suite.tsv furnace or spawner NBT persistence contract missing");
        }
        String diffText = String.join("\n", CrossCheckModel.readLines(roundtrip));
        if (!diffText.contains("Text1 TAG_String \"ABCDEFGHIJKLMNOPQRST\" -> \"ABCDEFGHIJKLMNO\"")) {
            issues.add("saves b1.7.3 roundtrip-diff.txt missing Sign Text1 15-char truncation proof");
        }
        return new CrossCheckModel.CheckResult("nbt.b173.saves-tiles-vs-protocol", AXIS,
                "saves tile schemas vs protocol smokes (b1.7.3)",
                "saves/evidence/schemas/tile-*.schema; saves/evidence/roundtrip-diff.txt; protocol/suite.tsv",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? "8/8 b1.7.3 tile-entity schemas agree on NBT keys/types with protocol smokes"
                        : String.join("; ", issues));
    }

    private static int verifyIndex(Path savesDir, List<String> issues) throws IOException {
        int count = 0;
        for (String line : CrossCheckModel.readLines(savesDir.resolve("index.txt"))) {
            if (line.isBlank() || line.startsWith("saves-index")) {
                continue;
            }
            String[] p = line.trim().split("\\s+");
            Map<String, String> kv = CrossCheckModel.parseSpaceKv(line);
            String fileName = "case".equals(p[0]) ? p[1] + ".digest" : p[1];
            String expected = "case".equals(p[0]) ? kv.get("digest_sha256") : kv.get("sha256");
            String actual = committedSha256(savesDir.resolve(fileName));
            count++;
            if (!actual.equals(expected)) {
                issues.add(savesDir.getFileName() + "/" + fileName + " sha256 mismatch vs index.txt");
            }
        }
        return count;
    }

    /**
     * The SHA-256 a saves index names for a committed file: the file's own, or for a round-trip diff
     * committed as a summary (saves-roundtrip-diff-summary 1) the whole diff's, which it carries.
     */
    private static String committedSha256(Path file) throws IOException {
        List<String> lines = CrossCheckModel.readLines(file);
        if (lines.size() > 1 && lines.get(0).equals("saves-roundtrip-diff-summary 1")
                && lines.get(1).startsWith("full sha256=")) {
            return lines.get(1).substring("full sha256=".length()).split(" ")[0];
        }
        return CrossCheckModel.sha256File(file);
    }

    static Map<String, String> parseSchema(Path schemaFile) throws IOException {
        Map<String, String> fields = new LinkedHashMap<>();
        for (String line : CrossCheckModel.readLines(schemaFile)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            int space = line.indexOf(' ');
            if (space > 0) {
                String type = line.substring(space + 1).trim().split("\\s+")[0];
                fields.put(line.substring(0, space), type);
            }
        }
        return fields;
    }

    private static Map<String, String[]> loadCensusEntities(Path attrsTsv) throws IOException {
        Map<String, String[]> out = new LinkedHashMap<>();
        for (String line : CrossCheckModel.readLines(attrsTsv)) {
            if (line.isBlank() || line.startsWith("subject_id\t")) {
                continue;
            }
            String[] cols = line.split("\t");
            if (cols.length >= 6) {
                out.putIfAbsent(cols[2], new String[] {cols[4], cols[5]});
            }
        }
        return out;
    }

    private static void checkRequiredTags(String file, Map<String, String> fields,
            Map<String, String> required, List<String> issues) {
        for (Map.Entry<String, String> req : required.entrySet()) {
            String actual = fields.get(req.getKey());
            if (!req.getValue().equals(actual)) {
                issues.add(file + " tag " + req.getKey() + " expected " + req.getValue()
                        + ", got " + actual);
            }
        }
    }
}
