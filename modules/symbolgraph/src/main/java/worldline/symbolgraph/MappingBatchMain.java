package worldline.symbolgraph;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** Runtime entry point for the complete semantic mapping batch and its retractions. */
public final class MappingBatchMain {
    private MappingBatchMain() {}

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 9) {
            System.err.println("usage: MappingBatchMain <client.jar> <server.jar> <intermediary.jar>"
                    + " <nostalgia.jar> <feather.jar> <retromcp.properties> <retromcp.tiny>"
                    + " <batch.properties> <retractions.properties>");
            System.exit(2);
        }
        Path client = Paths.get(arguments[0]), server = Paths.get(arguments[1]);
        Path intermediaryPath = Paths.get(arguments[2]), nostalgiaPath = Paths.get(arguments[3]);
        Path featherPath = Paths.get(arguments[4]), retroPin = Paths.get(arguments[5]);
        Path retroPath = Paths.get(arguments[6]);
        MappingPin.load(retroPin).verify(retroPath);
        TinyMapping intermediary = MappingArchive.read(intermediaryPath, "mappings/mappings.tiny");
        TinyMapping nostalgia = MappingArchive.read(nostalgiaPath, "mappings/mappings.tiny");
        TinyMapping feather = MappingArchive.read(featherPath, "mappings/mappings.tiny");
        TinyMapping retro;
        try (Reader reader = Files.newBufferedReader(retroPath, StandardCharsets.UTF_8)) {
            retro = new TinyV2Reader().read(reader);
        }
        MappingCoverageReport coverage = MappingCoverageReport.create(client, server,
                intermediaryPath, nostalgiaPath, retroPin, retroPath);
        SymbolGraph base = new SymbolGraphBuilder().build(intermediary, nostalgia);
        SymbolGraph graph = new RetroMcpImport().apply(base, intermediary, retro).graph();
        MappingBatchReport report = MappingBatchReport.create(
                coverage, intermediary, nostalgia, feather, graph, 100);
        System.out.println("  semantic mapping batch exact policy:\n" + MappingBatchGate.policy(report));
        MappingBatchGate.verify(report, Paths.get(arguments[7]));
        System.out.println("  semantic mapping batch: " + report.metric("selected.total") + "/"
                + report.metric("qualified.total") + " qualified; report " + report.sha256());
        for (String id : report.excludedIds())
            System.out.println("  retracted Nostalgia-only identity: " + id);
        MappingBatchGate.verifyRetractions(report, Paths.get(arguments[8]));
    }
}
