package org.lazuria.playtest;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.Function;

/**
 * Plays sequences of a {@link Model}, each in a world of its own. The runner says what to play next, a new
 * sequence or the steps of one before, and reads what happened.
 */
public final class ModelTest {
    private static final int LONGEST_WAIT = 40, WAITS_ONE_IN = 4, IDLE_WAITS = 3;
    private final Function<GameContext, ? extends Model> factory;
    private List<ModelStep> planned, steps = new ArrayList<>();
    private Random random;
    private int actions;
    private Class<?> type;
    private Method broken;
    private boolean invariant;

    ModelTest(Function<GameContext, ? extends Model> factory) {
        if (factory == null) throw new NullPointerException("factory");
        this.factory = factory;
    }

    /** The next attempt plays a new sequence of at most {@code actions} steps. */
    public void generate(long seed, int actions) { random = new Random(seed); planned = null; this.actions = actions; }

    /** The next attempt plays these steps, and leaves out the ones that are not allowed then. */
    public void replay(List<ModelStep> steps) { planned = new ArrayList<>(steps); }

    /** What the last attempt played, up to the step that broke a rule. */
    public List<ModelStep> steps() { return Collections.unmodifiableList(steps); }

    /** The invariant or the action that failed in the last attempt, or null. */
    public String broken() { return broken == null ? null : broken.getName(); }

    void play(GameContext ctx) throws Exception {
        steps = new ArrayList<>();
        broken = null;
        Model model = factory.apply(ctx);
        if (model == null) throw new NullPointerException("the factory returned no model");
        type = model.getClass();
        ModelRules rules = new ModelRules(type);
        check(ctx, model, rules);
        int idle = 0;
        for (int index = 0; index < (planned == null ? actions : planned.size()) && idle < IDLE_WAITS; index++) {
            ModelStep step;
            if (planned == null) {
                List<ModelAction> allowed = new ArrayList<>();
                for (ModelAction action : rules.actions) if (action.allowed(model)) allowed.add(action);
                ctx.flush();
                idle = allowed.isEmpty() ? idle + 1 : 0;
                step = allowed.isEmpty() || random.nextInt(WAITS_ONE_IN) == 0
                        ? new ModelStep(null, 1 + random.nextInt(LONGEST_WAIT))
                        : allowed.get(random.nextInt(allowed.size())).pick(random);
            } else {
                step = planned.get(index);
                if (step.action != null) step = same(rules, step);
                if (step.action != null && !step.action.allowed(model)) continue;
            }
            steps.add(step);
            if (step.action == null) ctx.tick((Integer) step.values[0]);
            else run(ctx, model, step.action.method, false, step.values);
            check(ctx, model, rules);
        }
    }

    /** The step with the method of this attempt, whose model may be another object of the class. */
    private static ModelStep same(ModelRules rules, ModelStep step) {
        for (ModelAction action : rules.actions)
            if (action.method.equals(step.action.method)) return new ModelStep(action, step.values);
        throw new IllegalStateException("the factory returned another model, without " + step.action.name());
    }

    private void check(GameContext ctx, Model model, ModelRules rules) throws Exception {
        for (Method rule : rules.invariants) run(ctx, model, rule, true);
    }

    private void run(GameContext ctx, Model model, Method method, boolean rule, Object... values) throws Exception {
        try {
            ModelRules.call(method, model, values);
            ctx.flush();
        } catch (Exception | Error failure) {
            broken = method; invariant = rule;
            throw failure;
        }
    }

    /**
     * The failure of the last attempt with the rule it broke and the Java test that repeats it. {@code run}
     * tells which sequence it was, and {@code before} how many steps that one had.
     */
    public Throwable told(Throwable failure, String name, int run, int runs, long seed, int before) {
        StringBuilder text = new StringBuilder();
        if (invariant) text.append("invariant \"").append(broken.getAnnotation(Invariant.class).value())
                .append("\" broke ").append(steps.isEmpty() ? "before any action" : "after action " + steps.size());
        else text.append("action ").append(steps.get(steps.size() - 1).toString().replaceAll("^model\\.|;$", ""))
                .append(" failed");
        text.append(" (run ").append(run).append(" of ").append(runs).append(", seed ").append(seed).append("): ")
                .append(failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage())
                .append(line(failure)).append("\n\n");
        if (before > steps.size()) text.append("Shrunk from ").append(before).append(" actions to ")
                .append(steps.size()).append(". ");
        text.append("Paste this test to replay it:\n\n").append(source(name + ", run " + run, seed));
        if (failure instanceof WorldlineAssertionError) {
            WorldlineAssertionError told = ((WorldlineAssertionError) failure).told(text.toString());
            told.setStackTrace(failure.getStackTrace());
            return told;
        }
        AssertionError told = new AssertionError(text.toString(), failure);
        told.setStackTrace(failure.getStackTrace());
        return told;
    }

    /** The line of the model that failed, which is often in another file than the test. */
    private String line(Throwable failure) {
        for (StackTraceElement frame : failure.getStackTrace()) if (frame.getClassName().equals(type.getName()))
            return "\n  at " + frame.getFileName() + ":" + frame.getLineNumber();
        return "";
    }

    private String source(String name, long seed) {
        String model = type.getName().substring(type.getName().lastIndexOf('.') + 1).replace('$', '.');
        StringBuilder text = new StringBuilder("  test(\"").append(name.replace("\\", "\\\\").replace("\"", "\\\""))
                .append("\", game().seed(").append(seed).append(seed == (int) seed ? "" : "L")
                .append(").run(ctx -> {\n")
                .append("      ").append(model).append(" model = new ").append(model).append("(ctx);\n");
        for (ModelStep step : steps) text.append("      ").append(step).append('\n');
        if (invariant) text.append("      model.").append(broken.getName()).append("();\n");
        return text.append("  }));").toString();
    }
}
