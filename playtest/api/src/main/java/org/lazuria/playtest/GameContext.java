package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockFace;
import worldline.api.BlockPosition;
import worldline.api.GameEntity;
import worldline.api.GameWorld;

/**
 * The context of a test or hook that uses the game: blocks bound to this test's world, a tick count and
 * checks at a chosen tick. A test and its hooks share one, for one attempt.
 */
public final class GameContext extends RunContext {
    static final int AUTO_TICKS = 200;
    private static final ThreadLocal<GameContext> ACTIVE = new ThreadLocal<>(), CURRENT = new ThreadLocal<>();
    private final Rules rules = new Rules(this);
    private int ticks, autoTicks, probing;
    private Checks<?> pending;
    private boolean prepared, resumed;
    private PlacedFixture fixture;
    private final Registry registry = Registry.active();
    private final Map<Class<?>, Object> extensions = new HashMap<>();
    private Machines machines;

    private GameContext(TestContext context) { super(context); }

    /** The one context that a test, its setup and its hooks share. */
    static GameContext of(TestContext context) {
        GameContext current = CURRENT.get();
        if (current == null || current.context != context) CURRENT.set(current = new GameContext(context));
        return current;
    }

    /** The next test of a batch goes on in the world and at the tick of the one before it. */
    static void resume(TestContext context) {
        GameContext current = CURRENT.get();
        if (current == null) throw new IllegalStateException("no test of this batch ran before");
        current.context = context;
        current.resumed = true;
        current.rules.next();
        current.extensions.clear();
    }

    /** A hook as the runner calls it. */
    static TestHook hook(GameBody body) {
        if (body == null) throw new NullPointerException("hook");
        return context -> of(context).run(body);
    }

    /** Runs a body, a hook or the setup in this context, and the check it ends with. */
    void run(GameBody body) throws Exception {
        GameContext outer = ACTIVE.get();
        ACTIVE.set(this);
        try {
            body.run(this);
            flush();
        } catch (Exception | Error stopped) { // by a line after a check that failed
            flush();
            throw stopped;
        } finally {
            if (outer == null) ACTIVE.remove(); else ACTIVE.set(outer);
        }
    }

    /** What the test asked for before its body, once; the ticks of the test count from its end. */
    void prepare(GameBody setup) throws Exception {
        if (prepared) return;
        prepared = true;
        run(setup);
        ticks = 0;
    }

    /** The body: its ticks count from 0, whatever the hooks before it ticked. */
    void body(GameBody body) throws Exception {
        if (!resumed) ticks = 0;
        run(ctx -> { body.run(ctx); finish(); });
    }

    /** The block at a position, bound to this test's world. */
    public BlockAt block(int x, int y, int z) { return block(new Pos(x, y, z)); }
    /** The box of blocks between two corners, both included. */
    public Region region(Place from, Place to) { flush(); return new Region(this, from.pos(), to.pos()); }

    public BlockAt block(BlockPosition position) { flush(); return new BlockAt(this, pos(position)); }

    /** The block at a position of the test's fixture, counted from its lowest corner and turned with it. */
    public BlockAt rel(int x, int y, int z) {
        if (fixture == null) throw new IllegalStateException("ctx.rel needs a fixture: game().fixture(...)");
        return block(fixture.rel(x, y, z));
    }

    /** A block to place: {@code ctx.place(Blocks.FURNACE).at(8, 65, 8)}. */
    public Placement place(BlockType type) { flush(); return new Placement(this, type); }

    public Placement place(worldline.api.BlockState state) { return place(StateBlock.of(state)); }

    /** Breaks the block at a position with an empty hand. */
    public void breakBlock(BlockPosition position) { block(position).breakByHand(); }
    public void breakBlock(BlockPosition position, ItemType tool) { block(position).breakWith(tool); }

    /** Right-clicks a block with an empty hand, as the player, wherever the player stands. */
    public void useBlock(Place block) { actions().use(block.pos(), (BlockFace) null); }

    /** Right-clicks a block with an item in the selected hotbar slot, where the result of the click stays. */
    public void useBlock(Place block, ItemType item) { actions().use(block.pos(), item, null); }

    /** The same on one face of the block, such as the wall to put a torch on. */
    public void useBlock(Place block, ItemType item, BlockFace face) { actions().use(block.pos(), item, face); }

    public void pushButton(Place button) { actions().press("pushButton", button.pos(), Blocks.STONE_BUTTON, "button"); }
    public void toggleLever(Place lever) { actions().press("toggleLever", lever.pos(), Blocks.LEVER, "lever"); }

    /**
     * Powers a block for {@code ticks} ticks: an empty place holds a redstone torch for that long, and a
     * solid block a lever on a free side.
     */
    public void pulseRedstone(Place block, int ticks) { actions().pulse(block.pos(), ticks); }

    /** Runs the random tick of one block now, such as the growth of a crop. */
    public void forceRandomTick(Place block) { actions().randomTick(block.pos()); }

    /** Runs the tick a block asked for now, such as the delay of a repeater, and takes it off the list. */
    public void forceScheduledTick(Place block) { actions().scheduledTick(block.pos()); }

    /** Spawns a mob or another entity with its feet on the floor of a block. */
    public Entity spawn(EntityType type, Place at) { return actions().spawn(type, at.pos()); }

    /** The only entity of a kind; fails when there is none or more than one. */
    public Entity entity(EntityType type) {
        List<Entity> found = entities(type);
        if (found.size() == 1) return found.get(0);
        throw new WorldlineAssertionError(found.size() + " " + type.key() + " in the world", "1 " + type.key(),
                found.isEmpty() ? "none" : found.toString());
    }

    /** Every entity of a kind that is in the world now. */
    public List<Entity> entities(EntityType type) {
        if (type == null) throw new NullPointerException("type");
        flush();
        List<Entity> found = new ArrayList<>();
        for (GameEntity entity : runtime().world().entities())
            if (type.matches(entity)) found.add(new Entity(this, type, entity));
        return Collections.unmodifiableList(found);
    }

    /** An item entity to spawn: {@code ctx.spawnItem(item("examplemod:ruby")).at(8, 65, 10)}. */
    public ItemSpawn spawnItem(ItemType item) { flush(); return new ItemSpawn(this, item); }

    /** The item entities lying in the world now. */
    public DroppedItems droppedItems() { flush(); return new DroppedItems(this); }

    /** How many of an item the player, every container and the ground hold, whatever its damage value. */
    public int countEverywhere(ItemType item) {
        if (item == null) throw new NullPointerException("item");
        if (item.variant()) throw new IllegalArgumentException("countEverywhere counts every variant of " + item.key());
        flush();
        return runtime().world().items().count(item.legacyId()) + runtime().player().items().count(item.legacyId());
    }

    /** The sounds the world sent out since the test began. */
    public WorldEffects sounds() { flush(); return new WorldEffects("sounds", this, GameWorld::sounds); }

    /** The particles the world sent out since the test began. */
    public WorldEffects particles() {
        flush(); return new WorldEffects("particles", this, GameWorld::particles);
    }

    /** A chunk by its chunk coordinates, block coordinates divided by 16; loads it with its neighbours. */
    public ChunkAt chunk(int x, int z) { flush(); return new ChunkAt(runtime().world(), x, z); }

    /** The same handle as {@link #block(BlockPosition)}, for computed positions. */
    public BlockAt at(BlockPosition position) { return block(position); }

    /** The container block entity at a position; fails when the block there has none. */
    public Container container(BlockPosition position) { return block(position).container(); }

    public void setBlock(BlockPosition position, BlockType type) { block(position).set(type); }

    /** Saves the world and the player now; {@code ctx.save().reopen()} also loads them again. */
    public WorldSave save() { flush(); runtime().saveWorld(); return new WorldSave(this); }

    /** Ticks this test has run; 0 when the body starts. */
    public int ticks() { if (autoTicks() > 0) flush(); return ticks; }
    @Override public void tick() { flush(); step(); }
    /** Ticks until {@link #ticks()} is {@code tick}; fails when that tick has already passed. */
    public void tickTo(int tick) {
        flush();
        if (tick < ticks)
            throw new IllegalStateException("tick " + tick + " is in the past; the test is at tick " + ticks);
        while (ticks < tick) tick();
    }
    public void tick(int count) {
        if (count < 0) throw new IllegalArgumentException("tick count must not be negative");
        for (int index = 0; index < count; index++) tick();
    }

    /** Runs a check after every tick until the test ends; it cannot tick the game itself. */
    public void onEachTick(Runnable check) { flush(); rules.onEachTick(check); }

    /** Ticks until no block tick is pending, no piston moves and no block falls; returns the ticks it took. */
    public int settle() { return settle(autoTicks > 0 ? autoTicks : AUTO_TICKS); }
    public int settle(int maximum) { flush(); return rules.settle(maximum); }

    /** Numbered steps that run as they are chained, so that a failure names its step. */
    public Sequence sequence() { flush(); return new Sequence(this); }

    /** Runs a part of the test in which every check waits up to 200 ticks to pass. */
    public void autoTick(Runnable part) { autoTick(AUTO_TICKS, part); }
    public void autoTick(int maximum, Runnable part) {
        flush();
        int before = autoTicks;
        autoTicks(maximum);
        try { part.run(); flush(); } finally { autoTicks = before; }
    }

    public Player player() { flush(); return new Player(this); }
    /** The player's keyboard and mouse. */
    public Input input() { flush(); return new Input(this, runtime().input()); }
    static GameContext active() { return ACTIVE.get(); }
    @Override GameContext self() { return this; }

    SemanticSelector modSelector(String key, SemanticSelector.Kind kind) {
        int id = kind == SemanticSelector.Kind.ITEM ? runtime().world().itemId(key) : -1;
        if (id < 0) id = runtime().world().blockId(key);
        if (id < 0) throw new IllegalArgumentException("WLTEST E2101: no promoted mapping or loaded mod key for "
                + key + known(runtime().world().modNames()));
        return new SemanticSelector(key, kind, id, 0, "mod", SemanticSelector.Access.READ_ONLY,
                SemanticSelector.Stability.EXPERIMENTAL);
    }

    private static String known(List<String> names) {
        return names.isEmpty() ? "" : "; the installed mods have " + String.join(", ", names);
    }

    /** What an extension added for its mod, such as {@code ctx.ext(Energy.class).at(cell)}; one per test. */
    public <T> T ext(Class<T> type) {
        if (type == null) throw new NullPointerException("type");
        Object value = extensions.get(type);
        if (value == null) extensions.put(type, value = registry.context(type, this));
        return type.cast(value);
    }

    Registry registry() { return registry; }
    Machines machines() { return machines == null ? machines = new Machines(registry) : machines; }

    private WorldActions actions() { flush(); return new WorldActions(this); }

    Rules rules() { return rules; }
    void fixture(PlacedFixture value) { fixture = value; }

    /** A position as the test named it: {@code rel(4, 1, 0)} inside its fixture. */
    String name(BlockPosition at) {
        return fixture != null && fixture.holds(at) ? fixture.name(at) : pos(at).toString();
    }
    int autoTicks() { return probing > 0 ? 0 : autoTicks; }
    void autoTicks(int maximum) {
        if (maximum < 0) throw new IllegalArgumentException("auto-tick needs at least 1 tick");
        autoTicks = maximum;
    }

    List<Entity> falling() { return entities(org.lazuria.playtest.vanilla.Entities.FALLING_BLOCK); }

    /** One tick, with the checks that follow every tick. */
    void step() {
        if (probing > 0) throw new IllegalStateException("a check cannot tick the game");
        context.tick(); ticks++; rules.ticked();
    }

    /** Another {@code expect} begins: the one before it gets no more chance to wait. */
    void turn(Checks<?> next) { if (pending != next) flush(); }
    void pend(Checks<?> checks) { pending = checks; }

    boolean claim(Checks<?> checks) {
        if (pending != checks) return false;
        pending = null; return true;
    }

    /** What the checks in {@code action} fail with at this tick, or null; they do not wait. */
    Throwable probe(Runnable action) {
        Checks<?> outer = pending;
        pending = null; probing++;
        try { return failure(() -> { action.run(); flush(); }); }
        finally { pending = outer; probing--; }
    }

    static Throwable failure(Runnable action) {
        try { action.run(); return null; }
        catch (AssertionError | RuntimeException failure) { return failure; }
    }

    static void raise(Throwable failure) {
        if (failure instanceof Error) throw (Error) failure;
        throw (RuntimeException) failure;
    }

    /** A failure while the test was being set up, by a hook or by a part of {@code game()}. */
    static Throwable setup(String where, Throwable failure) {
        String message = String.valueOf(failure.getMessage()).replaceFirst("^Setup failed: ", "");
        IllegalStateException setup = new IllegalStateException("Setup failed in " + where + ": " + message, failure);
        setup.setStackTrace(failure.getStackTrace());
        return setup;
    }

    /** The failure with a lead in its message, at the same line. */
    static Throwable named(Throwable failure, String lead) {
        return told(failure, lead + ": " + failure.getMessage());
    }

    static Throwable told(Throwable failure, String message) {
        Throwable named = failure instanceof WorldlineAssertionError
                ? ((WorldlineAssertionError) failure).told(message) : new IllegalStateException(message, failure);
        named.setStackTrace(failure.getStackTrace());
        return named;
    }

    /** The body returned: the last check and those for the end run. */
    private void finish() { flush(); rules.finish(); flush(); }

    void advanceTo(int tick, StackTraceElement[] origin) {
        try { tickTo(tick); }
        catch (IllegalStateException failure) { failure.setStackTrace(origin); throw failure; }
    }

    /** Nothing waits on the last check any more: it fails now if it failed. */
    @Override void flush() {
        Checks<?> checks = pending;
        pending = null;
        if (checks != null) checks.settle();
    }

    void observe(BlockPosition position) {
        observe("block[" + position.x() + "," + position.y() + "," + position.z() + "]", "BLOCK_STATE");
    }
    void observe(String field, String role) { TestObservation.record(ticks, field, role); }

    static Pos pos(BlockPosition position) {
        if (position == null) throw new NullPointerException("position");
        return position instanceof Pos ? (Pos) position : new Pos(position.x(), position.y(), position.z());
    }

    /** Spec frames only: drops the Playtest frames above the caller. */
    static StackTraceElement[] origin() {
        StackTraceElement[] frames = new Throwable().getStackTrace();
        int start = 0;
        while (start < frames.length - 1 && Playtest.library(frames[start].getClassName())) start++;
        return java.util.Arrays.copyOfRange(frames, start, frames.length);
    }
}
