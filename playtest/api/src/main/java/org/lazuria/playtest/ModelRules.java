package org.lazuria.playtest;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** The actions and invariants of one {@link Model} class, by name, so that a seed picks the same ones everywhere. */
final class ModelRules {
    final List<ModelAction> actions = new ArrayList<>();
    final List<Method> invariants = new ArrayList<>();

    ModelRules(Class<?> type) {
        Method[] methods = type.getMethods();
        Arrays.sort(methods, Comparator.comparing(Method::toGenericString));
        for (Method method : methods) {
            Action action = method.getAnnotation(Action.class);
            if (action != null) actions.add(new ModelAction(open(method), condition(type, method, action.when())));
            if (!method.isAnnotationPresent(Invariant.class)) continue;
            if (method.getParameterCount() > 0)
                throw refused(type, method.getName() + ": an @Invariant takes no parameters");
            invariants.add(open(method));
        }
        for (Method method : type.getDeclaredMethods()) if (!Modifier.isPublic(method.getModifiers())
                && (method.isAnnotationPresent(Action.class) || method.isAnnotationPresent(Invariant.class)))
            throw refused(type, method.getName() + ": an @Action or @Invariant must be public");
        if (actions.isEmpty()) throw refused(type, "a model needs an @Action");
        if (invariants.isEmpty()) throw refused(type, "a model needs an @Invariant");
    }

    private static Method condition(Class<?> type, Method action, String name) {
        if (name.isEmpty()) return null;
        try {
            Method when = type.getMethod(name);
            if (when.getReturnType() == boolean.class) return open(when);
        } catch (NoSuchMethodException missing) { /* the same message as for another return type */ }
        throw refused(type, action.getName() + ": there is no public boolean " + name + "()");
    }

    private static IllegalStateException refused(Class<?> type, String why) {
        return new IllegalStateException(type.getSimpleName() + (why.startsWith("a model") ? ": " : ".") + why);
    }

    private static Method open(Method method) { method.setAccessible(true); return method; }

    static Object call(Method method, Object target, Object... values) throws Exception {
        try { return method.invoke(target, values); }
        catch (InvocationTargetException wrapped) {
            if (wrapped.getCause() instanceof Error) throw (Error) wrapped.getCause();
            throw (Exception) wrapped.getCause();
        }
    }
}
