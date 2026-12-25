package org.lazuria.playtest;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.lazuria.playtest.vanilla.Blocks;

/** What the extensions of a run offer. */
public final class Registry {
    private static final ThreadLocal<Registry> ACTIVE = new ThreadLocal<>();
    private static final Registry NONE = of(Collections.emptyList());
    private final List<PlaytestExtension> extensions;
    private final Map<Class<?>, Function<GameContext, ?>> contexts = new HashMap<>();
    private final Map<String, int[]> rotations = new HashMap<>();
    private final List<FluidAdapter> fluids = new ArrayList<>(), gases = new ArrayList<>();
    private final List<EnergyAdapter> energy = new ArrayList<>();
    private boolean complete;

    private Registry(List<PlaytestExtension> extensions) { this.extensions = extensions; }

    /** Checks the extensions and lets each register its parts. */
    public static Registry of(List<? extends PlaytestExtension> extensions) {
        Registry registry = new Registry(new ArrayList<>(extensions));
        for (PlaytestExtension extension : extensions) {
            for (Method method : extension.getClass().getDeclaredMethods())
                if (method.isAnnotationPresent(Matcher.class) && !(Modifier.isPublic(method.getModifiers())
                        && Modifier.isStatic(method.getModifiers()) && method.getReturnType() == MatchResult.class))
                    throw new IllegalStateException(extension.getClass().getSimpleName() + "." + method.getName()
                            + ": a @Matcher must be public static and return MatchResult");
            extension.register(registry);
        }
        registry.complete = true;
        return registry;
    }

    /** For the tests that this thread runs until {@link #clear}. */
    public static void install(Registry registry) { ACTIVE.set(registry); }
    public static void clear() { ACTIVE.remove(); }
    static Registry active() { return ACTIVE.get() == null ? NONE : ACTIVE.get(); }

    /** Offers {@code ctx.ext(type)}: one object per test, made when the test first asks for it. */
    public <T> Registry context(Class<T> type, Function<GameContext, T> factory) {
        if (type == null || factory == null) throw new NullPointerException("context");
        open();
        if (contexts.put(type, factory) != null)
            throw new IllegalStateException("two extensions offer " + type.getName());
        return this;
    }

    /**
     * The metadata a mod's block takes facing north, east, south and west, so that a rotated fixture can turn
     * it. A block whose metadata is not a direction has none: {@code rotation("examplemod:lamp")}.
     */
    public Registry rotation(String block, int... facing) {
        if (block == null || block.indexOf(':') < 1 || block.startsWith(Blocks.NAMESPACE))
            throw new IllegalArgumentException("not a mod block: " + block);
        if (facing.length != 0 && facing.length != 4) throw new IllegalArgumentException(block
                + ": a rotation table has 4 values, for north, east, south and west, not " + facing.length);
        open();
        if (rotations.put(block, facing.clone()) != null)
            throw new IllegalStateException(block + " has two rotation tables");
        return this;
    }

    /** Reads {@code handle.tank(name)} of the machines this adapter covers. */
    public Registry fluids(FluidAdapter adapter) { return add(fluids, adapter); }
    /** Reads {@code handle.gas(name)} of the machines this adapter covers. */
    public Registry gases(FluidAdapter adapter) { return add(gases, adapter); }
    /** Reads {@code handle.energy()} of the machines this adapter covers. */
    public Registry energy(EnergyAdapter adapter) { return add(energy, adapter); }

    private <T> Registry add(List<T> adapters, T adapter) {
        if (adapter == null) throw new NullPointerException("adapter");
        open();
        adapters.add(adapter); return this;
    }

    /** Null when no adapter covers the block. */
    FluidAdapter tanks(BlockAt block, boolean gas) {
        for (FluidAdapter adapter : gas ? gases : fluids) if (adapter.covers(block)) return adapter;
        return null;
    }
    EnergyAdapter energy(BlockAt block) {
        for (EnergyAdapter adapter : energy) if (adapter.covers(block)) return adapter;
        return null;
    }

    static IllegalStateException uncovered(String kind, BlockAt block) {
        return new IllegalStateException("no " + kind + " adapter for " + block.context().machines().name(block)
                + "\n\n  Add an adapter for its " + kind + " API to extensions in playtest.toml,\n"
                + "  or read the raw value with tileEntity().nbt(key).");
    }

    private void open() { if (complete) throw new IllegalStateException("register runs before the tests"); }

    <T> T context(Class<T> type, GameContext game) {
        Function<GameContext, ?> factory = contexts.get(type);
        if (factory == null) throw new IllegalStateException("no extension offers " + type.getName()
                + "; register it with registry.context(" + type.getSimpleName() + ".class, ...)");
        return type.cast(factory.apply(game));
    }

    /** A mod block's metadata after quarter turns clockwise. */
    int turn(String block, int metadata, int quarters) {
        if (quarters == 0) return metadata;
        int[] facing = rotations.get(block);
        if (facing == null && metadata == 0 || facing != null && facing.length == 0) return metadata;
        if (facing != null) for (int side = 0; side < facing.length; side++)
            if (facing[side] == metadata) return facing[(side + quarters) % facing.length];
        throw new IllegalStateException(block + (facing == null ? " has no rotation table"
                : " has no direction for metadata " + metadata + " in its rotation table") + "; rotation "
                + quarters * 90 + " would keep its metadata " + metadata);
    }

    /** A file under {@code playtest/} of the extension of that mod, or null when it has none. */
    List<String> lines(String mod, String file) {
        boolean known = false;
        for (PlaytestExtension extension : extensions) {
            if (!mod.equals(extension.mod())) continue;
            known = true;
            List<String> lines = new ExtensionFiles(extension).lines(file);
            if (lines != null) return lines;
        }
        if (!known) throw new IllegalStateException("no extension of the mod " + mod + " is installed");
        return null;
    }

    /** The machine maps that the extensions ship. */
    List<MachineMap> machines() {
        List<MachineMap> maps = new ArrayList<>();
        Set<URL> read = new HashSet<>();
        for (PlaytestExtension extension : extensions) {
            ExtensionFiles files = new ExtensionFiles(extension);
            if (files.source() == null || !read.add(files.source())) continue;
            for (String name : files.list("machines", ".toml"))
                maps.add(MachineMap.parse(name.substring(name.indexOf('/') + 1), files.lines(name)));
        }
        return maps;
    }
}
