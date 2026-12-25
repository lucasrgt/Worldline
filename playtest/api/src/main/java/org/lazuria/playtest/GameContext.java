package org.lazuria.playtest;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.AutomatedMinecraftRuntime;
import worldline.api.BlockFace;
import worldline.api.BlockPosition;
import worldline.api.GameEntity;
import worldline.api.GameUi;
import worldline.api.GameWorld;

/**
 * The context of a {@code game().run(ctx -> ...)} body: blocks bound to this test's world, a tick
 * count and checks at a chosen tick. {@link #testContext()} reaches every {@link TestContext} method.
 */
public final class GameContext {
    private static final int SETTLE_TICKS = 200;
    private static final ThreadLocal<GameContext> ACTIVE = new ThreadLocal<>();
    private final TestContext context;
    private final Rules rules = new Rules(this);
    private int ticks;
    private BlockCheck pending;

    GameContext(TestContext context) {
        if (context == null) throw new NullPointerException("context");
        this.context = context;
    }

    /** The block at a position, bound to this test's world. */
    public BlockAt block(int x, int y, int z) { return block(new Pos(x, y, z)); }
    /** The box of blocks between two corners, both included. */
    public Region region(Place from, Place to) { flush(); return new Region(this, from.pos(), to.pos()); }

    public BlockAt block(BlockPosition position) { flush(); return new BlockAt(this, pos(position)); }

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
    public int ticks() { return ticks; }
    public void tick() { flush(); context.tick(); ticks++; rules.ticked(); }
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

    /** Ticks until no block tick is pending, no piston moves and no block falls; returns the ticks it took. */
    public int settle() { return settle(SETTLE_TICKS); }
    public int settle(int maximum) { flush(); return rules.settle(maximum); }

    public long seed() { return context.seed(); }
    public int attempt() { return context.attempt(); }
    public AutomatedMinecraftRuntime runtime() { return context.runtime(); }
    public <T> T capability(Class<T> type) { return context.capability(type); }
    public Player player() { flush(); return new Player(this); }
    public GameUi ui() { flush(); return context.ui(); }
    /** The player's keyboard and mouse. */
    public Input input() { flush(); return new Input(this, runtime().input()); }
    public Path artifactDirectory() { return context.artifactDirectory(); }
    public void attach(String name, String text) { context.attach(name, text); }
    public void skip(String reason) { flush(); context.skip(reason); }
    /** The underlying test context, for the methods this class does not repeat. */
    public TestContext testContext() { flush(); return context; }

    static GameContext active() { return ACTIVE.get(); }
    void activate() { ACTIVE.set(this); }
    static void deactivate() { ACTIVE.remove(); }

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

    private WorldActions actions() { flush(); return new WorldActions(this); }

    Rules rules() { return rules; }

    List<Entity> falling() { return entities(org.lazuria.playtest.vanilla.Entities.FALLING_BLOCK); }

    void defer(BlockCheck check) { flush(); pending = check; }

    void claim(BlockCheck check) {
        if (pending != check) throw new IllegalStateException("atTick must follow its toBe directly");
        pending = null;
    }

    void advanceTo(int tick, StackTraceElement[] origin) {
        try { tickTo(tick); }
        catch (IllegalStateException failure) { failure.setStackTrace(origin); throw failure; }
    }

    /** Runs a check left without atTick at the current tick. */
    void flush() {
        BlockCheck check = pending;
        pending = null;
        if (check != null) check.run();
    }

    void observe(BlockPosition position) {
        TestObservation.record(ticks, "block[" + position.x() + "," + position.y() + "," + position.z() + "]",
                "BLOCK_STATE");
    }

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
