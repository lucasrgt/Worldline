import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Axis 2: Block states, crafting recipes, mining drops, and melee damage outcomes compared across
 * protocol smokes, wire transcripts, client lockstep, and the functional census.
 */
final class CrossCheckBlocks {
    private static final String AXIS = "block-states";
    private static final Pattern DELTA_PAIR = Pattern.compile("(\\d+)->(\\d+)");

    private CrossCheckBlocks() {
    }

    static List<CrossCheckModel.CheckResult> run(Path root) throws IOException {
        List<CrossCheckModel.CheckResult> results = new ArrayList<>();
        results.add(checkWireVsProtocolAndCensusEdits(root));
        results.add(checkProtocolVsCensusMobDrops(root));
        results.add(checkProtocolDifficultyVsCensusCombat(root));
        results.add(new CrossCheckModel.CheckResult(
                "blocks.b173.protocol-vs-lockstep-trace-gap", AXIS,
                "protocol smokes vs server-simulation (b1.7.3)",
                "evidence/b1.7.3/vanilla/protocol/suite.tsv; "
                        + "evidence/b1.7.3/vanilla/server-simulation/{block-physics,mp-redstone-pistons}.sha256",
                CrossCheckModel.Status.HASH_ONLY_GAP,
                "block-physics and mp-redstone-pistons commit only full-trace SHA-256 digests "
                        + "(not b-line trace bodies); pass --traces-dir to check local lockstep block domains "
                        + "against protocol/suite.tsv"));
        return results;
    }

    static CrossCheckModel.CheckResult checkWireVsProtocolAndCensusEdits(Path root) throws IOException {
        Path wireTrace = root.resolve("evidence/b1.7.3/vanilla/wire/session.trace");
        Path wireState = root.resolve("evidence/b1.7.3/vanilla/wire/client-state.txt");
        Path wireMulti = root.resolve("evidence/b1.7.3/vanilla/wire/multi/session.trace");
        Path suite = root.resolve("evidence/b1.7.3/vanilla/protocol/suite.tsv");
        Path crafting = root.resolve("behavior/functional-census/items/crafting.tsv");
        Path mining = root.resolve("behavior/functional-census/items/tool_mining.tsv");
        Path basics = root.resolve("evidence/b1.7.3/vanilla/client-simulation/basics.trace");
        List<String> issues = new ArrayList<>();
        List<String> wireLines = CrossCheckModel.readLines(wireTrace);
        String wireJoined = String.join("\n", wireLines);
        String stateJoined = String.join("\n", CrossCheckModel.readLines(wireState));
        if (!wireJoined.contains("0x35 BlockChange pos=(10,70,8) block=0:0")
                || !wireJoined.contains("0x15 PickupSpawn entity=E3 item=3:1:0")) {
            issues.add("wire dirt dig (10,70,8) missing expected block=0:0 or dirt pickup 3:1:0");
        }
        if (!wireJoined.contains("0x35 BlockChange pos=(12,70,8) block=4:0")
                || !stateJoined.contains("block_12_70_8=4")) {
            issues.add("wire cobble place (12,70,8) disagrees between BlockChange and client-state");
        }
        String multiJoined = String.join("\n", CrossCheckModel.readLines(wireMulti));
        // each peer sees the Cobblestone BlockChange, wherever it falls in its stream
        if (!java.util.regex.Pattern.compile("(?m)^C1:S2C \\d+ 0x35 BlockChange pos=\\(8,70,6\\) block=4:0 ")
                .matcher(multiJoined).find()
                || !java.util.regex.Pattern.compile("(?m)^C2:S2C \\d+ 0x35 BlockChange pos=\\(8,70,6\\) block=4:0 ")
                .matcher(multiJoined).find()) {
            issues.add("wire b1.7.3-multi C1 and C2 disagree on cobble BlockChange (8,70,6)=4:0");
        }
        String portalMulti = "0x34 MultiBlockChange cx=0 cz=0 count=6 changes="
                + "[4:70:8=90:0,4:71:8=90:0,4:72:8=90:0,4:70:9=90:0,4:71:9=90:0,4:72:9=90:0]";
        Map<String, String> signals = CrossCheckModel.loadSuiteSignals(suite);
        String portalSignal = signals.getOrDefault("b173-portal-block-subsystem-conformance-cycle", "");
        if (!wireJoined.contains(portalMulti)
                || !portalSignal.contains("subject=90") || !portalSignal.contains("materialization=frame-6+6")) {
            issues.add("portal lighting disagrees between wire 6-block 90:0 MultiBlockChange and protocol suite");
        }
        Set<String> recipes = loadCraftOutputs(crafting);
        if (!wireJoined.contains("0x66 WindowClick win=0 slot=0 btn=0 action=4 shift=false item=5:4:0")
                || !wireJoined.contains("0x66 WindowClick win=1 slot=0 btn=0 action=5 shift=false item=280:4:0")
                || !recipes.contains("17:*->5:0:4") || !recipes.contains("5:*/5:*->280:0:4")) {
            issues.add("log->planks or planks->sticks crafting disagrees between wire and census crafting.tsv");
        }
        if (!canHarvest(mining, "284", "3")) {
            issues.add("census tool_mining.tsv disagrees that gold shovel 284 harvests dirt 3");
        }
        String basicsJoined = String.join("\n", CrossCheckModel.readLines(basics));
        if (!basicsJoined.contains("b 0 63 4 0 0") || !basicsJoined.contains("b 0 64 5 3 0")
                || !basicsJoined.contains("b 0 63 4 50 1")) {
            issues.add("clientstep basics.trace missing expected dirt dig/place or torch place b-lines");
        }
        return new CrossCheckModel.CheckResult("blocks.b173.wire-vs-protocol-and-census-edits", AXIS,
                "wire vs protocol vs census vs clientstep (b1.7.3)",
                "wire/evidence/session.trace; protocol/suite.tsv; "
                        + "census/items/{crafting,tool_mining}.tsv; basics.trace",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? "dirt dig/drop (3:0), cobble place (4:0), 6-cell portal (90:0), "
                        + "log->planks (5x4) & planks->sticks (280x4) agree across all 4 domains"
                        : String.join("; ", issues));
    }

    static CrossCheckModel.CheckResult checkProtocolVsCensusMobDrops(Path root) throws IOException {
        Path suite = root.resolve("evidence/b1.7.3/vanilla/protocol/suite.tsv");
        Path dropsTsv = root.resolve("behavior/functional-census/entities/drops.tsv");
        Map<String, String> signals = CrossCheckModel.loadSuiteSignals(suite);
        Set<String> censusDrops = loadCensusDrops(dropsTsv);
        List<String[]> checks = List.of(
                new String[] {"m388-hostile-drops-set", "packet21-288", "54:288:0", "Zombie->feather(288)"},
                new String[] {"m388-hostile-drops-set", "packet21-262", "51:262:0", "Skeleton->arrow(262)"},
                new String[] {"m408-squid-ink-set", "packet21-351:0", "94:351:0", "Squid->ink(351:0)"},
                new String[] {"m409-spider-string-set", "packet21-287", "52:287:0", "Spider->string(287)"},
                new String[] {"m411-zombie-pigman-set", "packet21-320", "57:320:0", "PigZombie->pork(320)"},
                new String[] {"m421-creeper-gunpowder-set", "packet21-289", "50:289:0", "Creeper->gunpowder(289)"},
                new String[] {"m422-skeleton-bone-set", "packet21-352", "51:352:0", "Skeleton->bone(352)"},
                new String[] {"m423-slimeball-set", "packet21-341", "55:341:0", "Slime->slimeball(341)"},
                new String[] {"m444-remaining-mob-drops-rest", "packet21-319", "90:319:0", "Pig->pork(319)"},
                new String[] {"m444-remaining-mob-drops-rest", "packet21-35:0", "91:35:0", "Sheep->wool(35:0)"});
        List<String> issues = new ArrayList<>();
        for (String[] check : checks) {
            String signal = signals.get(check[0]);
            if (signal == null || !signal.contains(check[1])) {
                issues.add("protocol " + check[0] + " missing " + check[1]);
            } else if (!censusDrops.contains(check[2])) {
                issues.add("census drops.tsv disagrees with protocol " + check[0] + " on " + check[3]);
            }
        }
        return new CrossCheckModel.CheckResult("blocks.b173.protocol-vs-census-mob-drops", AXIS,
                "protocol smokes vs census drops (b1.7.3)",
                "evidence/b1.7.3/vanilla/protocol/suite.tsv; behavior/functional-census/entities/drops.tsv",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? "10/10 mob drop items match across protocol smokes and census drops.tsv"
                        : String.join("; ", issues));
    }

    static CrossCheckModel.CheckResult checkProtocolDifficultyVsCensusCombat(Path root) throws IOException {
        Path suite = root.resolve("evidence/b1.7.3/vanilla/protocol/suite.tsv");
        Path combatTsv = root.resolve("behavior/functional-census/entities/combat.tsv");
        Path m585Props = root
                .resolve("evidence/b1.7.3/vanilla/protocol/smokes/m585-armor-durability-hit-set/smoke.properties");
        Map<String, String> signals = CrossCheckModel.loadSuiteSignals(suite);
        Map<String, Integer> zombieMelee = loadZombieUnarmoredMelee(combatTsv);
        List<String> issues = new ArrayList<>();
        Integer easyCensus = zombieMelee.get("easy");
        Integer normalCensus = zombieMelee.get("normal");
        Integer hardCensus = zombieMelee.get("hard");
        if (easyCensus == null || normalCensus == null || hardCensus == null) {
            issues.add("census combat.tsv missing Zombie easy/normal/hard unarmored melee rows");
        }
        Map<String, String> m467 = CrossCheckModel.parseKeyValues(
                signals.getOrDefault("m467-difficulty-damage-set", ""));
        int easyProto = parseDelta(m467.get("easy"));
        int hardProto = parseDelta(m467.get("hard"));
        if (easyCensus != null && easyProto != easyCensus) {
            issues.add("m467 easy delta " + easyProto + " != census easy " + easyCensus);
        }
        if (hardCensus != null && hardProto != hardCensus) {
            issues.add("PR-03: m467 claims difficulty=1+3 with hard=" + m467.get("hard")
                    + " (delta=" + hardProto + ") vs census Zombie hard melee=" + hardCensus);
        }
        Map<String, String> m451 = CrossCheckModel.parseKeyValues(
                signals.getOrDefault("m451-armor-reduction-set", ""));
        int m451Unarmored = parseDelta(m451.get("unarmored"));
        if (normalCensus != null && m451Unarmored != normalCensus) {
            issues.add("PR-03: m451 unarmored=" + m451.get("unarmored") + " (delta=" + m451Unarmored
                    + ", Easy) vs census Normal=" + normalCensus);
        }
        Properties m585 = StrictProperties.load(m585Props);
        Map<String, String> m585Sig = CrossCheckModel.parseKeyValues(
                signals.getOrDefault("m585-armor-durability-hit-set", ""));
        int m585Dur = Integer.parseInt(m585Sig.getOrDefault("after", "-1"))
                - Integer.parseInt(m585Sig.getOrDefault("before", "0"));
        if (m585.getProperty("narrative.claim", "").contains("Normal difficulty 2")
                && normalCensus != null && m585Dur != normalCensus) {
            issues.add("PR-03: m585 claims Normal difficulty 2 but armor durability delta=" + m585Dur
                    + " (Easy) vs census Normal=" + normalCensus);
        }
        return new CrossCheckModel.CheckResult("pr03-difficulty-labels", AXIS,
                "protocol smokes (m451/m467/m585) vs census combat (b1.7.3)",
                "protocol/suite.tsv; evidence/b1.7.3/vanilla/protocol/smokes/m585*/smoke.properties; "
                        + "census/entities/combat.tsv",
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? "protocol difficulty melee deltas match census combat.tsv"
                        : String.join("; ", issues));
    }

    private static int parseDelta(String expr) {
        if (expr == null) {
            return -1;
        }
        Matcher m = DELTA_PAIR.matcher(expr);
        return m.find() ? Integer.parseInt(m.group(1)) - Integer.parseInt(m.group(2)) : -1;
    }

    private static Map<String, Integer> loadZombieUnarmoredMelee(Path combatTsv) throws IOException {
        Map<String, Integer> byDiff = new LinkedHashMap<>();
        for (String line : CrossCheckModel.readLines(combatTsv)) {
            if (line.isBlank() || line.startsWith("subject_id\t")) {
                continue;
            }
            String[] cols = line.split("\t");
            if (cols.length >= 8 && "54".equals(cols[1]) && "none".equals(cols[5])
                    && "melee".equals(cols[6])) {
                byDiff.put(cols[4], Integer.parseInt(cols[7]));
            }
        }
        return byDiff;
    }

    private static Set<String> loadCensusDrops(Path dropsTsv) throws IOException {
        Set<String> drops = new LinkedHashSet<>();
        for (String line : CrossCheckModel.readLines(dropsTsv)) {
            if (line.isBlank() || line.startsWith("subject_id\t")) {
                continue;
            }
            String[] cols = line.split("\t");
            if (cols.length >= 9 && Integer.parseInt(cols[8]) > 0) {
                drops.add(cols[1] + ":" + cols[5] + ":" + cols[6]);
            }
        }
        return drops;
    }

    private static Set<String> loadCraftOutputs(Path craftingTsv) throws IOException {
        Set<String> recipes = new LinkedHashSet<>();
        for (String line : CrossCheckModel.readLines(craftingTsv)) {
            if (line.isBlank() || line.startsWith("recipe_index\t")) {
                continue;
            }
            String[] cols = line.split("\t");
            if (cols.length >= 12 && "true".equals(cols[10])) {
                recipes.add(cols[9] + "->" + cols[11]);
            }
        }
        return recipes;
    }

    private static boolean canHarvest(Path miningTsv, String itemId, String blockId) throws IOException {
        for (String line : CrossCheckModel.readLines(miningTsv)) {
            if (line.isBlank() || line.startsWith("subject_id\t")) {
                continue;
            }
            String[] cols = line.split("\t");
            if (cols.length >= 10 && itemId.equals(cols[1]) && blockId.equals(cols[3])) {
                return "true".equals(cols[9]);
            }
        }
        return false;
    }
}
