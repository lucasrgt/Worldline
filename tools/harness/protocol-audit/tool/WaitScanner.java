import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Statically extracts wait sites from scenario sources and delegated adapter/testkit files. */
final class WaitScanner {
    record RawWait(String scenario, String site, String kind, String method, String rawBound,
                   long numericBound, String unit, String event, String context, boolean delegated) { }

    private static final Pattern WSA_CALL = Pattern.compile(
            "WorldlineSmokeAwait\\.(await\\w+|observe)\\s*\\(");
    private static final Pattern SUSTAIN = Pattern.compile("\\.sustainTicks\\s*\\(");
    private static final Pattern MOVE_OBS = Pattern.compile("\\.moveAndObserve\\s*\\(");
    private static final Pattern BOUNDED = Pattern.compile("BoundedAttempts\\.until\\s*\\(");
    private static final Pattern SLIME_AWAIT = Pattern.compile("NaturalSlimeSpawnFixture\\.await\\s*\\(");
    private static final Pattern SLEEP = Pattern.compile("Thread" + "\\s*\\.\\s*sleep\\s*\\(");
    private static final Pattern CLOCK = Pattern.compile(
            "System\\s*\\.\\s*(nanoTime|currentTimeMillis)\\s*\\(\\s*\\)\\s*\\+\\s*([^;,\\)\\n]+)");
    private static final Pattern PROTO_AWAIT = Pattern.compile(
            "\\.(await(?:MobSpawn|MobMovement|MobDeath|ObservedMobMovement|ObservedMobDeath|"
            + "IncomingHit|CombatStrike|Explosion|ObjectSpawn|ThrownObject|RainStart|RainStop|"
            + "BedUse|DroppedItem|ItemCollection|FurnaceSmelt|Dimension|Health|RemoteChunkUnload|"
            + "Velocity|PaintingSpawn|PaintingDestroy|SignText|NoteEvent|PeerHeldItem|PeerArmor|"
            + "PeerSwing|Block|RemoteChunk|RemoteWorld|Chunk|ChunkSnapshot|Inventory|Chat|"
            + "CreeperFuse|MobFire))\\s*\\(");
    private static final Pattern AWAIT_PLAYERS = Pattern.compile("\\bawaitPlayers\\s*\\(");
    private static final Pattern KILL_LOOP = Pattern.compile(
            "require\\s*\\(\\s*\\+\\+\\s*kills\\s*<=\\s*(\\d+)\\s*,\\s*\"([^\"]+)\"");
    private static final Pattern FOR_ATTEMPT = Pattern.compile(
            "for\\s*\\(\\s*int\\s+(attempt|shot|count|n|tick|wait|step|window)\\s*=\\s*0\\s*;\\s*"
            + "\\1\\s*<\\s*([^;]+);");
    private static final Pattern WHILE_TYPES = Pattern.compile("while\\s*\\(\\s*types\\.size\\(\\)\\s*<\\s*(\\d+)");
    private static final Pattern INT_CONST = Pattern.compile(
            "\\b(?:static\\s+final\\s+)?int\\s+(\\w+)\\s*=\\s*(\\d+)\\b");

    private final Path root;

    WaitScanner(Path root) {
        this.root = root;
    }

    List<RawWait> scan(ScenarioSources.SuiteEntry entry) throws IOException {
        Map<String, Long> props = ScenarioSources.numericProps(entry.props());
        List<RawWait> out = new ArrayList<>();
        if (entry.smokeSources().isEmpty() && entry.delegatedSources().isEmpty()) return out;
        long timeoutSec = SourceParsing.parseLong(entry.props().getProperty("child.timeout.seconds",
                entry.props().getProperty("timeout.seconds", "0")), 0L);
        for (Path file : entry.smokeSources()) scanFile(entry.id(), file, props, timeoutSec, false, out);
        for (Path file : entry.delegatedSources()) scanFile(entry.id(), file, props, timeoutSec, true, out);
        return out;
    }

    private void scanFile(String scenario, Path file, Map<String, Long> props,
                          long propTimeout, boolean delegated, List<RawWait> out) throws IOException {
        String source = Files.readString(file, StandardCharsets.UTF_8);
        String rel = root.relativize(file).toString().replace('\\', '/');
        String name = file.getFileName().toString();
        Map<String, Long> locals = new HashMap<>(props);
        Matcher cm = INT_CONST.matcher(source);
        while (cm.find()) locals.putIfAbsent(cm.group(1), Long.parseLong(cm.group(2)));
        long timeoutMs = SourceParsing.detectTimeoutMs(source, propTimeout);

        scanWsa(scenario, name, rel, source, locals, delegated, out);
        scanSustainAndMove(scenario, name, rel, source, locals, delegated, out);
        scanBoundedAndSlime(scenario, name, rel, source, locals, delegated, out);
        scanSleepAndClock(scenario, name, rel, source, timeoutMs, delegated, out);
        scanProtoAwaits(scenario, name, rel, source, timeoutMs, delegated, out);
        scanExplicitLoops(scenario, name, rel, source, locals, delegated, out);
        if (name.equals("BlockRandomTickSpreadFixture.java") && delegated) {
            int idx = source.indexOf("awaitSpread(");
            if (idx >= 0) {
                out.add(new RawWait(scenario, name + ":" + SourceParsing.lineOf(source, idx) + "#awaitSpread",
                        "MUSHROOM_SPREAD", "awaitSpread", "1150*80", 92000L, "client-ticks",
                        "brown+red mushroom random-tick spread (4 decks, 53 sources, 181 pairs)", rel, true));
            }
        }
    }

    private void scanWsa(String scenario, String file, String rel, String src,
                         Map<String, Long> vars, boolean delegated, List<RawWait> out) {
        Matcher m = WSA_CALL.matcher(src);
        while (m.find()) {
            String method = m.group(1);
            int line = SourceParsing.lineOf(src, m.start());
            String args = SourceParsing.extractArgs(src, m.end() - 1);
            List<String> split = SourceParsing.splitTopLevel(args);
            String boundExpr = split.isEmpty() ? "?" : split.get(split.size() - 1).trim();
            long val = SourceParsing.evalBound(boundExpr, vars);
            String unit = method.equals("observe") ? "client-ticks" : "polls";
            String ev = method.equals("observe")
                    ? SourceParsing.summarizeContext(src, m.end() + args.length())
                    : SourceParsing.extractStringArg(split, method);
            out.add(new RawWait(scenario, file + ":" + line + "#" + method, "WSA", method, boundExpr,
                    val, unit, ev, rel + " | " + SourceParsing.snippet(src, m.start(), 220), delegated));
        }
    }

    private void scanSustainAndMove(String scenario, String file, String rel, String src,
                                    Map<String, Long> vars, boolean delegated, List<RawWait> out) {
        Matcher m = SUSTAIN.matcher(src);
        while (m.find()) {
            String args = SourceParsing.extractArgs(src, m.end() - 1).trim();
            if (args.equals("int ticks")) continue;
            String ctx = SourceParsing.snippet(src, m.start(), 200);
            if (ctx.contains("observeWindow") || ctx.contains("return session.sustainTicks")) continue;
            out.add(new RawWait(scenario, file + ":" + SourceParsing.lineOf(src, m.start()) + "#sustainTicks",
                    "SUSTAIN", "sustainTicks", args, SourceParsing.evalBound(args, vars), "client-ticks",
                    SourceParsing.summarizeContext(src, m.end() + args.length()), rel + " | " + ctx, delegated));
        }
        Matcher mv = MOVE_OBS.matcher(src);
        while (mv.find()) {
            String args = SourceParsing.extractArgs(src, mv.end() - 1);
            List<String> split = SourceParsing.splitTopLevel(args);
            if (split.size() != 4 || args.contains("double ")) continue;
            String expr = split.get(3).trim();
            out.add(new RawWait(scenario, file + ":" + SourceParsing.lineOf(src, mv.start()) + "#moveAndObserve",
                    "MOVE_OBSERVE", "moveAndObserve", expr, SourceParsing.evalBound(expr, vars), "client-ticks",
                    "move and sustain", rel + " | " + SourceParsing.snippet(src, mv.start(), 180), delegated));
        }
    }

    private void scanBoundedAndSlime(String scenario, String file, String rel, String src,
                                     Map<String, Long> vars, boolean delegated, List<RawWait> out) {
        Matcher b = BOUNDED.matcher(src);
        while (b.find()) {
            String args = SourceParsing.extractArgs(src, b.end() - 1);
            List<String> split = SourceParsing.splitTopLevel(args);
            String expr = split.isEmpty() ? "?" : split.get(0).trim();
            long val = SourceParsing.evalBound(expr, vars);
            if (val < 0 && expr.equals("maximum") && src.contains("MAX_BONES = 64")) val = 64;
            out.add(new RawWait(scenario, file + ":" + SourceParsing.lineOf(src, b.start()) + "#BoundedAttempts",
                    "BOUNDED", "BoundedAttempts.until", expr, val, "attempts",
                    SourceParsing.summarizeContext(src, b.end() + args.length()),
                    rel + " | " + SourceParsing.snippet(src, b.start(), 220), delegated));
        }
        Matcher s = SLIME_AWAIT.matcher(src);
        while (s.find()) {
            String args = SourceParsing.extractArgs(src, s.end() - 1);
            List<String> split = SourceParsing.splitTopLevel(args);
            String expr = split.size() >= 6 ? split.get(5).trim() : "?";
            out.add(new RawWait(scenario, file + ":" + SourceParsing.lineOf(src, s.start()) + "#SlimeFixture.await",
                    "SLIME_AWAIT", "NaturalSlimeSpawnFixture.await", expr, SourceParsing.evalBound(expr, vars),
                    "client-ticks", "natural slime spawn in slime chunk",
                    rel + " | " + SourceParsing.snippet(src, s.start(), 220), delegated));
        }
    }

    private void scanSleepAndClock(String scenario, String file, String rel, String src,
                                   long timeoutMs, boolean delegated, List<RawWait> out) {
        Matcher sl = SLEEP.matcher(src);
        while (sl.find()) {
            String args = SourceParsing.extractArgs(src, sl.end() - 1).trim();
            String ctx = SourceParsing.snippet(src, Math.max(0, sl.start() - 160), 320);
            if (ctx.contains("players().size()") || ctx.contains("player count")) continue;
            long ms = SourceParsing.evalBound(args, Map.of());
            out.add(new RawWait(scenario, file + ":" + SourceParsing.lineOf(src, sl.start()) + "#sleep",
                    "SLEEP", "sleep", args, ms, "ms", "wall-clock sleep", rel + " | " + ctx, delegated));
        }
        Matcher cl = CLOCK.matcher(src);
        while (cl.find()) {
            String fn = cl.group(1), rhs = cl.group(2).trim();
            String ctx = SourceParsing.snippet(src, Math.max(0, cl.start() - 100), 280);
            if (ctx.contains("players().size()") || ctx.contains("player count")) continue;
            long val = rhs.contains("timeout") ? timeoutMs : SourceParsing.evalBound(rhs, Map.of());
            String unit = fn.equals("nanoTime") && !rhs.contains("timeout") ? "ns" : "ms";
            out.add(new RawWait(scenario, file + ":" + SourceParsing.lineOf(src, cl.start()) + "#" + fn,
                    "CLOCK", fn, rhs, val, unit, "wall-clock deadline", rel + " | " + ctx, delegated));
        }
        Matcher ap = AWAIT_PLAYERS.matcher(src);
        while (ap.find()) {
            if (SourceParsing.snippet(src, Math.max(0, ap.start() - 25), 50).contains("void awaitPlayers")) continue;
            out.add(new RawWait(scenario, file + ":" + SourceParsing.lineOf(src, ap.start()) + "#awaitPlayers",
                    "AWAIT_PLAYERS", "awaitPlayers", "5000", 5000L, "ms",
                    "server player disconnect poll", rel, delegated));
        }
    }

    private void scanProtoAwaits(String scenario, String file, String rel, String src,
                                 long timeoutMs, boolean delegated, List<RawWait> out) {
        Matcher m = PROTO_AWAIT.matcher(src);
        while (m.find()) {
            String method = m.group(1), args = SourceParsing.extractArgs(src, m.end() - 1);
            if (SourceParsing.snippet(src, Math.max(0, m.start() - 35), 60).contains("void " + method)
                    || SourceParsing.snippet(src, Math.max(0, m.start() - 25), 25).contains("WorldlineSmokeAwait")
                    || args.contains("BlockPosition ") || args.contains("int ")) continue;
            String bound = timeoutMs > 0 ? "8192/" + (timeoutMs / 1000L) + "s" : "8192";
            out.add(new RawWait(scenario, file + ":" + SourceParsing.lineOf(src, m.start()) + "#" + method,
                    "PROTO_AWAIT", method, bound, 8192L, "packets",
                    method + "(" + args.replaceAll("\\s+", " ").trim() + ")",
                    rel + " | " + SourceParsing.snippet(src, Math.max(0, m.start() - 60), 220), delegated));
        }
    }

    private void scanExplicitLoops(String scenario, String file, String rel, String src,
                                   Map<String, Long> vars, boolean delegated, List<RawWait> out) {
        Matcher km = KILL_LOOP.matcher(src);
        while (km.find()) {
            out.add(new RawWait(scenario, file + ":" + SourceParsing.lineOf(src, km.start()) + "#killDropLoop",
                    "KILL_LOOP", "killDropLoop", km.group(1), Long.parseLong(km.group(1)), "kills",
                    km.group(2), rel + " | " + SourceParsing.snippet(src, km.start(), 220), delegated));
        }
        Matcher wt = WHILE_TYPES.matcher(src);
        while (wt.find()) {
            out.add(new RawWait(scenario, file + ":" + SourceParsing.lineOf(src, wt.start()) + "#naturalSpawnLoop",
                    "SPAWN_LOOP", "while(types<" + wt.group(1) + ")", "8192/timeout", 8192L, "packets",
                    "distinct natural hostile spawns",
                    rel + " | " + SourceParsing.snippet(src, wt.start(), 200), delegated));
        }
        Matcher fm = FOR_ATTEMPT.matcher(src);
        while (fm.find()) {
            String var = fm.group(1), limit = fm.group(2).trim();
            String body = SourceParsing.snippet(src, fm.start(), 320);
            if (!body.contains("await") && !body.contains("sustain") && !body.contains("observe")
                    && !body.contains("use(") && !body.contains("attack")) continue;
            long val = SourceParsing.evalBound(limit, vars);
            if (val > 0 && val <= 4 && !body.contains("fireball")) continue;
            out.add(new RawWait(scenario, file + ":" + SourceParsing.lineOf(src, fm.start())
                    + "#for(" + var + "<" + limit + ")", "POLL_LOOP", "for-" + var, limit, val, "iterations",
                    SourceParsing.summarizeLoop(body), rel + " | " + body, delegated));
        }
    }
}
