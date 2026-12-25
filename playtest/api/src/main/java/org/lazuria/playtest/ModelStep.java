package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** One action of a sequence with its values, or a wait. */
public final class ModelStep {
    /** Null for a wait, whose only value is its ticks. */
    final ModelAction action;
    final Object[] values;

    ModelStep(ModelAction action, Object... values) { this.action = action; this.values = values; }

    /** The same step with one value closer to its simplest, the simplest first. */
    public List<ModelStep> simpler() {
        List<ModelStep> steps = new ArrayList<>();
        for (int index = 0; index < values.length; index++)
            for (Object value : action == null ? ModelAction.simpler(1, (Integer) values[index], false)
                    : action.simpler(index, values[index])) {
                Object[] copy = values.clone();
                copy[index] = value;
                steps.add(new ModelStep(action, copy));
            }
        return steps;
    }

    /** The line of Java that repeats the step. */
    @Override public String toString() {
        if (action == null) return "ctx.tick(" + values[0] + ");";
        List<String> written = new ArrayList<>();
        for (Object value : values) written.add(value instanceof Long ? value + "L" : value instanceof Enum
                ? ((Enum<?>) value).getDeclaringClass().getSimpleName() + "." + ((Enum<?>) value).name()
                : String.valueOf(value));
        return "model." + action.name() + "(" + String.join(", ", written) + ");";
    }

    @Override public boolean equals(Object other) {
        return other instanceof ModelStep && ((ModelStep) other).action == action
                && Arrays.equals(((ModelStep) other).values, values);
    }
    @Override public int hashCode() { return Arrays.hashCode(values); }
}
