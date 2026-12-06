import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Isolated positive and fail-closed checks for PlaytestParityCheck. */
public final class PlaytestParityCheckTest {
    private static final String GOOD = PlaytestParityCheck.HEADER + "\n"
            + "server-scenario\tserver-simulation\tworldline playtest run\texists\tproof/Spec.java\tdocs/guide.md\n"
            + "wire-packets\twire\tctx.packets()\tplanned\t\t\n"
            + "loader-stationapi\tstationapi\tloader = \"stationapi\"\tpartial\tproof/Spec.java,proof/Smoke.java\t\n"
            + "doctor-checks\tdoctor\tworldline doctor check\texists\tproof/Smoke.java\t\n";

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        Path root = Files.createTempDirectory("worldline-playtest-parity-").toAbsolutePath();
        try {
            fixture(root);
            require(PlaytestParityCheck.check(root, true).isEmpty(), "valid matrix did not write the page");
            require(PlaytestParityCheck.check(root, false).isEmpty(), "regenerated page did not pass");
            String page = Files.readString(root.resolve(PlaytestParityCheck.PAGE), StandardCharsets.UTF_8);
            require(page.contains("| `wire-packets` | `wire` | `ctx.packets()` | planned |  |  |")
                    && page.contains("[`proof/Spec.java`](../../../proof/Spec.java)"), "unexpected table " + page);
            fails(root, GOOD.replace("wire-packets\twire", "wire-packets\tserver-simulation"),
                    "evidence domain wire from evidence/manifest.properties has no row");
            fails(root, GOOD.replace("loader-stationapi\tstationapi", "loader-stationapi\tdoctor"),
                    "evidence variant stationapi");
            fails(root, GOOD.replace("doctor-checks\tdoctor", "doctor-checks\tgpu"), ":5: unknown engine 'gpu'");
            fails(root, GOOD.replace("proof/Smoke.java\t\n", "proof/Gone.java\t\n"),
                    ":5: proof path proof/Gone.java does not exist");
            fails(root, GOOD.replace("\texists\tproof/Smoke.java", "\texists\t"), ":5: status exists needs a proof");
            fails(root, GOOD.replace("\tplanned\t\t", "\tplanned\tproof/Spec.java\t"),
                    ":3: a planned row has a proof");
            fails(root, GOOD.replace("docs/guide.md", "docs/gone.md"), ":2: doc path docs/gone.md does not exist");
            fails(root, GOOD.replace("\tpartial\t", "\tdone\t"), ":4: invalid status 'done'");
            fails(root, GOOD.replace("doctor-checks", "server-scenario"),
                    ":5: capability server-scenario duplicates line 2");
            fails(root, GOOD.replace("proof/Spec.java,proof/Smoke.java", "../outside.java"), "not a plain");
            fails(root, GOOD.replace("\tctx.packets()", "\tctx.packets()\textra"), ":3: has 7 columns");
            write(root, PlaytestParityCheck.MATRIX, GOOD.replace("ctx.packets()", "ctx.packetLog()"));
            expect(root, "capability-parity.md:4: the table differs from contracts/playtest/parity.tsv");
        } finally { delete(root); }
        System.out.println("  playtest parity self-test: passed");
    }

    private static void fixture(Path root) throws IOException {
        write(root, PlaytestParityCheck.MANIFEST, "schema=2\ngames=b1.7.3,1.2.5\ngame=b1.7.3\n"
                + "entries=vanilla/server-simulation,stationapi+probe/server-simulation\n"
                + "1.2.5.entries=vanilla/wire\n");
        write(root, PlaytestParityCheck.MATRIX, GOOD);
        write(root, PlaytestParityCheck.PAGE, "# Matrix\n\n" + PlaytestParityCheck.OPEN + "\n"
                + PlaytestParityCheck.CLOSE + "\n");
        write(root, "proof/Spec.java", "class Spec { }\n");
        write(root, "proof/Smoke.java", "class Smoke { }\n");
        write(root, "docs/guide.md", "# Guide\n");
    }

    private static void fails(Path root, String matrix, String expected) throws IOException {
        write(root, PlaytestParityCheck.MATRIX, matrix);
        expect(root, expected);
        write(root, PlaytestParityCheck.MATRIX, GOOD);
    }

    private static void expect(Path root, String expected) throws IOException {
        List<String> problems = PlaytestParityCheck.check(root, false);
        require(problems.stream().anyMatch(problem -> problem.contains(expected) && problem.contains("; fix: ")),
                "expected a problem with '" + expected + "' and a fix, got " + problems);
    }

    private static void write(Path root, String relative, String text) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    private static void delete(Path path) throws IOException {
        if (Files.isDirectory(path, java.nio.file.LinkOption.NOFOLLOW_LINKS))
            try (DirectoryStream<Path> children = Files.newDirectoryStream(path)) {
                for (Path child : children) delete(child);
            }
        Files.deleteIfExists(path);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
