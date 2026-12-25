package org.lazuria.playtest;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One environment in a file: {@code time = 13000}, {@code rain = true} and the other methods as keys. */
final class EnvironmentFile {
    private static final Pattern LINE = Pattern.compile("([a-z]+)\\s*=\\s*([^#]+?)\\s*(#.*)?");
    private static final Pattern POSITION = Pattern.compile("\\[\\s*(-?\\d+)\\s*,\\s*(-?\\d+)\\s*,\\s*(-?\\d+)\\s*]");

    private EnvironmentFile() {}

    static Environment read(Path file) {
        Environment environment = Environment.DEFAULT;
        Set<String> keys = new HashSet<>();
        List<String> lines = ProjectSources.lines(file);
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index).trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            try {
                Matcher entry = LINE.matcher(line);
                if (!entry.matches()) throw new IllegalArgumentException("expected key = value, found " + line);
                if (!keys.add(entry.group(1))) throw new IllegalArgumentException(entry.group(1) + " is set twice");
                environment = with(environment, entry.group(1), entry.group(2));
            } catch (IllegalArgumentException failure) {
                throw new IllegalStateException(ProjectSources.shown(file) + ":" + (index + 1) + ": "
                        + failure.getMessage(), failure);
            }
        }
        return environment;
    }

    private static Environment with(Environment environment, String key, String value) {
        switch (key) {
            case "time": return environment.time(Long.parseLong(value));
            case "difficulty": return environment.difficulty(Integer.parseInt(value));
            case "rain": return on(key, value) ? environment.rain() : environment;
            case "thunder": return on(key, value) ? environment.thunder() : environment;
            case "spawn":
                Matcher at = POSITION.matcher(value);
                if (!at.matches()) throw new IllegalArgumentException("spawn must be [x, y, z], not " + value);
                return environment.spawn(new Pos(Integer.parseInt(at.group(1)), Integer.parseInt(at.group(2)),
                        Integer.parseInt(at.group(3))));
            default: throw new IllegalArgumentException("unknown key " + key
                    + "; the keys are time, rain, thunder, difficulty and spawn");
        }
    }

    private static boolean on(String key, String value) {
        if (value.equals("true")) return true;
        if (value.equals("false")) return false;
        throw new IllegalArgumentException(key + " must be true or false, not " + value);
    }
}
