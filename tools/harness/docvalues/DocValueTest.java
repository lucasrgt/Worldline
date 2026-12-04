import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Self-tests for deterministic doc-value generation, --write rewriting, and --check failure diagnostics. */
public final class DocValueTest {
    private DocValueTest() { }

    public static void main(String[] arguments) throws Exception {
        Path root = Path.of("").toAbsolutePath().normalize();
        Map<String, String> first = DocValueCatalog.compute(root);
        Map<String, String> second = DocValueCatalog.compute(root);
        require(first.equals(second), "DocValueCatalog computation must be deterministic");
        require(first.size() > 1500, "DocValueCatalog expected > 1500 computed keys");
        for (String key : java.util.List.of("subsystems.total", "unreachable.rows", "eradelta.classes",
                "manifest.b173.vanilla.server-simulation.cases", "cov.125.client.cat.logic.dead_b",
                "cov.b173.server.sim.rem_reach_branches", "cov.b173.worldgen.lockstep_branches",
                "cov.b173.render.dead_b", "render.b173.scenes", "modsurface.b173.local.total")) {
            String v = first.get(key);
            if ("cov.b173.worldgen.lockstep_branches".equals(key)) {
                require(v != null && v.contains("/"), "Expected ratio for " + key + ", got: " + v);
                continue;
            }
            require(v != null && Integer.parseInt(v.replace(",", "")) > 0,
                    "Expected positive numeric value for key " + key + ", got: " + v);
        }

        DocValueSync.execute(root);

        Path tmp = Files.createTempDirectory("worldline-docvalues-test-");
        try {
            testWriteAndCheck(tmp);
            testFailureModes(tmp);
        } finally {
            SafeTreeDelete.delete(tmp);
        }
        System.out.println("  doc-value sync self-test: passed");
    }

    private static void testWriteAndCheck(Path tmp) throws Exception {
        Files.createDirectories(tmp.resolve("docs/reference"));
        Map<String, String> cat = Map.of("alpha.count", "42", "beta.pct", "99.1%", "a+probe", "2");
        String doc = "# Sample\n"
                + "Count <!-- worldline:value alpha.count -->stale<!-- /worldline:value -->.\n"
                + "Pct **<!-- worldline:value beta.pct -->0.0%<!-- /worldline:value -->**.\n"
                + "Probe <!-- worldline:value a+probe -->0<!-- /worldline:value -->.\n"
                + "Inline ``<!-- worldline:value unknown.example -->0<!-- /worldline:value -->`` skip.\n"
                + "```markdown\n"
                + "<!-- worldline:value unknown.fenced -->99<!-- /worldline:value -->\n"
                + "```\n";
        Path file = tmp.resolve("docs/reference/sample.md");
        Files.writeString(file, doc, StandardCharsets.UTF_8);

        expectFailure(tmp, cat, "sample.md:2: key 'alpha.count' expected '42' but found 'stale'");
        DocValueSync.Result wrote = DocValueSync.runWithCatalog(tmp, cat, true);
        require(wrote.updatedMarkers() == 3 && wrote.updatedFiles() == 1,
                "expected 3 updated markers in 1 file");
        DocValueSync.Result checked = DocValueSync.runWithCatalog(tmp, cat, false);
        require(checked.markers() == 3, "expected 3 verified markers after write");
        DocValueSync.Result idempotent = DocValueSync.runWithCatalog(tmp, cat, true);
        require(idempotent.updatedMarkers() == 0 && idempotent.updatedFiles() == 0,
                "second --write must be idempotent");
        String after = Files.readString(file, StandardCharsets.UTF_8);
        require(after.contains("Count <!-- worldline:value alpha.count -->42<!-- /worldline:value -->."),
                "alpha.count rewrite mismatch");
        require(after.contains("Probe <!-- worldline:value a+probe -->2<!-- /worldline:value -->."),
                "plus-key rewrite mismatch");
        require(after.contains("unknown.fenced"), "fenced block must remain untouched");
    }

    private static void testFailureModes(Path tmp) throws Exception {
        Map<String, String> cat = Map.of("k", "1");
        Path readme = tmp.resolve("README.md");
        Path other = tmp.resolve("docs/reference/sample.md");
        String beforeOther = Files.readString(other, StandardCharsets.UTF_8);

        Files.writeString(readme, "<!-- worldline:value k -->0<!-- /worldline:value -->\n",
                StandardCharsets.UTF_8);
        Files.writeString(other, "<!-- worldline:value missing.key -->1<!-- /worldline:value -->\n",
                StandardCharsets.UTF_8);
        try {
            DocValueSync.runWithCatalog(tmp, cat, true);
            throw new IllegalStateException("Expected write failure on invalid marker");
        } catch (IllegalStateException expected) {
            require("<!-- worldline:value k -->0<!-- /worldline:value -->\n"
                    .equals(Files.readString(readme, StandardCharsets.UTF_8)),
                    "failed --write must not partially rewrite clean files");
        }
        Files.writeString(other, beforeOther, StandardCharsets.UTF_8);

        Files.writeString(readme, "<!-- worldline:value missing.key -->1<!-- /worldline:value -->\n",
                StandardCharsets.UTF_8);
        expectFailure(tmp, cat, "README.md:1: unknown doc-value key 'missing.key'");

        Files.writeString(readme, "<!-- worldline:value k -->1\n", StandardCharsets.UTF_8);
        expectFailure(tmp, cat, "README.md:1: unclosed worldline:value marker for key 'k'");

        Files.writeString(readme, "<!-- worldline:value bad key -->1<!-- /worldline:value -->\n",
                StandardCharsets.UTF_8);
        expectFailure(tmp, cat, "README.md:1: malformed worldline:value open marker");

        Files.writeString(readme, "text <!-- /worldline:value -->\n", StandardCharsets.UTF_8);
        expectFailure(tmp, cat, "README.md:1: unexpected closing worldline:value marker");

        Files.writeString(readme,
                "<!-- worldline:value k --><!-- worldline:value k -->1<!-- /worldline:value -->\n",
                StandardCharsets.UTF_8);
        expectFailure(tmp, cat, "README.md:1: nested worldline:value marker inside key 'k'");
    }

    private static void expectFailure(Path root, Map<String, String> cat, String needle)
            throws Exception {
        try {
            DocValueSync.runWithCatalog(root, cat, false);
        } catch (IllegalStateException expected) {
            require(expected.getMessage().contains(needle),
                    "expected error containing '" + needle + "', got: " + expected.getMessage());
            return;
        }
        throw new IllegalStateException("Expected failure containing: " + needle);
    }

    private static void require(boolean ok, String msg) {
        if (!ok) {
            throw new IllegalStateException(msg);
        }
    }
}
