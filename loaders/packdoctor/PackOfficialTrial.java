import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;

/** Run one authenticated official-server variant in a private trial directory, on its world copy or a new world. */
final class PackOfficialTrial {
    /** Sets the twin JDK and lockstep agent that ServerLockstep's own selectors resolve before they launch. */
    private static void prepare(ServerLockstep server, Path root, Path classes, ServerLockstepGame game)
            throws Exception {
        TwinJava twin = TwinJava.resolve();
        if (twin.isModular()) {
            server.useTrial(twin, classes.resolve("lockstep-agent.jar"));
            return;
        }
        try (var channel = FileChannel.open(classes.resolve("trial-r8.lock"), StandardOpenOption.CREATE,
                StandardOpenOption.WRITE); var lock = channel.lock()) { // two trials may start together
            server.useTrial(twin, ServerLockstepBuild.prepareNonModular(root, classes, game, twin)[1]);
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 4 || Runtime.version().feature() != 21)
            throw new IllegalArgumentException("expected JDK 21 and VARIANT SCRIPT DIRECTORY TRACE");
        Path root = Path.of("").toAbsolutePath().normalize();
        Path script = Path.of(args[1]).toRealPath(), dir = Path.of(args[2]).toRealPath();
        if (!dir.startsWith(root.resolve("local/pack-doctor").toRealPath()))
            throw new IllegalArgumentException("a private trial directory under local/pack-doctor is required");
        Path trace = Path.of(args[3]).toAbsolutePath().normalize();
        if (!trace.getParent().equals(dir)) throw new IllegalArgumentException("trace must be trial-local");
        var game = ServerLockstepGame.of("b1.7.3");
        var variant = ServerLockstepVariant.load(root, game, args[0]);
        var files = new java.util.Properties();
        try (var input = Files.newInputStream(dir.resolve("archives.properties"))) { files.load(input); }
        // the script of a vanilla case names no seed for what a mod draws
        if (files.containsKey("mod-seed")) variant.fallbackModSeed = Long.valueOf(files.getProperty("mod-seed"));
        int count = Integer.parseInt(files.getProperty("count"));
        for (int index = 0; index < count; index++) {
            String id = files.getProperty(index + ".id"), hash = files.getProperty(index + ".sha256");
            Path archive = Path.of(files.getProperty(index + ".path")).toRealPath();
            var digest = HexDigest.sha256();
            try (var input = new java.security.DigestInputStream(Files.newInputStream(archive), digest)) {
                input.transferTo(java.io.OutputStream.nullOutputStream());
            }
            if (!HexDigest.hex(digest.digest()).equals(hash)) throw new IllegalStateException("archive changed: " + id);
            boolean overlay = "true".equals(files.getProperty(index + ".overlay")); // a jar-mod shadows official classes
            variant.archives.add(new ServerLockstepVariant.Archive("mod", id, hash, variant.hooks, overlay, archive));
        }
        Path classes = new ServerLockstepBuild(root, game.out(root), game).build();
        if (variant.launch.equals("knot")) ServerLockstepKnot.prepare(root, classes, variant, game.officialJar(root));
        var server = new ServerLockstep(game.id);
        prepare(server, root, classes, game);
        // A Pack Doctor run is a diagnostic, never evidence: the agent lists unlisted hazards instead of refusing,
        // for the pack's archives and for loader modules the base's evidence never loaded.
        // The optimization lab's phase clock and JFR options, one per line; absent for every other run.
        var options = new java.util.ArrayList<>(List.of("-Dlockstep.collect=true"));
        Path extra = dir.resolve("jvm.options");
        if (Files.isRegularFile(extra))
            options.addAll(Files.readAllLines(extra).stream().filter(line -> !line.isBlank()).toList());
        Process process = server.launch(classes, variant.twin(), script, trace, dir, options, List.of(), variant,
                Map.of());
        ServerLockstepProcesses.finish(List.of(process),List.of(trace),0);
    }
}
