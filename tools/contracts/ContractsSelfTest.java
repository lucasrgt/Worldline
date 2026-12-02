import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Proves the drift check fails closed on each one-sided change, against a throwaway repository. */
final class ContractsSelfTest {
    private static final String SCHEMA = """
            format demo-trace
            versions 1 2
            kind lines
            header demo-trace {version}
            evidence demo/*.trace
            writer src/Writer.java line\\("([a-z+-]+) "
            reader src/Reader.java subset case "([a-z+-]+)"
            enum state on off
            line p
              x int
              s state
              hp= int ?
              extra uint * v2
            line c+
              cx int
            line note
              text text ...
            line end last once
              lines uint
            """;
    private static final String PROPERTIES = """
            format demo-pin
            versions 2
            kind properties
            version-key schema
            evidence demo/*.pin
            writer src/Pin.java put\\("([a-z.{}]+)"
            param metric /[a-z]+/
            key game token required
            key coverage.{metric} /[0-9]+\\/[0-9]+/ optional
            """;
    private static final String WRITER = "line(\"p \"); line(\"c+ \"); line(\"note \"); line(\"end \");"
            + " line(\"demo-trace \");";

    private ContractsSelfTest() {}

    public static void main(String[] arguments) throws Exception {
        Path root = Files.createTempDirectory("worldline-contracts-");
        try {
            setUp(root);
            expect(root, null, "clean repository");
            change(root, "demo/a.trace", "demo-trace 2\np 1 on hp=3 4 5\nend 2\n", "demo/a.trace",
                    "demo-trace 2\np 1 on 4\nq 1\nend 3\n", "is not described: q 1", "undescribed line");
            change(root, "demo/a.trace", "demo-trace 2\np 1 on hp=3 4 5\nend 2\n", "demo/a.trace",
                    "demo-trace 3\nend 1\n", "version 3 is not in the schema", "unknown version");
            change(root, "demo/a.trace", "demo-trace 2\np 1 on hp=3 4 5\nend 2\n", "demo/a.trace",
                    "demo-trace 1\np 1 on 4\nend 2\n", "is not described: p 1 on 4", "field outside its version");
            change(root, "demo/a.trace", "demo-trace 2\np 1 on hp=3 4 5\nend 2\n", "demo/a.trace",
                    "demo-trace 2\nend 2\np 1 off\n", "must be last", "last line not last");
            change(root, "src/Writer.java", WRITER, "src/Writer.java", WRITER + " line(\"zz \");",
                    "writers emit undeclared [zz]",
                    "writer emits an undeclared tag");
            change(root, "src/Writer.java", WRITER, "src/Writer.java", WRITER.replace("line(\"note \");", ""),
                    "no writer emits [note]",
                    "schema tag no writer emits");
            change(root, "src/Reader.java", "case \"p\": case \"end\":", "src/Reader.java",
                    "case \"p\": case \"q\":", "handles undeclared [q]", "reader handles an undeclared tag");
            change(root, "demo/a.pin", "schema=2\ngame=b1.7.3\ncoverage.lines=3/4\n", "demo/a.pin",
                    "schema=2\ngame=b1.7.3\nclaim=x\n", "key claim is not described", "undescribed key");
            change(root, "demo/a.pin", "schema=2\ngame=b1.7.3\ncoverage.lines=3/4\n", "demo/a.pin",
                    "schema=2\ncoverage.lines=3/4\n", "required key game is missing", "missing required key");
            System.out.println("  contracts drift self-test: passed (9 one-sided changes rejected)");
        } finally {
            try (Stream<Path> stream = Files.walk(root)) {
                for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static void setUp(Path root) throws IOException {
        write(root, "contracts/formats/demo-trace.format", SCHEMA);
        write(root, "contracts/formats/demo-pin.format", PROPERTIES);
        write(root, "src/Writer.java", WRITER);
        write(root, "src/Reader.java", "case \"p\": case \"end\":");
        write(root, "src/Pin.java", "put(\"schema\"); put(\"game\"); put(\"coverage.\");");
        write(root, "demo/a.trace", "demo-trace 2\np 1 on hp=3 4 5\nend 2\n");
        write(root, "demo/b.trace", "demo-trace 1\nc+ -1\np 0 off\nnote free text here\nend 4\n");
        write(root, "demo/a.pin", "schema=2\ngame=b1.7.3\ncoverage.lines=3/4\n");
    }

    private static void change(Path root, String path, String clean, String same, String broken, String expected,
            String what) throws IOException {
        write(root, same, broken);
        try { expect(root, expected, what); } finally { write(root, path, clean); }
    }

    private static void expect(Path root, String expected, String what) throws IOException {
        ContractsCheck check = new ContractsCheck(root);
        check.run();
        boolean ok = expected == null ? check.problems.isEmpty()
                : check.problems.stream().anyMatch(problem -> problem.contains(expected));
        if (!ok) throw new IllegalStateException("contracts self-test (" + what + "): " + check.problems);
    }

    private static void write(Path root, String relative, String text) throws IOException {
        Path path = root.resolve(relative);
        Files.createDirectories(path.getParent());
        Files.writeString(path, text, StandardCharsets.UTF_8);
    }

}
