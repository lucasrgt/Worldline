package worldline.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * {@code worldline doctor SUBCOMMAND TARGET ...}: the Doctor (tools/packdoctor) of the Worldline checkout that
 * holds the working directory, or of WORLDLINE_HOME. The target, one mod archive, a folder or a manifest, sets the
 * scope. Without a subcommand, {@code worldline doctor [tests/worldline]} stays the project setup diagnosis.
 */
final class DoctorCommand {
    static final Set<String> SUBCOMMANDS = Set.of("check", "diff", "profile", "heal", "report", "integrity",
            "triage", "-h", "--help");
    private static final String ENTRY = "tools/packdoctor/pack_doctor.py";

    private DoctorCommand() {}

    static boolean handles(String[] arguments) {
        return arguments.length >= 2 && "doctor".equals(arguments[0]) && SUBCOMMANDS.contains(arguments[1]);
    }

    static int run(String[] arguments) throws IOException, InterruptedException {
        Path checkout = checkout();
        List<String> command = new ArrayList<>(List.of("python3", checkout.resolve(ENTRY).toString()));
        command.addAll(Arrays.asList(arguments).subList(1, arguments.length));
        ProcessBuilder builder = new ProcessBuilder(command).inheritIO();
        builder.environment().put("WORLDLINE_DOCTOR_PROG", "worldline doctor");
        return builder.start().waitFor();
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
