package worldline.cli;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import worldline.projectconfig.ConfigLoader;
import worldline.projectconfig.ConfigLocations;
import worldline.projectconfig.ProjectConfig;

/** Implements {@code playtest lock} and {@code playtest doctor} (modpack checks, suppressions and budgets). */
final class ModpackDoctor {
    private static final String VERSION = "0.3.1";
    private ModpackDoctor() {}

    static int runLock(String[] args, PrintStream output) throws Exception {
        ParsedArgs opts = ParsedArgs.parse(args);
        ConfigLocations locs = ConfigLocations.current();
        ProjectConfig config = ConfigLoader.load(opts.root, locs);
        ModpackSupport.ResolvedPack pack = ModpackSupport.resolve(config, locs, opts.only, opts.without, false);
        Path lock = ModpackLock.write(config.project(), ModpackSupport.toEntries(pack.mods()));
        output.println("wrote " + lock.getFileName() + " (" + pack.mods().size() + " mods)");
        return 0;
    }

    static int runDoctor(String[] args, PrintStream output, PrintStream error) throws Exception {
        if (args.length >= 2 && DoctorCommand.SUBCOMMANDS.contains(args[1])) return DoctorCommand.run(args);
        ParsedArgs opts = ParsedArgs.parse(Arrays.copyOfRange(args, 1, args.length));
        ConfigLocations locs = ConfigLocations.current();
        ProjectConfig config = ConfigLoader.load(opts.root, locs);
        if (!ModpackSupport.hasPackConfig(config) && opts.against == null && !opts.run)
            return WorldlineProjectDoctor.run(new String[] {opts.root.toString()}, output);
        ModpackSupport.ResolvedPack allPack = ModpackSupport.resolve(config, locs, List.of(), List.of(), false);
        ModpackSupport.ResolvedPack pack = (opts.only.isEmpty() && opts.without.isEmpty()) ? allPack
                : ModpackSupport.resolve(config, locs, opts.only, opts.without, false);
        String header = " DOCTOR  v" + VERSION + " · " + config.string("game") + " · " + pack.loader()
                + " · " + pack.mods().size() + " mods";
        output.println(header); output.println();
        List<String> lockProblems = ModpackSupport.ensureOrCheckLock(config, allPack.mods(), true, output);
        if (!lockProblems.isEmpty()) {
            for (String p : lockProblems) output.println(" ✗ " + p);
            output.println("\n Findings  " + lockProblems.size() + " broken");
            GitHubActionsSupport.emitDoctorSummary(header, lockProblems, List.of(), output);
            return 1;
        }
        Path temp = Files.createTempDirectory("playtest-doctor-");
        try {
            return executeChecks(opts, config, locs, pack, header, temp, output, error);
        } finally { RuntimeAcquisition.deleteTree(temp); }
    }

    static int runHeal(String[] args, PrintStream output, PrintStream error) throws Exception {
        return ModpackDiffHeal.runHeal(ParsedArgs.parse(args), output, error);
    }

    private static int executeChecks(ParsedArgs opts, ProjectConfig config, ConfigLocations locs,
            ModpackSupport.ResolvedPack pack, String header, Path temp,
            PrintStream output, PrintStream error) throws Exception {
        Path manifest = ModpackSupport.writeManifest(config, pack, temp.resolve("pack"));
        Path suppressions = writeSuppressions(config, temp.resolve("suppressions.json"));
        Path outDir = config.project().resolve("build/playtest/doctor").normalize();
        Files.createDirectories(outDir);
        List<String> cmd = new ArrayList<>(List.of("python3", DoctorCommand.scriptPath().toString(),
                "check", manifest.toString(), "--out", outDir.toString()));
        String base = config.string("doctor.base");
        if (!base.isEmpty()) cmd.add("--base=" + base);
        if (suppressions != null) cmd.add("--suppressions=" + suppressions);
        if (opts.run) {
            cmd.add("--runtime");
            Path client = RuntimeAcquisition.ensureClientJar(config, locs, output);
            cmd.add("--vanilla=" + client);
        }
        runPython(cmd, error);
        Map<String, Object> report = MiniJson.parseObject(Files.readString(outDir.resolve("report.json")));
        List<String> broken = new ArrayList<>(), warnings = new ArrayList<>();
        ModpackDiffHeal.collectFindings(report.get("findings"), broken, warnings);
        if (opts.run) ModpackDiffHeal.checkBudgets(config, report.get("costs"), broken);
        if (opts.against != null) ModpackDiffHeal.runDiff(opts, config, locs, manifest, base,
                suppressions, outDir, temp, broken, warnings, error);
        for (String b : broken) output.println(" ✗ " + b);
        for (String w : warnings) output.println(" ! " + w);
        output.println();
        output.println(" Findings  " + broken.size() + " broken"
                + (warnings.isEmpty() ? "" : " | " + warnings.size() + " warning"));
        GitHubActionsSupport.emitDoctorSummary(header, broken, warnings, output);
        return broken.isEmpty() ? 0 : 1;
    }

    static int runPython(List<String> cmd, PrintStream error) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(false).start();
        String stderr = new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        p.getInputStream().transferTo(System.out);
        int code = p.waitFor();
        if (!stderr.isBlank()) error.print(stderr);
        if (code == 2) throw new IllegalStateException("doctor failed: " + stderr.trim());
        return code;
    }

    private static Path writeSuppressions(ProjectConfig config, Path out) throws Exception {
        List<Map<String, Object>> rules = new ArrayList<>();
        for (String file : config.strings("doctor.suppressions")) {
            Object parsed = MiniJson.parse(Files.readString(config.project().resolve(file)));
            if (parsed instanceof List<?> list) {
                for (Object item : list) if (item instanceof Map<?, ?> m) rules.add(copyStringKeyMap(m));
            } else if (parsed instanceof Map<?, ?> m && m.get("rules") instanceof List<?> list) {
                for (Object item : list) if (item instanceof Map<?, ?> r) rules.add(copyStringKeyMap(r));
            }
        }
        for (Map.Entry<String, String> allow : config.stringMap("doctor.allow").entrySet()) {
            String key = allow.getKey(), reason = allow.getValue();
            rules.add(Map.of("root", key, "action", "suppress", "note", reason));
            rules.add(Map.of("id", key, "action", "suppress", "note", reason));
            int colon = key.indexOf(':');
            if (colon > 0) {
                String cat = key.substring(0, colon), rest = key.substring(colon + 1);
                rules.add(Map.of("category", cat, "class", rest, "action", "suppress", "note", reason));
                rules.add(Map.of("category", cat, "titleContains", rest, "action", "suppress", "note", reason));
            }
        }
        if (rules.isEmpty()) return null;
        Files.writeString(out, MiniJson.format(Map.of("rules", rules)));
        return out;
    }

    private static Map<String, Object> copyStringKeyMap(Map<?, ?> in) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : in.entrySet()) out.put(String.valueOf(e.getKey()), e.getValue());
        return out;
    }

    record ParsedArgs(Path root, boolean run, String against, String world, List<String> only, List<String> without) {
        static ParsedArgs parse(String[] args) {
            Path root = Paths.get("").toAbsolutePath().normalize();
            boolean run = false; String against = null, world = null;
            List<String> only = new ArrayList<>(), without = new ArrayList<>();
            for (int i = 0; i < args.length; i++) {
                String a = args[i];
                if (a.equals("--run")) run = true;
                else if (a.startsWith("--root=")) root = Paths.get(a.substring(7)).toAbsolutePath().normalize();
                else if (a.startsWith("--against=")) against = a.substring(10);
                else if (a.equals("--against") && i + 1 < args.length) against = args[++i];
                else if (a.startsWith("--world=")) world = a.substring(8);
                else if (a.startsWith("--only=")) splitCsv(a.substring(7), only);
                else if (a.equals("--only") && i + 1 < args.length) splitCsv(args[++i], only);
                else if (a.startsWith("--without=")) splitCsv(a.substring(10), without);
                else if (a.equals("--without") && i + 1 < args.length) splitCsv(args[++i], without);
                else if (!a.startsWith("-")) root = Paths.get(a).toAbsolutePath().normalize();
                else throw new IllegalArgumentException("unknown doctor option: " + a);
            }
            return new ParsedArgs(root, run, against, world, only, without);
        }

        private static void splitCsv(String csv, List<String> out) {
            for (String p : csv.split(",")) if (!p.trim().isEmpty()) out.add(p.trim());
        }
    }
}
