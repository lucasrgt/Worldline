package worldline.cli;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import worldline.projectconfig.ConfigLoader;
import worldline.projectconfig.ConfigLocations;
import worldline.projectconfig.ProjectConfig;

/** Implements {@code playtestDoctor --against} diffing, budget checks, and {@code playtestHeal}. */
final class ModpackDiffHeal {
    private ModpackDiffHeal() {}

    static int runHeal(ModpackDoctor.ParsedArgs opts, PrintStream output, PrintStream error) throws Exception {
        ConfigLocations locs = ConfigLocations.current();
        ProjectConfig config = ConfigLoader.load(opts.root(), locs);
        String worldSetting = opts.world() != null ? opts.world()
                : (!config.string("modpack.world").isEmpty() ? config.string("modpack.world") : config.string("world"));
        Path world = config.project().resolve(worldSetting).toAbsolutePath().normalize();
        if (!Files.isDirectory(world)) throw new IllegalArgumentException("world folder not found: " + world);
        Path idmap = config.project().resolve("build/playtest/doctor/idmap.json");
        if (!Files.isRegularFile(idmap)) {
            String ref = opts.against() != null ? opts.against() : "HEAD";
            Path temp = Files.createTempDirectory("playtest-heal-diff-");
            try {
                ModpackSupport.ResolvedPack cur = ModpackSupport.resolve(
                        config, locs, opts.only(), opts.without(), true);
                Path manifest = ModpackSupport.writeManifest(config, cur, temp.resolve("new"));
                Path diffOut = config.project().resolve("build/playtest/doctor");
                Files.createDirectories(diffOut);
                List<String> b = new ArrayList<>(), w = new ArrayList<>();
                runDiff(new ModpackDoctor.ParsedArgs(opts.root(), false, ref, null, opts.only(), opts.without()),
                        config, locs, manifest, config.string("doctor.base"), null, diffOut, temp, b, w, error);
            } finally { RuntimeAcquisition.deleteTree(temp); }
        }
        Path outDir = world.getParent().resolve(world.getFileName() + "-healed");
        List<String> cmd = List.of("python3", DoctorCommand.scriptPath().toString(), "heal", world.toString(),
                "--map", idmap.toString(), "--out", outDir.toString());
        int code = ModpackDoctor.runPython(cmd, error);
        Map<String, Object> heal = MiniJson.parseObject(Files.readString(outDir.resolve("heal.json")));
        output.println("Healed copy written to " + outDir.resolve("world")
                + " (changed=" + heal.get("changed") + ", unmapped=" + heal.get("unmapped") + ")");
        return code;
    }

    static void runDiff(ModpackDoctor.ParsedArgs opts, ProjectConfig config, ConfigLocations locs, Path newManifest,
            String base, Path suppressions, Path outDir, Path temp, List<String> broken,
            List<String> warnings, PrintStream error) throws Exception {
        Path refDir = temp.resolve("against"); Files.createDirectories(refDir);
        extractGitRef(config.project(), opts.against(), refDir);
        ProjectConfig oldCfg = ConfigLoader.load(refDir, locs);
        ModpackSupport.ResolvedPack oldPack = ModpackSupport.resolve(oldCfg, locs, opts.only(), opts.without(), true);
        Path oldManifest = ModpackSupport.writeManifest(oldCfg, oldPack, temp.resolve("old-pack"));
        Path diffDir = temp.resolve("diff-out"); Files.createDirectories(diffDir);
        List<String> cmd = new ArrayList<>(List.of("python3", DoctorCommand.scriptPath().toString(), "diff",
                oldManifest.toString(), newManifest.toString(), "--out", diffDir.toString()));
        if (!base.isEmpty()) cmd.add("--base=" + base);
        if (suppressions != null) cmd.add("--suppressions=" + suppressions);
        ModpackDoctor.runPython(cmd, error);
        Path idmap = diffDir.resolve("idmap.json");
        if (Files.isRegularFile(idmap))
            Files.copy(idmap, outDir.resolve("idmap.json"), StandardCopyOption.REPLACE_EXISTING);
        Map<String, Object> diff = MiniJson.parseObject(Files.readString(diffDir.resolve("diff.json")));
        collectFindings(diff.get("findings"), broken, warnings);
    }

    static void collectFindings(Object raw, List<String> broken, List<String> warnings) {
        if (!(raw instanceof List<?> list)) return;
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) continue;
            String sev = String.valueOf(m.get("severity")), title = String.valueOf(m.get("title")),
                    fix = m.get("fix") == null ? "" : String.valueOf(m.get("fix"));
            String text = fix.isEmpty() ? title : title + "\n   Fix: " + fix;
            if ("broken".equals(sev)) broken.add(text);
            else if ("warning".equals(sev)) warnings.add(text);
        }
    }

    static void checkBudgets(ProjectConfig config, Object rawCosts, List<String> broken) {
        if (!(rawCosts instanceof List<?> costs)) return;
        double maxTickMs = parseMs(config.string("doctor.budget.tick"));
        double maxMemMb = parseMb(config.string("doctor.budget.memory"));
        for (Object row : costs) {
            if (!(row instanceof Map<?, ?> m)) continue;
            String mod = String.valueOf(m.get("mod"));
            if (maxTickMs >= 0 && m.get("tickMs") instanceof Number n && n.doubleValue() > maxTickMs)
                broken.add("Over budget: " + mod + "\n   Adds " + n.doubleValue()
                        + " ms to every tick. The budget is " + config.string("doctor.budget.tick") + ".");
            if (maxMemMb >= 0 && m.get("rssMb") instanceof Number n && n.doubleValue() > maxMemMb)
                broken.add("Over budget: " + mod + "\n   Adds " + n.doubleValue()
                        + " MB of memory. The budget is " + config.string("doctor.budget.memory") + ".");
        }
    }

    private static void extractGitRef(Path project, String ref, Path target) throws Exception {
        Path log = Files.createTempFile("playtest-archive-", ".log");
        try {
            ProcessBuilder archive = new ProcessBuilder("git", "archive", "--format=tar", "--", ref)
                    .directory(project.toFile()).redirectError(log.toFile());
            ProcessBuilder unpack = new ProcessBuilder("tar", "-xf", "-")
                    .directory(target.toFile()).redirectErrorStream(true);
            List<Process> pipeline = ProcessBuilder.startPipeline(List.of(archive, unpack));
            try {
                String out = new String(pipeline.get(1).getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                int git = pipeline.get(0).waitFor(), tar = pipeline.get(1).waitFor();
                if (git != 0 || tar != 0) throw new IllegalStateException("cannot read ref " + ref
                        + " (git " + git + ", tar " + tar + "): " + Files.readString(log).trim() + " " + out.trim());
            } finally {
                for (Process process : pipeline) if (process.isAlive()) process.destroyForcibly();
            }
        } finally { Files.deleteIfExists(log); }
    }

    static double parseMs(String spec) {
        if (spec == null || spec.isEmpty()) return -1;
        String s = spec.trim().toLowerCase(Locale.ROOT);
        if (s.endsWith("ns")) return Double.parseDouble(s.substring(0, s.length() - 2).trim()) / 1_000_000.0;
        if (s.endsWith("us")) return Double.parseDouble(s.substring(0, s.length() - 2).trim()) / 1_000.0;
        if (s.endsWith("ms")) return Double.parseDouble(s.substring(0, s.length() - 2).trim());
        if (s.endsWith("s")) return Double.parseDouble(s.substring(0, s.length() - 1).trim()) * 1_000.0;
        return Double.parseDouble(s);
    }

    static double parseMb(String spec) {
        if (spec == null || spec.isEmpty()) return -1;
        String s = spec.trim().toLowerCase(Locale.ROOT);
        if (s.endsWith("gib") || s.endsWith("gb"))
            return Double.parseDouble(s.replaceAll("[^0-9.]", "")) * 1024.0;
        if (s.endsWith("mib") || s.endsWith("mb")) return Double.parseDouble(s.replaceAll("[^0-9.]", ""));
        if (s.endsWith("kib") || s.endsWith("kb"))
            return Double.parseDouble(s.replaceAll("[^0-9.]", "")) / 1024.0;
        return Double.parseDouble(s.replaceAll("[^0-9.]", "")) / (1024.0 * 1024.0);
    }
}
