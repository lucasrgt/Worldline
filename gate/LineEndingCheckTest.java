import java.util.List;

/** Self-test for {@link LineEndingCheck}. */
public final class LineEndingCheckTest {
    private static final String WRITER = String.join("\n",
            "final class Writer {",
            "  void save(Path file, List<String> lines, byte[] bytes, String text) throws Exception {",
            "    Files.write(file, lines, StandardCharsets.UTF_8);",
            "    Files.write(file, lines);",
            "    Files.write(file, bytes);",
            "    Files.write(file, text.getBytes(StandardCharsets.UTF_8));",
            "    Files.write(file, bytes, StandardOpenOption.APPEND);",
            "    Files.write(file, List.of(\"a\", \"b\"));",
            "    Files.write(file.resolve(name(1, 2)), names.stream().sorted().toList(), StandardOpenOption.CREATE);",
            "    // Files.write(file, lines, StandardCharsets.UTF_8);",
            "    String doc = \"Files.write(file, lines, StandardCharsets.UTF_8)\";",
            "    Files.writeString(file, String.join(\"\\n\", lines) + \"\\n\", StandardCharsets.UTF_8);",
            "    var sorted = new TreeSet<String>(lines);",
            "    Files.write(file, sorted, StandardOpenOption.CREATE);",
            "  }",
            "}");
    private static final String BYTES = String.join("\n",
            "final class Bytes {",
            "  void save(Path file, byte[] lines) throws Exception {",
            "    Files.write(file, lines);",
            "    Files.write(file, encode(lines, 3), StandardOpenOption.CREATE);",
            "  }",
            "}");

    private LineEndingCheckTest() { }

    public static void main(String[] arguments) {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        List<String> sites = LineEndingCheck.scan("Writer.java", WRITER);
        List<String> expected = List.of("Writer.java:3", "Writer.java:4", "Writer.java:8", "Writer.java:9",
                "Writer.java:14");
        if (!sites.equals(expected))
            throw new IllegalStateException("expected the line writes " + expected + ", got " + sites);
        List<String> bytes = LineEndingCheck.scan("Bytes.java", BYTES);
        if (!bytes.isEmpty())
            throw new IllegalStateException("byte writes were reported as line writes: " + bytes);
        for (String file : List.of("gate/Gate.java", "oracles/harness/GameJdk.java", "toolchains/Bootstrap.java",
                "playtest/packaging/PlaytestPackage.java", "release/packaging/CliDistPackage.java"))
            if (!LineEndingCheck.covered(file)) throw new IllegalStateException(file + " is not covered");
        for (String file : List.of("oracles/protocol/scenarios/m1/src/Smoke.java",
                "games/b1.7.3/adapters/server/src/main/java/worldline/b173server/B173AdmissionServer.java",
                "platform/cli/src/main/java/worldline/cli/WorldlineCli.java"))
            if (LineEndingCheck.covered(file)) throw new IllegalStateException(file + " must stay out");
        System.out.println("  line ending self-test: passed");
    }
}
