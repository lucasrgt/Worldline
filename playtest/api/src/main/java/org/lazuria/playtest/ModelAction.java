package org.lazuria.playtest;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** An {@link Action} method: when it is allowed and the values it takes. */
final class ModelAction {
    final Method method;
    private final Method when;

    ModelAction(Method method, Method when) {
        this.method = method; this.when = when;
        for (Parameter parameter : method.getParameters()) {
            Class<?> type = parameter.getType();
            Between range = parameter.getAnnotation(Between.class);
            boolean number = type == int.class || type == long.class;
            if (!number && type != boolean.class && !type.isEnum()) throw refused("a parameter must be an int, a long, "
                    + "a boolean or an enum, not " + type.getSimpleName());
            if (number && range == null) throw refused("a number needs @Between(min = ..., max = ...)");
            if (!number && range != null) throw refused("@Between is for a number, not " + type.getSimpleName());
            if (range != null && (range.min() > range.max() || type == int.class
                    && (range.min() < Integer.MIN_VALUE || range.max() > Integer.MAX_VALUE)))
                throw refused("@Between(min = " + range.min() + ", max = " + range.max() + ") holds no "
                        + type.getSimpleName());
        }
    }

    private IllegalStateException refused(String why) {
        return new IllegalStateException(method.getDeclaringClass().getSimpleName() + "." + name() + ": " + why);
    }

    String name() { return method.getName(); }

    boolean allowed(Object model) throws Exception {
        return when == null || (Boolean) ModelRules.call(when, model);
    }

    ModelStep pick(Random random) {
        Parameter[] parameters = method.getParameters();
        Object[] values = new Object[parameters.length];
        for (int index = 0; index < values.length; index++) {
            Class<?> type = parameters[index].getType();
            Between range = parameters[index].getAnnotation(Between.class);
            if (type == boolean.class) values[index] = random.nextBoolean();
            else if (type.isEnum()) values[index] = type.getEnumConstants()[random.nextInt(
                    type.getEnumConstants().length)];
            else {
                long size = range.max() - range.min() + 1;
                long value = size <= 0 ? random.nextLong() : range.min() + Math.floorMod(random.nextLong(), size);
                values[index] = type == int.class ? (Object) (int) value : (Object) value;
            }
        }
        return new ModelStep(this, values);
    }

    List<Object> simpler(int index, Object value) {
        Parameter parameter = method.getParameters()[index];
        if (value instanceof Boolean) return (Boolean) value ? Arrays.<Object>asList(false) : new ArrayList<>();
        if (value instanceof Enum) {
            Object first = parameter.getType().getEnumConstants()[0];
            return first == value ? new ArrayList<>() : Arrays.asList(first);
        }
        return simpler(parameter.getAnnotation(Between.class).min(), ((Number) value).longValue(),
                value instanceof Long);
    }

    static List<Object> simpler(long least, long value, boolean wide) {
        List<Object> values = new ArrayList<>();
        for (long next : new long[] {least, least + (value - least) / 2, value - 1}) {
            Object boxed = wide ? (Object) next : (Object) (int) next;
            if (next >= least && next < value && !values.contains(boxed)) values.add(boxed);
        }
        return values;
    }
}
