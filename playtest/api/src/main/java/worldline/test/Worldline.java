package worldline.test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import org.lazuria.playtest.Playtest;
import org.lazuria.playtest.TestCaseBuilder;
import org.lazuria.playtest.TestDefinition;

/** The pre-2.0 entry points that frozen evidence calls. New specs use {@link Playtest}. */
public final class Worldline {
    private Worldline() { }

    /** A test body over the pre-2.0 context type. */
    @FunctionalInterface
    public interface Body {
        void run(TestContext context) throws Exception;
    }

    public static TestDefinition test(String name, Body body) {
        if (body == null) throw new NullPointerException("body");
        return Playtest.test(name, new TestCaseBuilder().run(context -> body.run(legacy(context))));
    }

    public static void afterAll(Runnable hook) { Playtest.afterAll(hook); }

    private static TestContext legacy(org.lazuria.playtest.TestContext context) {
        InvocationHandler handler = (proxy, method, arguments) -> {
            try {
                return method.invoke(context, arguments);
            } catch (InvocationTargetException failure) {
                throw failure.getCause();
            }
        };
        return (TestContext) Proxy.newProxyInstance(Worldline.class.getClassLoader(),
                new Class<?>[] {TestContext.class}, handler);
    }
}
