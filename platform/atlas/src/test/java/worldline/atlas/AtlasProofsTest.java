package worldline.atlas;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/** Checks the frozen cases, the branch account and the Playtest capabilities of the loaded Atlas. */
final class AtlasProofsTest {
    private AtlasProofsTest() {}

    static void verify(AtlasStore store) throws Exception {
        cases(store);
        code(store);
        capabilities(store);
        unreadable();
        words();
    }

    private static void cases(AtlasStore store) throws Exception {
        Path root = Paths.get(".");
        Properties manifest = AtlasCaseFiles.properties(root.resolve(AtlasCaseImport.MANIFEST));
        for (String entry : AtlasCaseFiles.list(manifest.getProperty("entries")))
            present(store, manifest, "b1.7.3", entry, entry);
        for (String entry : AtlasCaseFiles.list(manifest.getProperty("1.2.5.entries")))
            present(store, manifest, "1.2.5", entry, "1.2.5/" + entry);
        for (String domain : new String[] {"rendering", "saves", "worldgen", "wire", "realtime", "lighting"})
            require(!AtlasIndex.search(store, "proof-" + domain, 5).isEmpty(), "no case of " + domain);
        AtlasRecord arrow = store.get("atlas.case.b1.7.3.vanilla.server-simulation.arrow-explosion");
        require(arrow.subject().startsWith("Regression for the floating-point NaN-bias")
                && arrow.refs().contains("atlas.subsystem.entities")
                && arrow.artifact().equals(AtlasSchema.SERVER), "case description");
        AtlasRecord loader = store.get("atlas.case.b1.7.3.modloadermp.client-simulation.combat");
        require(loader.control().contains(";divergence-tick=")
                && loader.refs().contains("atlas.case.b1.7.3.vanilla.client-simulation.combat"),
                "a loader case names its difference and the vanilla case");
        AtlasRecord newer = store.get("atlas.case.1.2.5.vanilla.client-simulation.basics-125");
        require("1.2.5".equals(newer.scope())
                && newer.canonical().equals(AtlasRecord.parse(newer.canonical()).canonical()),
                "a 1.2.5 record round-trips");
    }

    private static void present(AtlasStore store, Properties manifest, String game, String entry,
            String key) {
        String prefix = "atlas.case." + game + "." + AtlasSchema.token(entry) + ".";
        for (String name : AtlasCaseFiles.list(manifest.getProperty(key + ".cases")))
            store.get(prefix + AtlasSchema.token(name));
    }

    private static void code(AtlasStore store) throws Exception {
        String server = "";
        for (String line : AtlasProofs.render(store).split("\n"))
            if (line.startsWith("b1.7.3\tserver\t")) server = line;
        AtlasTable.Row account = AtlasTable.read(Paths.get("census/unreachable/account.tsv")).get(0);
        String[] sums = server.split("\t");
        require("server".equals(account.get("part")) && sums[3].equals(account.get("total"))
                && sums[4].equals(account.get("tested")) && "0".equals(sums[7]),
                "the classes do not add up to the branch account: " + server);
        require(store.get("atlas.code.1.2.5.server.World").scope().equals("1.2.5"), "1.2.5 class");
    }

    private static void capabilities(AtlasStore store) throws Exception {
        for (AtlasTable.Row row : AtlasTable.read(Paths.get("playtest/parity.tsv"))) {
            AtlasRecord record = store.get("atlas.capability." + row.get("capability"));
            require(AtlasGaps.list(store).contains(record) == !"exists".equals(row.get("status")),
                    "capability gap " + record.id());
        }
    }

    private static void unreadable() throws Exception {
        try {
            AtlasCaseFiles.read(Paths.get("."), new Properties(), "b1.7.3", "vanilla/new-domain",
                    "vanilla/new-domain");
        } catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains("without a reader"), "reason of the unread entry");
            return;
        }
        throw new AssertionError("an evidence entry without a reader was skipped");
    }

    private static void words() {
        require("a b: c...".equals(AtlasCaseFiles.text("a  b= c dddd", 8)), "cut between words");
        require("tile-entities".equals(AtlasTopics.ofClass("TileEntityChest"))
                && "entities".equals(AtlasTopics.ofClass("EntityArrow"))
                && "mob-ai".equals(AtlasTopics.ofClass("EntityAITasks"))
                && "lifecycle".equals(AtlasTopics.ofClass("Unknown")), "longest class prefix");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
