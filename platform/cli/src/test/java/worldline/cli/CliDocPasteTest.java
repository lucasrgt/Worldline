package worldline.cli;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.lazuria.playtest.Expect;
import org.lazuria.playtest.Playtest;
import org.lazuria.playtest.PlaytestSpec;

/** Paste-check tests proving {@code common-errors.md} and {@code cli.md} match real CLI output. */
public final class CliDocPasteTest {
    private CliDocPasteTest() {}

    public static void main(String[] arguments) throws Exception {
        runAll();
    }

    static void runAll() throws Exception {
        String commonErrors = Files.readString(
                Path.of("docs/guides/playtest/troubleshooting/common-errors.md"), StandardCharsets.UTF_8);
        String cliRef = Files.readString(
                Path.of("docs/reference/playtest/api-reference/cli.md"), StandardCharsets.UTF_8);
        Path root = Files.createTempDirectory("cli-doc-paste-");
        String testClasses = System.getProperty("worldline.test.classes", ".worldline/build/test-modules/cli");
        try {
            verifyCommonErrors(commonErrors, cliRef, root, testClasses);
            verifyCliReference(cliRef, root, testClasses);
        } finally {
            RuntimeAcquisition.deleteTree(root);
        }
        System.out.println("CliDocPasteTest passed");
    }

    private static void verifyCommonErrors(String doc, String cliDoc, Path root, String testClasses)
            throws Exception {
        Path lazuliProj = Files.createDirectories(root.resolve("lazuli-proj"));
        Files.writeString(lazuliProj.resolve("playtest.toml"), "loader = \"lazuli\"\n");
        var lazuli = runSpecInDir(lazuliProj, "--no-runtime");
        String lazuliMsg = "loader lazuli is not available yet: it is the planned host, the lazuli-loader, "
                + "which hosts ModLoader, ModLoaderMP, jar-mods, StationAPI and the 1.2.5 bridge together";
        require(doc.contains("worldline command failed: " + lazuliMsg), "common-errors lazuli");
        require(lazuli.err.contains(lazuliMsg), "real CLI lazuli: " + lazuli.err);

        Path mixProj = Files.createDirectories(root.resolve("mix-proj"));
        writeZip(mixProj.resolve("a.jar"), "mod_A.class", "");
        writeZip(mixProj.resolve("b.jar"), "fabric.mod.json", "{\"depends\":{\"stationapi\":\"*\"}}");
        Files.writeString(mixProj.resolve("playtest.toml"), "mods = [\"a.jar\", \"b.jar\"]\n");
        var mixed = runSpecInDir(mixProj, "--no-runtime");
        String mixedMsg = "mods mix archive types (a.jar: modloader, b.jar: stationapi); "
                + "mixing types needs loader = \"lazuli\"";
        require(doc.contains("worldline command failed: " + mixedMsg), "common-errors mixed");
        require(mixed.err.contains(mixedMsg), "real CLI mixed: " + mixed.err);

        Path badKeyProj = Files.createDirectories(root.resolve("bad-key"));
        Files.writeString(badKeyProj.resolve("playtest.toml"), "[runtime]\nsed = 1\n");
        var badKey = runSpecInDir(badKeyProj, "--no-runtime");
        require(doc.contains("playtest.toml:2: unknown key runtime.sed; did you mean runtime.seed?"),
                "common-errors typo key");
        require(badKey.err.contains("playtest.toml:2: unknown key runtime.sed; did you mean runtime.seed?"),
                "real CLI typo key: " + badKey.err);

        var noProv = worldline("test", "run", testClasses, HostSpec.class.getName(), "--provider=b1.7.3");
        require(noProv.status == 1 && noProv.err.contains("worldline command failed: no runtime provider for b1.7.3")
                && doc.contains("worldline command failed: no runtime provider for b1.7.3"),
                "common-errors no provider: " + noProv.err);

        var missingSpec = worldline("test", "run", testClasses, "example.Nope", "--no-runtime");
        require(missingSpec.status == 1 && missingSpec.err.contains("worldline command failed: example.Nope")
                && doc.contains("worldline command failed: example.Nope"),
                "common-errors missing spec: " + missingSpec.err);

        var bogusWorldline = worldline("test", "run", testClasses, HostSpec.class.getName(), "--bogus");
        require(bogusWorldline.status == 1
                && bogusWorldline.err.contains("worldline command failed: unknown test option: --bogus")
                && doc.contains("worldline command failed: unknown test option: --bogus")
                && cliDoc.contains("worldline command failed: unknown test option: --bogus"),
                "common-errors --bogus worldline: " + bogusWorldline.err);

        var bogusPlaytest = specRun("test", "run", testClasses, HostSpec.class.getName(), "--bogus");
        require(bogusPlaytest.status == 101
                && bogusPlaytest.err.contains("playtest failed: unknown test option: --bogus")
                && doc.contains("playtest failed: unknown test option: --bogus")
                && cliDoc.contains("playtest failed: unknown test option: --bogus"),
                "common-errors --bogus playtest: " + bogusPlaytest.err);

        Path art = root.resolve("art");
        var noMatch = worldline("test", "run", testClasses, HostSpec.class.getName(),
                "--no-runtime", "--name=zzz_never_matches", "--artifacts=" + art);
        require(noMatch.status == 101 && noMatch.out.contains("FATAL  no tests matched")
                && doc.contains("FATAL  no tests matched"), "common-errors no tests matched: " + noMatch.out);

        var onlyCi = worldline("test", "run", testClasses, OnlySpec.class.getName(),
                "--no-runtime", "--ci", "--artifacts=" + art);
        require(onlyCi.status == 101 && onlyCi.out.contains("FATAL  .only is forbidden in CI")
                && doc.contains("FATAL  .only is forbidden in CI"), "common-errors only in CI: " + onlyCi.out);

        var noRuntimeCall = worldline("test", "run", testClasses, RuntimeCallSpec.class.getName(),
                "--no-runtime", "--artifacts=" + art);
        require(noRuntimeCall.out.contains("java.lang.IllegalStateException: test did not configure a runtime provider")
                && doc.contains("java.lang.IllegalStateException: test did not configure a runtime provider"),
                "common-errors no-runtime tick: " + noRuntimeCall.out);

        Path snapDir = root.resolve("snaps");
        var missSnap = worldline("test", "run", testClasses, SnapSpec.class.getName(),
                "--no-runtime", "--snapshots=" + snapDir, "--artifacts=" + art);
        require(missSnap.out.contains("org.lazuria.playtest.WorldlineAssertionError: snapshot is missing; "
                + "rerun with --update-snapshots")
                && doc.contains("org.lazuria.playtest.WorldlineAssertionError: snapshot is missing; "
                        + "rerun with --update-snapshots"),
                "common-errors snapshot missing: " + missSnap.out);

        Path emptySrc = Files.createDirectories(root.resolve("empty-classes"));
        var emptySpecs = worldline("test", "run", emptySrc.toString(), "*", "--no-runtime");
        require(emptySpecs.err.contains("no PlaytestSpec classes discovered")
                && doc.contains("no PlaytestSpec classes discovered"),
                "common-errors no PlaytestSpec: " + emptySpecs.err);
    }

    private static void verifyCliReference(String cliDoc, Path root, String testClasses) throws Exception {
        var help = specRun("--help");
        require(help.status == 0 && help.out.contains("Playtest 0.3.1"), "cli help: " + help.out);
        for (String opt : List.of("--name=", "--file=", "--tag=", "--only=", "--without=", "--seed=",
                "--reporter=", "--json=", "--junit=", "--artifacts=", "--update-snapshots", "-u",
                "--timeout=", "--retry=", "--bail=", "--ci", "--allow-only", "--shuffle",
                "--pass-with-no-tests", "--no-unicode", "--debug-jvm")) {
            require(cliDoc.contains(opt.replace("=", "")) && help.out.contains(opt.replace("=", "")),
                    "cli.md and --help mismatch on " + opt);
        }
        Path art = root.resolve("cli-art"), json = root.resolve("r.json"), junit = root.resolve("j.xml");
        var fail2 = specRun("test", "run", testClasses, TwoFailSpec.class.getName(), "--no-runtime",
                "--reporter=default,json,junit", "--artifacts=" + art, "--json=" + json, "--junit=" + junit);
        require(fail2.status == 2 && cliDoc.contains("| `1` to `100` |"),
                "2 required failures exit=2: " + fail2.status);
        var allowOnly = specRun("test", "run", testClasses, OnlySpec.class.getName(),
                "--no-runtime", "--ci", "--allow-only", "--artifacts=" + art);
        require(allowOnly.status == 0, "--allow-only failed: " + allowOnly.out);
        var passEmpty = specRun("test", "run", testClasses, HostSpec.class.getName(),
                "--no-runtime", "--name=none", "--pass-with-no-tests", "--artifacts=" + art);
        require(passEmpty.status == 0, "--pass-with-no-tests failed: " + passEmpty.out);
    }

    public static final class HostSpec extends PlaytestSpec {
        @Override protected void define() {
            Playtest.test("ok", c -> Expect.expect(173L).toEqual(c.seed()));
        }
    }
    public static final class OnlySpec extends PlaytestSpec {
        @Override protected void define() {
            Playtest.test("only", c -> Expect.expect(1).toEqual(1)).only();
        }
    }
    public static final class RuntimeCallSpec extends PlaytestSpec {
        @Override protected void define() {
            Playtest.test("calls runtime", c -> c.tick());
        }
    }
    public static final class SnapSpec extends PlaytestSpec {
        @Override protected void define() {
            Playtest.test("snap", c -> Expect.expect("hello").toMatchSnapshot("greeting"));
        }
    }
    public static final class TwoFailSpec extends PlaytestSpec {
        @Override protected void define() {
            Playtest.test("f1", c -> Expect.expect(1).toEqual(2));
            Playtest.test("f2", c -> Expect.expect(1).toEqual(3));
            Playtest.test("opt", c -> Expect.expect(1).toEqual(4)).tag("optional");
        }
    }

    private record Result(int status, String out, String err) {}

    private static Result worldline(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(), err = new ByteArrayOutputStream();
        int status = WorldlineCli.run(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Result(status, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private static Result specRun(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(), err = new ByteArrayOutputStream();
        int status = SpecRun.run(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Result(status, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private static Result runSpecInDir(Path dir, String flag) throws Exception {
        String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String sep = java.io.File.pathSeparator;
        List<String> absCp = new java.util.ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(java.util.regex.Pattern.quote(sep)))
            if (!entry.isEmpty()) absCp.add(Path.of(entry).toAbsolutePath().normalize().toString());
        Process p = new ProcessBuilder(javaBin, "-Xmx256m", "-cp", String.join(sep, absCp),
                "worldline.cli.WorldlineCli", "test", flag).directory(dir.toFile()).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String err = new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Result(p.waitFor(), out, err);
    }

    private static void writeZip(Path target, String entry, String content) throws Exception {
        try (JarOutputStream zip = new JarOutputStream(Files.newOutputStream(target))) {
            zip.putNextEntry(new JarEntry(entry));
            zip.write(content.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
