import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Run one authenticated official-server variant against a private copy of the input world. */
final class PackOfficialTrial {
    public static void main(String[] args) throws Exception {
        if (args.length != 4 || Runtime.version().feature() != 21)
            throw new IllegalArgumentException("expected JDK 21 and VARIANT SCRIPT DIRECTORY TRACE");
        Path root = Path.of("").toAbsolutePath().normalize();
        Path script = Path.of(args[1]).toRealPath(), dir = Path.of(args[2]).toRealPath();
        if (!dir.startsWith(root.resolve("local/pack-doctor").toRealPath()) ||
                !Files.isRegularFile(dir.resolve("world/level.dat")))
            throw new IllegalArgumentException("a private trial directory with a saved world is required");
        Path trace = Path.of(args[3]).toAbsolutePath().normalize();
        if (!trace.getParent().equals(dir)) throw new IllegalArgumentException("trace must be trial-local");
        var game = ServerLockstepGame.of("b1.7.3");
        var variant = ServerLockstepVariant.load(root, game, args[0]);
        var files = new java.util.Properties();
        try (var input = Files.newInputStream(dir.resolve("archives.properties"))) { files.load(input); }
        int count = Integer.parseInt(files.getProperty("count"));
        for (int index = 0; index < count; index++) {
            String id = files.getProperty(index + ".id"), hash = files.getProperty(index + ".sha256");
            Path archive = Path.of(files.getProperty(index + ".path")).toRealPath();
            var digest = HexDigest.sha256();
            try (var input = new java.security.DigestInputStream(Files.newInputStream(archive), digest)) {
                input.transferTo(java.io.OutputStream.nullOutputStream());
            }
            if (!HexDigest.hex(digest.digest()).equals(hash)) throw new IllegalStateException("archive changed: " + id);
            variant.archives.add(new ServerLockstepVariant.Archive("mod", id, hash, variant.hooks, archive));
        }
        Path classes = new ServerLockstepBuild(root, game.out(root), game).build();
        if (variant.launch.equals("knot")) ServerLockstepKnot.prepare(root, classes, variant, game.officialJar(root));
        var server = new ServerLockstep(game.id);
        Process process = server.launch(classes, variant.twin(), script, trace, dir, List.of(), List.of(), variant, Map.of());
        ServerLockstepProcesses.finish(List.of(process),List.of(trace),0);
        if (!ServerLockstepProcesses.sha(trace).equals(HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(trace)))))
            throw new IllegalStateException("trace digest changed");
    }
}
