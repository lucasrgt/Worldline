package worldline.testmodel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** One declarative observation checked against a scenario's recorded trace. */
public final class ScenarioObservation {
    private final String kind;
    private final List<String> args;

    private ScenarioObservation(String kind, List<String> args) {
        if (kind == null || kind.trim().isEmpty()) {
            throw new IllegalArgumentException("observation kind is blank");
        }
        String clean = kind.trim();
        for (int index = 0; index < clean.length(); index++) {
            char ch = clean.charAt(index);
            if (Character.isWhitespace(ch) || Character.isISOControl(ch)) {
                throw new IllegalArgumentException("invalid observation kind: " + kind);
            }
        }
        this.kind = clean;
        List<String> copy = new ArrayList<String>(args.size());
        for (String arg : args) {
            if (arg == null || arg.isEmpty()) {
                throw new IllegalArgumentException("observation argument is empty");
            }
            for (int index = 0; index < arg.length(); index++) {
                char ch = arg.charAt(index);
                if (ch == '\n' || ch == '\r' || Character.isISOControl(ch)) {
                    throw new IllegalArgumentException("invalid observation argument: " + arg);
                }
            }
            copy.add(arg);
        }
        this.args = Collections.unmodifiableList(copy);
    }

    public static ScenarioObservation of(String kind, List<String> args) {
        return new ScenarioObservation(kind,
                args == null ? Collections.<String>emptyList() : args);
    }

    public String kind() {
        return kind;
    }

    public List<String> args() {
        return args;
    }

    public String formatLine() {
        StringBuilder out = new StringBuilder("observe ").append(kind);
        for (String arg : args) {
            out.append(' ').append(arg);
        }
        return out.toString();
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof ScenarioObservation)) {
            return false;
        }
        ScenarioObservation that = (ScenarioObservation) other;
        return kind.equals(that.kind) && args.equals(that.args);
    }

    @Override public int hashCode() {
        return Objects.hash(kind, args);
    }

    @Override public String toString() {
        return formatLine();
    }
}
