package org.lazuria.playtest;

import java.io.Serializable;
import java.lang.invoke.SerializedLambda;
import java.lang.reflect.Method;
import java.util.Arrays;

/** A reference to a {@link Matcher} method, by the number of arguments it takes after the value. */
public final class MatcherMethod {
    private MatcherMethod() {}

    public interface None<T> extends Serializable { MatchResult match(T value); }
    public interface One<T, A> extends Serializable { MatchResult match(T value, A first); }
    public interface Two<T, A, B> extends Serializable { MatchResult match(T value, A first, B second); }

    /** The call as a message names it, such as {@code storesEnergy(500)}. */
    static String call(Serializable method, Object... arguments) {
        if (method == null) throw new NullPointerException("matcher");
        String values = Arrays.toString(arguments);
        return name(method) + "(" + values.substring(1, values.length() - 1) + ")";
    }

    /** A method reference keeps the name of its method for serialization; a lambda has none worth telling. */
    private static String name(Serializable method) {
        try {
            Method replace = method.getClass().getDeclaredMethod("writeReplace");
            replace.setAccessible(true);
            String name = ((SerializedLambda) replace.invoke(method)).getImplMethodName();
            return name.startsWith("lambda$") ? "the matcher" : name;
        } catch (ReflectiveOperationException | RuntimeException hidden) { return "the matcher"; }
    }
}
