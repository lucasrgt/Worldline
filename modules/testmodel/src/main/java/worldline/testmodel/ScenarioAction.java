package worldline.testmodel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** One ordered scenario step: either tick-scheduled ({@code @ TICK OP ...}) or declarative. */
public final class ScenarioAction {
    private final int tick;
    private final String op;
    private final List<String> args;

    private ScenarioAction(int tick, String op, List<String> args) {
        this.tick = tick;
        this.op = requireToken(op, "step op");
        List<String> copy = new ArrayList<String>(args.size());
        for (String arg : args) {
            copy.add(requireArg(arg));
        }
        this.args = Collections.unmodifiableList(copy);
    }

    public static ScenarioAction at(int tick, String op, List<String> args) {
        if (tick < 0) {
            throw new IllegalArgumentException("step tick must be >= 0: " + tick);
        }
        return new ScenarioAction(tick, op, args == null ? Collections.<String>emptyList() : args);
    }

    public static ScenarioAction directive(String op, List<String> args) {
        return new ScenarioAction(-1, op, args == null ? Collections.<String>emptyList() : args);
    }

    public boolean isTicked() {
        return tick >= 0;
    }

    public int tick() {
        return tick;
    }

    public String op() {
        return op;
    }

    public List<String> args() {
        return args;
    }

    public String formatLine() {
        StringBuilder out = new StringBuilder();
        if (isTicked()) {
            out.append("@ ").append(tick).append(' ').append(op);
        } else {
            out.append("step ").append(op);
        }
        for (String arg : args) {
            out.append(' ').append(arg);
        }
        return out.toString();
    }

    private static String requireToken(String value, String role) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(role + " is blank");
        }
        String trimmed = value.trim();
        for (int index = 0; index < trimmed.length(); index++) {
            char ch = trimmed.charAt(index);
            if (Character.isWhitespace(ch) || Character.isISOControl(ch)) {
                throw new IllegalArgumentException("invalid " + role + ": " + value);
            }
        }
        return trimmed;
    }

    private static String requireArg(String value) {
        if (value == null || value.isEmpty()) {
            throw new IllegalArgumentException("step argument is empty");
        }
        for (int index = 0; index < value.length(); index++) {
            char ch = value.charAt(index);
            if (ch == '\n' || ch == '\r' || Character.isISOControl(ch)) {
                throw new IllegalArgumentException("invalid step argument: " + value);
            }
        }
        return value;
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof ScenarioAction)) {
            return false;
        }
        ScenarioAction that = (ScenarioAction) other;
        return tick == that.tick && op.equals(that.op) && args.equals(that.args);
    }

    @Override public int hashCode() {
        return Objects.hash(Integer.valueOf(tick), op, args);
    }

    @Override public String toString() {
        return formatLine();
    }
}
