package worldline.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import worldline.projectconfig.ConfigLoader;
import worldline.projectconfig.ConfigLocations;
import worldline.projectconfig.ConfigSchema;
import worldline.projectconfig.ProjectConfig;

/**
 * {@code worldline doctor SUBCOMMAND TARGET ...}: the Doctor (loaders/packdoctor) of the Worldline checkout that
 * holds the working directory, or of WORLDLINE_HOME. The target, one mod archive, a folder or a manifest, sets the
 * scope. Without a subcommand, {@code worldline doctor [tests/worldline]} stays the project setup diagnosis.
 */
final class DoctorCommand {
    static final Set<String> SUBCOMMANDS = Set.of("check", "diff", "profile", "heal", "report", "integrity",
            "triage", "-h", "--help");
    private static final String ENTRY = "loaders/packdoctor/pack_doctor.py";
    private static final Set<String> BASE = Set.of("check", "diff", "heal", "integrity", "profile");
    private static final Set<String> SUPPRESSIONS = Set.of("check", "diff", "triage");

    private DoctorCommand() {}

    static boolean handles(String[] arguments) {
        return arguments.length >= 2 && "doctor".equals(arguments[0]) && SUBCOMMANDS.contains(arguments[1]);
    }

    static int run(String[] arguments) throws IOException, InterruptedException {
        Path checkout = checkout();
        List<String> command = new ArrayList<>(List.of("python3", checkout.resolve(ENTRY).toString()));
        command.addAll(Arrays.asList(arguments).subList(1, arguments.length));
        command.addAll(projectDefaults(Paths.get("").toAbsolutePath(), arguments));
        ProcessBuilder builder = new ProcessBuilder(command).inheritIO();
        builder.environment().put("WORLDLINE_DOCTOR_PROG", "worldline doctor");
        return builder.start().waitFor();
    }

    /** {@code --base} and {@code --suppressions} from the [doctor] table of playtest.toml in {@code folder}. */
    static List<String> projectDefaults(Path folder, String[] arguments) throws IOException {
        List<String> defaults = new ArrayList<>();
        if (!Files.isRegularFile(folder.resolve(ConfigSchema.PROJECT_FILE))) return defaults;
        ProjectConfig config = ConfigLoader.load(folder, ConfigLocations.current());
        String sub = arguments[1]; List<String> given = Arrays.asList(arguments);
        boolean baseGiven = given.stream().anyMatch(item -> item.equals("--base") || item.startsWith("--base="));
        if (BASE.contains(sub) && !baseGiven && !config.string("doctor.base").isEmpty())
            defaults.add("--base=" + config.string("doctor.base"));
        if (SUPPRESSIONS.contains(sub)) for (String file : config.strings("doctor.suppressions"))
            defaults.add("--suppressions=" + folder.resolve(file).normalize());
        return defaults;
    }

    static Path checkout() {
        String home = System.getenv("WORLDLINE_HOME");
        if (home != null && !home.isBlank()) {
            Path root = Paths.get(home).toAbsolutePath().normalize();
            if (Files.isRegularFile(root.resolve(ENTRY))) return root;
            throw new IllegalArgumentException("WORLDLINE_HOME has no " + ENTRY + ": " + root);
        }
        for (Path at = Paths.get("").toAbsolutePath(); at != null; at = at.getParent())
            if (Files.isRegularFile(at.resolve(ENTRY))) return at;
        throw new IllegalArgumentException("worldline doctor runs from a Worldline checkout; set WORLDLINE_HOME");
    }
}
