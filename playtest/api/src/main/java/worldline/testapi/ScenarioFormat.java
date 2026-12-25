package worldline.testapi;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import worldline.testmodel.EvidenceDomain;
import worldline.testmodel.EvidenceScenario;
import worldline.testmodel.ScenarioAction;
import worldline.testmodel.ScenarioObservation;
import worldline.testmodel.VariantSpec;

/** Deterministic parser and serializer for plain-text {@code worldline-scenario 2} files. */
public final class ScenarioFormat {
    public static final String HEADER = "worldline-scenario 2";
    private static final Set<String> SHORTHAND_OPTIONS = Collections.unmodifiableSet(
            new HashSet<String>(Arrays.asList(
                    "seed", "ticks", "preload", "mobs", "anchor", "digest-every", "dimension",
                    "mode", "world", "render", "difficulty", "entity-radius", "trace", "case", "scene",
                    "side", "graphics", "render-distance", "gui-scale", "time", "weather",
                    "partial-ticks", "screen", "hide-gui", "health", "air", "held",
                    "script-version", "nether", "pvp", "rand-seed", "dist-seed", "math-seed",
                    "entity-seed", "container-seed", "display-seed", "nether-rand-seed",
                    "nether-dist-seed", "probe", "runs", "camera")));

    private ScenarioFormat() {
    }

    public static EvidenceScenario read(Path file) throws IOException {
        if (file == null) {
            throw new NullPointerException("file");
        }
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        return parse(text);
    }

    public static EvidenceScenario parse(String text) {
        if (text == null) {
            throw new NullPointerException("text");
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        return parse(Arrays.asList(normalized.split("\n", -1)));
    }

    public static EvidenceScenario parse(List<String> lines) {
        if (lines == null) {
            throw new NullPointerException("lines");
        }
        boolean headerSeen = false;
        String name = null;
        String game = EvidenceScenario.DEFAULT_GAME;
        VariantSpec variant = VariantSpec.vanilla();
        EvidenceDomain domain = null;
        Map<String, String> options = new LinkedHashMap<String, String>();
        List<ScenarioAction> steps = new ArrayList<ScenarioAction>();
        List<ScenarioObservation> observations = new ArrayList<ScenarioObservation>();

        for (int index = 0; index < lines.size(); index++) {
            int lineNo = index + 1;
            String line = stripComment(lines.get(index)).trim();
            if (line.isEmpty()) {
                continue;
            }
            if (!headerSeen) {
                if (!HEADER.equals(line)) {
                    throw new IllegalArgumentException(
                            "line " + lineNo + ": expected '" + HEADER + "', got: " + line);
                }
                headerSeen = true;
                continue;
            }
            if (line.startsWith("@ ")) {
                steps.add(parseTickStep(line, lineNo));
                continue;
            }
            String[] split = line.split("\\s+", 2);
            String keyword = split[0];
            String rest = split.length > 1 ? split[1].trim() : "";
            if ("name".equals(keyword)) {
                name = requireValue(keyword, rest, lineNo);
            } else if ("game".equals(keyword)) {
                game = requireValue(keyword, rest, lineNo);
            } else if ("variant".equals(keyword)) {
                variant = VariantSpec.parse(requireValue(keyword, rest, lineNo));
            } else if ("domain".equals(keyword)) {
                domain = EvidenceDomain.parse(requireValue(keyword, rest, lineNo));
            } else if ("option".equals(keyword)) {
                String[] pair = requireValue(keyword, rest, lineNo).split("\\s+", 2);
                if (pair.length < 2 || pair[1].trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "line " + lineNo + ": option requires key and value");
                }
                putOption(options, pair[0], pair[1].trim(), lineNo);
            } else if ("step".equals(keyword)) {
                steps.add(parseDirectiveStep(rest, lineNo));
            } else if ("observe".equals(keyword)) {
                observations.add(parseObservation(rest, lineNo));
            } else if (SHORTHAND_OPTIONS.contains(keyword)) {
                putOption(options, keyword, requireValue(keyword, rest, lineNo), lineNo);
            } else {
                throw new IllegalArgumentException(
                        "line " + lineNo + ": unknown scenario directive: " + keyword);
            }
        }
        if (!headerSeen) {
            throw new IllegalArgumentException("missing header '" + HEADER + "'");
        }
        if (name == null) {
            throw new IllegalArgumentException("missing required 'name' directive");
        }
        if (domain == null) {
            throw new IllegalArgumentException("missing required 'domain' directive");
        }
        return new EvidenceScenario(name, game, variant, domain, options, steps, observations);
    }

    public static String format(EvidenceScenario scenario) {
        if (scenario == null) {
            throw new NullPointerException("scenario");
        }
        StringBuilder out = new StringBuilder();
        out.append(HEADER).append('\n');
        out.append("name ").append(scenario.name()).append('\n');
        out.append("game ").append(scenario.gameVersion()).append('\n');
        out.append("variant ").append(scenario.variant().id()).append('\n');
        out.append("domain ").append(scenario.domain().id()).append('\n');
        for (Map.Entry<String, String> entry : scenario.options().entrySet()) {
            if (SHORTHAND_OPTIONS.contains(entry.getKey())) {
                out.append(entry.getKey()).append(' ').append(entry.getValue()).append('\n');
            } else {
                out.append("option ").append(entry.getKey()).append(' ')
                        .append(entry.getValue()).append('\n');
            }
        }
        for (ScenarioAction step : scenario.steps()) {
            out.append(step.formatLine()).append('\n');
        }
        for (ScenarioObservation observation : scenario.observations()) {
            out.append(observation.formatLine()).append('\n');
        }
        return out.toString();
    }

    private static ScenarioAction parseTickStep(String line, int lineNo) {
        String[] tokens = line.split("\\s+");
        if (tokens.length < 3) {
            throw new IllegalArgumentException("line " + lineNo + ": expected '@ TICK OP ...'");
        }
        int tick;
        try {
            tick = Integer.parseInt(tokens[1]);
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(
                    "line " + lineNo + ": invalid tick: " + tokens[1]);
        }
        List<String> args = new ArrayList<String>(tokens.length - 3);
        for (int index = 3; index < tokens.length; index++) {
            args.add(tokens[index]);
        }
        return ScenarioAction.at(tick, tokens[2], args);
    }

    private static ScenarioAction parseDirectiveStep(String rest, int lineNo) {
        if (rest.isEmpty()) {
            throw new IllegalArgumentException("line " + lineNo + ": step requires an op");
        }
        String[] tokens = rest.split("\\s+");
        List<String> args = new ArrayList<String>(tokens.length - 1);
        for (int index = 1; index < tokens.length; index++) {
            args.add(tokens[index]);
        }
        return ScenarioAction.directive(tokens[0], args);
    }

    private static ScenarioObservation parseObservation(String rest, int lineNo) {
        if (rest.isEmpty()) {
            throw new IllegalArgumentException("line " + lineNo + ": observe requires a kind");
        }
        String[] tokens = rest.split("\\s+");
        List<String> args = new ArrayList<String>(tokens.length - 1);
        for (int index = 1; index < tokens.length; index++) {
            args.add(tokens[index]);
        }
        return ScenarioObservation.of(tokens[0], args);
    }

    private static void putOption(Map<String, String> options, String key, String value, int lineNo) {
        if (options.containsKey(key)) {
            throw new IllegalArgumentException("line " + lineNo + ": duplicate option: " + key);
        }
        options.put(key, value);
    }

    private static String requireValue(String key, String rest, int lineNo) {
        if (rest.isEmpty()) {
            throw new IllegalArgumentException("line " + lineNo + ": missing value for " + key);
        }
        return rest;
    }

    private static String stripComment(String raw) {
        if (raw == null) {
            return "";
        }
        for (int index = 0; index < raw.length(); index++) {
            if (raw.charAt(index) == '#'
                    && (index == 0 || Character.isWhitespace(raw.charAt(index - 1)))) {
                return raw.substring(0, index);
            }
        }
        return raw;
    }
}
