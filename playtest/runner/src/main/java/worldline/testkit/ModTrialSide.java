package worldline.testkit;

import java.util.List;
import java.util.Map;
import worldline.testmodel.EvidenceDomain;

/** The server and the client of the official game, and the Pack Doctor driver that starts each with mods. */
enum ModTrialSide {
    SERVER("server-simulation", "PackOfficialTrial", ".worldline/gate/classes", "WORLDLINE_LOCKSTEP_EVIDENCE_ROOT"),
    CLIENT("client-simulation", "PackClientTrial", ".worldline/clientstep/runner", "CLIENTSTEP_EVIDENCE_ROOT");

    /** The evidence folder of the loaders. */
    final String folder;
    final String driver;
    /** The compiled harness the driver uses. */
    final String classes;
    private final String variable;

    ModTrialSide(String folder, String driver, String classes, String variable) {
        this.folder = folder;
        this.driver = driver;
        this.classes = classes;
        this.variable = variable;
    }

    static ModTrialSide of(EvidenceDomain domain) {
        return domain == EvidenceDomain.CLIENT_SIMULATION ? CLIENT : SERVER;
    }

    /** Why mods cannot run in a case, or null when they can. */
    static String skipped(FrozenCase item) {
        boolean script = switch (item.domain()) {
            case "server-simulation", "lighting", FrozenServerCheck.DOMAIN -> true;
            case "client-simulation" -> !item.source().contains("/connect/") && !item.source().contains("/window/");
            default -> false;
        };
        return script ? null : "mods run in the cases of server-simulation, lighting and protocol, and in those"
                + " of client-simulation that neither join a server nor open a window";
    }

    String jar() {
        return "local/artifacts/minecraft-b1.7.3-" + name().toLowerCase(java.util.Locale.ROOT) + ".jar";
    }

    List<String> arguments(String loader, String script, String directory, String trace) {
        List<String> common = List.of(loader, script, directory, trace);
        return this == SERVER ? common : List.of("b1.7.3", loader, script, directory, trace);
    }

    /** What the driver reads from the environment; a client prints an unlisted hazard and goes on. */
    Map<String, String> environment(String variants) {
        return this == SERVER ? Map.of(variable, variants) : Map.of(variable, variants, "CLIENTSTEP_COLLECT", "1");
    }
}
