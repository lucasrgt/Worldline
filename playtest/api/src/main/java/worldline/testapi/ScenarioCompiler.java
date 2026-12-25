package worldline.testapi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import worldline.testmodel.CompiledScenario;
import worldline.testmodel.EvidenceDomain;
import worldline.testmodel.EvidenceScenario;
import worldline.testmodel.ScenarioAction;

/** Deterministically compiles TestKit 2.0 scenarios into domain recorder inputs. */
public final class ScenarioCompiler {
    private static final Set<String> LOCKSTEP_V1_OPS = new HashSet<String>(Arrays.asList(
            "set", "fluid", "use", "ignite", "break", "spawn", "item"));
    private static final Set<String> LOCKSTEP_V2_OPS = new HashSet<String>(Arrays.asList(
            "set", "fluid", "use", "ignite", "break", "spawn", "item",
            "login", "logout", "move", "look", "movelook", "flying", "steer", "slot",
            "dig-start", "dig-finish", "dig-status", "drop", "place", "use-air",
            "attack", "interact", "click", "close", "respawn", "swing", "sneak",
            "wake", "chat", "sign", "pset", "pitem", "pspawn"));
    private static final Set<String> CLIENTSTEP_OPS = new HashSet<String>(Arrays.asList(
            "key", "mouse", "wheel", "turn", "look", "slot", "outside", "button",
            "respawn", "set", "fill", "give", "clear", "tp", "time", "health",
            "spawn", "item", "kill"));

    private ScenarioCompiler() {
    }

    public static CompiledScenario compile(EvidenceScenario scenario) {
        if (scenario == null) {
            throw new NullPointerException("scenario");
        }
        if (!scenario.variant().isVanilla()) {
            return ScenarioDomainCompilers.compileProbe(scenario);
        }
        EvidenceDomain domain = scenario.domain();
        if (domain == EvidenceDomain.SERVER_SIMULATION || domain == EvidenceDomain.LIGHTING) {
            return compileServerSimulation(scenario);
        }
        if (domain == EvidenceDomain.CLIENT_SIMULATION) {
            return compileClientSimulation(scenario);
        }
        if (domain == EvidenceDomain.RENDERING) {
            return ScenarioDomainCompilers.compileRendering(scenario);
        }
        if (domain == EvidenceDomain.WORLDGEN) {
            return ScenarioDomainCompilers.compileWorldgen(scenario);
        }
        if (domain == EvidenceDomain.SAVES) {
            return ScenarioDomainCompilers.compileSaves(scenario);
        }
        return ScenarioDomainCompilers.compileProtocol(scenario);
    }

    private static CompiledScenario compileServerSimulation(EvidenceScenario scenario) {
        boolean version2 = isLockstepV2(scenario);
        int ticks = parsePositiveInt(scenario.option("ticks", "100"), "ticks");
        int preload = parseNonNegativeInt(
                scenario.option("preload", version2 ? "196" : "16"), "preload");
        if (version2 && preload != 196) {
            throw new IllegalArgumentException("lockstep-script 2 requires preload 196");
        }
        if (preload > 196) {
            throw new IllegalArgumentException("preload must be 0..196: " + preload);
        }
        int digestEvery = parsePositiveInt(
                scenario.option("digest-every", "20"), "digest-every");
        String mobs = parseBit(scenario.option("mobs", "0"), "mobs");
        String anchor = scenario.option("anchor", version2 ? "none" : "0.5 64 0.5");
        long seed = parseLong(scenario.option("seed", "17320110707"), "seed");
        String targetFormat = version2 ? "lockstep-script 2" : "lockstep-script 1";

        StringBuilder out = new StringBuilder();
        out.append(targetFormat).append('\n');
        out.append("# compiled from worldline-scenario 2: ").append(scenario.name()).append('\n');
        out.append("seed ").append(seed).append('\n');
        out.append("rand-seed ").append(scenario.option("rand-seed", "17320110701")).append('\n');
        out.append("dist-seed ").append(scenario.option("dist-seed", "17320110702")).append('\n');
        out.append("math-seed ").append(scenario.option("math-seed", "17320110703")).append('\n');
        out.append("entity-seed ").append(scenario.option("entity-seed", "17320110704")).append('\n');
        out.append("container-seed ").append(scenario.option("container-seed", "17320110705")).append('\n');
        if (version2) {
            out.append("nether-rand-seed ")
                    .append(scenario.option("nether-rand-seed", "17320110711")).append('\n');
            out.append("nether-dist-seed ")
                    .append(scenario.option("nether-dist-seed", "17320110712")).append('\n');
            if (scenario.option("nether") != null) {
                out.append("nether ").append(parseBit(scenario.option("nether"), "nether")).append('\n');
            }
            if (scenario.option("pvp") != null) {
                out.append("pvp ").append(parseBit(scenario.option("pvp"), "pvp")).append('\n');
            }
            if (scenario.option("time") != null) {
                out.append("time ").append(scenario.option("time")).append('\n');
            }
        }
        out.append("mobs ").append(mobs).append('\n');
        out.append("preload ").append(preload).append('\n');
        out.append("anchor ").append(anchor).append('\n');
        out.append("ticks ").append(ticks).append('\n');
        out.append("digest-every ").append(digestEvery).append('\n');
        if (scenario.domain() == EvidenceDomain.LIGHTING) {
            out.append("observe-light-updates ").append(1).append('\n');
        }

        Set<String> allowed = version2 ? LOCKSTEP_V2_OPS : LOCKSTEP_V1_OPS;
        for (ScenarioAction step : sortedTickSteps(scenario.steps(), 1, ticks, allowed)) {
            out.append(step.formatLine()).append('\n');
        }
        Map<String, String> meta = new LinkedHashMap<String, String>();
        meta.put("script.version", version2 ? "2" : "1");
        meta.put("ticks", Integer.toString(ticks));
        meta.put("seed", Long.toString(seed));
        return new CompiledScenario(scenario.name(), scenario.domain(), scenario.variant(),
                targetFormat, "script", out.toString(), meta);
    }

    private static CompiledScenario compileClientSimulation(EvidenceScenario scenario) {
        int ticks = parsePositiveInt(scenario.option("ticks", "60"), "ticks");
        if (ticks > 5999) {
            throw new IllegalArgumentException("client-script 1 ticks must be 1..5999: " + ticks);
        }
        long seed = parseLong(scenario.option("seed", "17320110709"), "seed");
        String world = scenario.option("world", "flat");
        if (!"flat".equals(world) && !"generated".equals(world)) {
            throw new IllegalArgumentException("client world must be flat or generated: " + world);
        }
        String render = scenario.option("render", "none");
        if (!"frames".equals(render) && !"none".equals(render)) {
            throw new IllegalArgumentException("client render must be frames or none: " + render);
        }
        int difficulty = parseNonNegativeInt(scenario.option("difficulty", "1"), "difficulty");
        if (difficulty > 3) {
            throw new IllegalArgumentException("difficulty must be 0..3: " + difficulty);
        }
        int digestEvery = parsePositiveInt(
                scenario.option("digest-every", "20"), "digest-every");
        int entityRadius = parsePositiveInt(
                scenario.option("entity-radius", "12"), "entity-radius");

        StringBuilder out = new StringBuilder();
        out.append("client-script 1\n");
        out.append("# compiled from worldline-scenario 2: ").append(scenario.name()).append('\n');
        out.append("seed ").append(seed).append('\n');
        out.append("world ").append(world).append('\n');
        out.append("render ").append(render).append('\n');
        int trace = parsePositiveInt(scenario.option("trace", "1"), "trace");
        if (trace > 4) {
            throw new IllegalArgumentException("client trace must be 1..4: " + trace);
        }
        if (trace > 1) { // the first version has no such line, so old scenarios compile to the same script
            out.append("trace ").append(trace).append('\n');
        }
        out.append("rand-seed ").append(scenario.option("rand-seed", "101")).append('\n');
        out.append("dist-seed ").append(scenario.option("dist-seed", "102")).append('\n');
        out.append("math-seed ").append(scenario.option("math-seed", "103")).append('\n');
        out.append("entity-seed ").append(scenario.option("entity-seed", "104")).append('\n');
        out.append("container-seed ").append(scenario.option("container-seed", "105")).append('\n');
        out.append("display-seed ").append(scenario.option("display-seed", "106")).append('\n');
        out.append("difficulty ").append(difficulty).append('\n');
        out.append("ticks ").append(ticks).append('\n');
        out.append("digest-every ").append(digestEvery).append('\n');
        out.append("entity-radius ").append(entityRadius).append('\n');
        for (ScenarioAction step : sortedTickSteps(scenario.steps(), 0, ticks, CLIENTSTEP_OPS)) {
            out.append(step.formatLine()).append('\n');
        }
        Map<String, String> meta = new LinkedHashMap<String, String>();
        meta.put("ticks", Integer.toString(ticks));
        meta.put("seed", Long.toString(seed));
        meta.put("world", world);
        meta.put("render", render);
        return new CompiledScenario(scenario.name(), scenario.domain(), scenario.variant(),
                "client-script 1", "script", out.toString(), meta);
    }

    private static boolean isLockstepV2(EvidenceScenario scenario) {
        if ("2".equals(scenario.option("script-version"))) {
            return true;
        }
        if (scenario.option("nether") != null || scenario.option("pvp") != null
                || scenario.option("nether-rand-seed") != null) {
            return true;
        }
        for (ScenarioAction step : scenario.steps()) {
            if (!LOCKSTEP_V1_OPS.contains(step.op())) {
                return true;
            }
        }
        return false;
    }

    private static List<ScenarioAction> sortedTickSteps(List<ScenarioAction> steps, int minTick,
            int maxTick, Set<String> allowedOps) {
        List<ScenarioAction> result = new ArrayList<ScenarioAction>(steps.size());
        for (ScenarioAction step : steps) {
            if (!step.isTicked()) {
                throw new IllegalArgumentException(
                        "tick-based script requires '@ TICK OP' step: " + step.formatLine());
            }
            if (step.tick() < minTick || step.tick() > maxTick) {
                throw new IllegalArgumentException("step tick " + step.tick()
                        + " outside " + minTick + ".." + maxTick);
            }
            if (!allowedOps.contains(step.op())) {
                throw new IllegalArgumentException("unsupported step op: " + step.op());
            }
            result.add(step);
        }
        Collections.sort(result, new Comparator<ScenarioAction>() {
            @Override public int compare(ScenarioAction left, ScenarioAction right) {
                return Integer.compare(left.tick(), right.tick());
            }
        });
        return result;
    }

    static long parseLong(String raw, String key) {
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("invalid integer for " + key + ": " + raw);
        }
    }

    static int parsePositiveInt(String raw, String key) {
        int value = parseNonNegativeInt(raw, key);
        if (value <= 0) {
            throw new IllegalArgumentException(key + " must be > 0: " + raw);
        }
        return value;
    }

    static int parseNonNegativeInt(String raw, String key) {
        try {
            int value = Integer.parseInt(raw.trim());
            if (value < 0) {
                throw new IllegalArgumentException(key + " must be >= 0: " + raw);
            }
            return value;
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("invalid integer for " + key + ": " + raw);
        }
    }

    static String parseBit(String raw, String key) {
        String clean = raw.trim();
        if ("0".equals(clean) || "1".equals(clean)) {
            return clean;
        }
        if ("true".equals(clean)) {
            return "1";
        }
        if ("false".equals(clean)) {
            return "0";
        }
        throw new IllegalArgumentException(key + " must be 0 or 1: " + raw);
    }
}
