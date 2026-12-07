import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * CLI runner and verification suite for {@code lint-knowledge 1}.
 */
public final class LintExportMain {
    private static final Pattern MCP_WORD = Pattern.compile("(^|[^a-z])mcp([^a-z]|$)");
    private static final Pattern MCP_MEMBER = Pattern.compile("(?:func|field)_[0-9]+_[a-z]+");

    private LintExportMain() { }

    public static void run(Path root, String[] args) throws Exception {
        Path outPath = null;
        String commitSha = null;
        boolean testMode = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--out" -> outPath = Path.of(requireArg(args, ++i, "--out"));
                case "--commit" -> commitSha = requireArg(args, ++i, "--commit");
                case "--test" -> testMode = true;
                default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
            }
        }
        if (commitSha == null) {
            commitSha = gitHead(root);
        }
        if (testMode) {
            runSelfTests(root, commitSha);
            return;
        }
        if (outPath == null) {
            throw new IllegalArgumentException(
                    "usage: LintExport --out PATH [--commit SHA] | --test");
        }
        String text = exportText(root, commitSha);
        verifyClean(text);
        Path parent = outPath.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(outPath, text, StandardCharsets.UTF_8);
        String sha = HexDigest.sha256Hex(text.getBytes(StandardCharsets.UTF_8));
        System.out.println("Wrote " + outPath + " (" + text.lines().count()
                + " lines, sha256 " + sha + ")");
    }

    static String exportText(Path root, String commitSha) throws Exception {
        LintMappings.IndexData idx = LintMappings.load(root);
        List<LintSurfaceReader.HookRec> hooks = LintSurfaceReader.readHooks(root);
        List<LintSurfaceReader.UnreachRec> unreach = LintSurfaceReader.readUnreachable(root, idx);
        List<LintSurfaceReader.CaseRefRec> refs = LintSurfaceReader.curatedCaseRefs(root);
        return LintKnowledgeWriter.format(commitSha, idx, hooks, unreach, refs);
    }

    private static void runSelfTests(Path root, String commitSha) throws Exception {
        String first = exportText(root, commitSha);
        String second = exportText(root, commitSha);
        String sha1 = HexDigest.sha256Hex(first.getBytes(StandardCharsets.UTF_8));
        String sha2 = HexDigest.sha256Hex(second.getBytes(StandardCharsets.UTF_8));
        if (!sha1.equals(sha2)) {
            throw new AssertionError("Non-deterministic export: " + sha1 + " != " + sha2);
        }
        verifyClean(first);
        int clsCount = 0;
        int fldCount = 0;
        int mthCount = 0;
        int hookCount = 0;
        int unreachCount = 0;
        int refCount = 0;
        boolean sawMcClient = false;
        boolean sawMcServer = false;
        boolean sawDeadClass = false;
        for (String line : first.split("\n")) {
            if (line.startsWith("c ")) {
                clsCount++;
                if (line.contains(" net/minecraft/client/Minecraft ") && line.startsWith("c client ")) {
                    sawMcClient = true;
                }
                if (line.contains(" net/minecraft/server/MinecraftServer ")
                        && line.startsWith("c server ")) {
                    sawMcServer = true;
                }
            } else if (line.startsWith("f ")) {
                fldCount++;
            } else if (line.startsWith("m ")) {
                mthCount++;
            } else if (line.startsWith("hook ")) {
                hookCount++;
            } else if (line.startsWith("unreach ")) {
                unreachCount++;
                if (line.startsWith("unreach server class ")) {
                    sawDeadClass = true;
                }
            } else if (line.startsWith("ref ")) {
                refCount++;
            }
        }
        if (clsCount < 780 || fldCount < 2900 || mthCount < 5400
                || hookCount < 115 || unreachCount < 550 || refCount < 14) {
            throw new AssertionError("Unexpected record counts: c=" + clsCount
                    + " f=" + fldCount + " m=" + mthCount + " hook=" + hookCount
                    + " unreach=" + unreachCount + " ref=" + refCount);
        }
        if (!sawMcClient || !sawMcServer || !sawDeadClass) {
            throw new AssertionError("Missing required side-split or unreachable proof entries");
        }
        System.out.println("LintExportTest passed: deterministic sha256=" + sha1
                + " c=" + clsCount + " f=" + fldCount + " m=" + mthCount
                + " hook=" + hookCount + " unreach=" + unreachCount + " ref=" + refCount);
    }

    static void verifyClean(String text) {
        List<String> lines = text.lines().toList();
        if (lines.isEmpty() || !"lint-knowledge 1".equals(lines.get(0))) {
            throw new IllegalStateException("Missing lint-knowledge 1 header");
        }
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.contains("retromcp") || lower.contains("net/minecraft/src/")
                    || MCP_MEMBER.matcher(lower).find() || MCP_WORD.matcher(lower).find()) {
                throw new IllegalStateException("Forbidden mapping token at line "
                        + (i + 1) + ": " + line);
            }
        }
    }

    private static String gitHead(Path root) {
        try {
            Process p = new ProcessBuilder("git", "rev-parse", "HEAD")
                    .directory(root.toFile())
                    .start();
            String sha = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            return p.waitFor() == 0 && !sha.isEmpty() ? sha : "unknown";
        } catch (Exception ignored) {
            return "unknown";
        }
    }

    private static String requireArg(String[] args, int idx, String flag) {
        if (idx >= args.length) {
            throw new IllegalArgumentException("Missing value for " + flag);
        }
        return args[idx];
    }
}
