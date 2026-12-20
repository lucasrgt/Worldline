package worldline.cli;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import worldline.projectconfig.ProjectConfig;

/** Covers Playtest 2.0 CLI, source compilation, lockfile, Doctor budgets, HTML/GHA reports and exit codes. */
final class ModpackCliTest {
    private ModpackCliTest() {}

    static void runAll() throws Exception {
        Path root = Files.createTempDirectory("playtest-modpack-cli-");
        try {
            testTemurinAssetSelection();
            testMultiEntryZipUnpack(root);
            testSourceCompileExitCodesHtmlAndTraces(root);
            testLockDownloadAndBudgetChecks(root);
            testDoctorAllowAndAgainstDiff(root);
            testMatrixAndSeedParsing(root);
        } finally {
            delete(root);
        }
        System.out.println("ModpackCliTest passed");
    }

    private static void testTemurinAssetSelection() {
        var linuxX64 = RuntimeAcquisition.temurinAsset("Linux", "amd64");
        var linuxArm = RuntimeAcquisition.temurinAsset("Linux", "aarch64");
        var macArm = RuntimeAcquisition.temurinAsset("Mac OS X", "aarch64");
        var win = RuntimeAcquisition.temurinAsset("Windows 11", "amd64");
        require(linuxX64.sha256().length() == 64 && linuxX64.tag().equals("linux-x64"), "linux-x64");
        require(linuxArm.sha256().length() == 64 && linuxArm.tag().equals("linux-aarch64"), "linux-arm");
        require(macArm.sha256().length() == 64 && macArm.tag().equals("macos-x64"), "mac arm64 Rosetta fallback");
        require(win.sha256().length() == 64 && win.zip() && win.tag().equals("windows-x64"), "win");
    }

    private static void testMultiEntryZipUnpack(Path root) throws Exception {
        Path zip = root.resolve("temurin-win.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new ZipEntry("jdk8u/")); out.closeEntry();
            out.putNextEntry(new ZipEntry("jdk8u/bin/")); out.closeEntry();
            out.putNextEntry(new ZipEntry("jdk8u/bin/java.exe"));
            out.write("exe-bytes".getBytes(StandardCharsets.UTF_8)); out.closeEntry();
            out.putNextEntry(new ZipEntry("jdk8u/jre/lib/rt.jar"));
            out.write("rt-bytes".getBytes(StandardCharsets.UTF_8)); out.closeEntry();
            out.putNextEntry(new ZipEntry("jdk8u/release"));
            out.write("JAVA_VERSION=1.8.0".getBytes(StandardCharsets.UTF_8)); out.closeEntry();
        }
        Path dest = root.resolve("unzipped");
        Files.createDirectories(dest);
        RuntimeAcquisition.unpackZip(zip, dest);
        require("exe-bytes".equals(Files.readString(dest.resolve("jdk8u/bin/java.exe"))), "entry 1");
        require("rt-bytes".equals(Files.readString(dest.resolve("jdk8u/jre/lib/rt.jar"))), "entry 2");
        require("JAVA_VERSION=1.8.0".equals(Files.readString(dest.resolve("jdk8u/release"))), "entry 3");
    }

    private static void testSourceCompileExitCodesHtmlAndTraces(Path root) throws Exception {
        Path project = root.resolve("spec-proj");
        Path src = project.resolve("src/playtest/java/sample");
        Files.createDirectories(src);
        Files.writeString(src.resolve("MixedSpec.java"),
                "package sample;\nimport org.lazuria.playtest.PlaytestSpec;\n"
                + "import static org.lazuria.playtest.Playtest.*;\n"
                + "import static org.lazuria.playtest.Expect.expect;\n"
                + "public final class MixedSpec extends PlaytestSpec {\n"
                + "  @Override protected void define() {\n"
                + "    test(\"pass\", c -> expect(1).toEqual(1));\n"
                + "    test(\"req fail\", c -> expect(1).toEqual(2));\n"
                + "    test(\"opt fail\", c -> expect(1).toEqual(3)).tag(\"optional\");\n"
                + "  }\n}\n", StandardCharsets.UTF_8);
        Path artifacts = project.resolve("artifacts"), html = project.resolve("build/playtest/report.html");
        Path json = project.resolve("build/playtest/report.json"), junit = project.resolve("build/playtest/junit.xml");
        ByteArrayOutputStream out = new ByteArrayOutputStream(), err = new ByteArrayOutputStream();
        int code = SpecRun.run(new String[] {"test", "run", src.getParent().toString(), "*",
                "--no-runtime", "--reporter=default,json,junit", "--artifacts=" + artifacts,
                "--json=" + json, "--junit=" + junit, "--html=" + html},
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        String stdout = out.toString(StandardCharsets.UTF_8);
        require(code == 1, "expected exactly 1 required failure, got " + code + " err=" + err);
        require(stdout.contains("PLAYTEST  v0.3.1"), "header missing: " + stdout);
        require(Files.isRegularFile(html) && Files.readString(html).contains("req fail"), "html report missing");
        require(Files.isRegularFile(json) && Files.isRegularFile(junit), "json/junit missing");
        int badCode = SpecRun.run(new String[] {"test", "run", src.getParent().toString(), "*", "--bogus"},
                new PrintStream(out), new PrintStream(err));
        require(badCode == 101, "CLI option error should exit 101, got " + badCode);
    }

    private static void testLockDownloadAndBudgetChecks(Path root) throws Exception {
        Path project = root.resolve("pack-dl");
        Files.createDirectories(project.resolve("pack/mods"));
        Path dlFile = root.resolve("remote-alpha-1.0.jar");
        writeJar(dlFile, "mod_Alpha.class", new byte[] {1, 2, 3});
        Path localJar = project.resolve("pack/mods/beta.jar");
        writeJar(localJar, "mod_Beta.class", new byte[] {4, 5, 6});
        Path oldJar = project.resolve("pack/mods/old-beta.jar");
        writeJar(oldJar, "mod_Old.class", new byte[] {7, 8});
        Files.writeString(project.resolve("playtest.toml"),
                "[modpack]\nname = \"Pack\"\nloader = \"modloader\"\n"
                + "mods = [\"pack/mods/*.jar\"]\nexclude = [\"pack/mods/old-*.jar\"]\n"
                + "[modpack.order]\n\"alpha\" = { after = [\"beta\"] }\n"
                + "[modpack.download]\n\"alpha\" = \"" + dlFile.toUri() + "\"\n"
                + "[doctor.budget]\ntick = \"5ms\"\nmemory = \"150MB\"\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int lockExit = SpecRun.run(new String[] {"lock", "--root=" + project},
                new PrintStream(out), new PrintStream(out));
        require(lockExit == 0 && Files.isRegularFile(ModpackLock.path(project)), "wrote playtest.lock");
        var resolved = ModpackSupport.resolve(
                worldline.projectconfig.ConfigLoader.load(project,
                        new worldline.projectconfig.ConfigLocations(java.util.Map.of(), "Linux", root)),
                new worldline.projectconfig.ConfigLocations(java.util.Map.of(), "Linux", root),
                List.of(), List.of(), false);
        require(resolved.mods().size() == 2 && resolved.mods().get(0).id().equals("beta")
                && resolved.mods().get(1).id().equals("alpha"), "exclude + topo order: " + resolved.mods());
        writeJar(localJar, "mod_Beta.class", new byte[] {9, 9, 9});
        List<String> problems = ModpackLock.verify(project,
                ModpackSupport.resolve(
                        worldline.projectconfig.ConfigLoader.load(project,
                                new worldline.projectconfig.ConfigLocations(java.util.Map.of(), "Linux", root)),
                        new worldline.projectconfig.ConfigLocations(java.util.Map.of(), "Linux", root),
                        List.of(), List.of(), false).mods());
        require(problems.size() == 1 && problems.get(0).contains("Mod changed: beta"),
                "expected Mod changed: " + problems);
        List<String> budgetBroken = new ArrayList<>();
        ProjectConfig cfg = worldline.projectconfig.ConfigLoader.load(project,
                new worldline.projectconfig.ConfigLocations(java.util.Map.of(), "Linux", root));
        ModpackDiffHeal.checkBudgets(cfg, List.of(java.util.Map.of("mod", "alpha", "tickMs", 7.2, "rssMb", 200.0)),
                budgetBroken);
        require(budgetBroken.size() == 2 && budgetBroken.get(0).contains("Over budget: alpha"),
                "budget findings: " + budgetBroken);
    }

    private static void testDoctorAllowAndAgainstDiff(Path root) throws Exception {
        Path repo = Files.createDirectories(root.resolve("git pack"));
        Files.createDirectories(repo.resolve("mods"));
        writeJar(repo.resolve("mods/one.jar"), "mod_One.class", new byte[] {1});
        Files.writeString(repo.resolve("playtest.toml"),
                "[modpack]\nname = \"GitPack\"\nmods = [\"mods/*.jar\"]\n"
                + "[doctor.allow]\n\"class-overlap:EntityArrow\" = \"intentional\"\n");
        git(repo, "init");
        git(repo, "config", "user.email", "test@example.com");
        git(repo, "config", "user.name", "Test");
        git(repo, "add", ".");
        git(repo, "commit", "-m", "init");
        ByteArrayOutputStream out = new ByteArrayOutputStream(), err = new ByteArrayOutputStream();
        int docExit = SpecRun.run(new String[] {"doctor", "--root=" + repo, "--against", "HEAD"},
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        String doctorText = out.toString(StandardCharsets.UTF_8);
        require(docExit == 0 && doctorText.contains("DOCTOR  v0.3.1")
                && doctorText.contains("Findings  0 broken"),
                "doctor --against failed exit=" + docExit + " out=" + doctorText + " err=" + err);
        err.reset();
        int missing = SpecRun.run(new String[] {"doctor", "--root=" + repo, "--against", "missing-ref"},
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        require(missing != 0 && err.toString(StandardCharsets.UTF_8).contains("cannot read ref missing-ref"),
                "missing ref should fail before diffing: " + err);
    }

    private static void testMatrixAndSeedParsing(Path root) throws Exception {
        Path project = Files.createDirectories(root.resolve("matrix-proj"));
        Path src = Files.createDirectories(project.resolve("src/playtest/java/ex"));
        Files.writeString(src.resolve("SeedSpec.java"),
                "package ex;\nimport org.lazuria.playtest.PlaytestSpec;\n"
                + "import static org.lazuria.playtest.Playtest.*;\n"
                + "import static org.lazuria.playtest.Expect.expect;\n"
                + "public final class SeedSpec extends PlaytestSpec {\n"
                + "  @Override protected void define() {\n"
                + "    test(\"seed\", c -> expect(c.seed()).toEqual((long) \"sky\".hashCode()));\n"
                + "  }\n}\n", StandardCharsets.UTF_8);
        Files.writeString(project.resolve("playtest.toml"),
                "[runtime]\nseed = \"sky\"\nenabled = false\n[matrix]\nloader = [\"vanilla\", \"modloader\"]\n");
        ProjectConfig cfg = worldline.projectconfig.ConfigLoader.load(project,
                new worldline.projectconfig.ConfigLocations(java.util.Map.of(), "Linux", root));
        require(cfg.integer("runtime.seed") == (long) "sky".hashCode(), "seed hash");
        require(ProjectConfig.parseSeed("42", "seed") == 42L, "numeric string seed");
        Path wltrace = Files.createTempDirectory("trace-alias-").resolve("failure.wltrace");
        Files.writeString(wltrace, "lockstep-trace 1\n");
        var res = new worldline.testkit.TestRunResult(List.of(), 1, null, true);
        TestCommand.copyArtifactAliases(wltrace.getParent());
        require(Files.isRegularFile(wltrace.resolveSibling("failure.trace")), "copied failure.trace");
        delete(wltrace.getParent());
        require(SpecRun.exitCode(res, true) == 0, "empty allowed");
        List<String> hosts = worldline.projectconfig.LoaderHosts.resolveMatrix("auto",
                cfg.strings("matrix.loader"), List.of());
        require(hosts.equals(List.of("vanilla", "modloader")), "matrix hosts");
    }

    private static void git(Path dir, String... args) throws Exception {
        List<String> cmd = new ArrayList<>(); cmd.add("git"); cmd.add("-C"); cmd.add(dir.toString());
        for (String a : args) cmd.add(a);
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(p.waitFor() == 0, "git failed: " + out);
    }

    private static void writeJar(Path target, String entry, byte[] bytes) throws Exception {
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(target))) {
            jar.putNextEntry(new JarEntry(entry)); jar.write(bytes); jar.closeEntry();
        }
    }

    private static void delete(Path root) throws Exception {
        // Git marks loose objects read-only on Windows, including this test's temporary repository.
        if (java.io.File.separatorChar == '\\') {
            try (var files = Files.walk(root)) {
                for (Path file : files.filter(f -> Files.isRegularFile(f, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                        .toList()) Files.setAttribute(file, "dos:readonly", false);
            }
        }
        RuntimeAcquisition.deleteTree(root);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
