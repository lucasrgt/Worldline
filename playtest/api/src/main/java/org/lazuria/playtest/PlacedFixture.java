package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Turns;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.GameWorld;

/** A fixture in the world of a test: always at the same corner, turned as the test asks. */
final class PlacedFixture {
    /** In front of the player, who stands at x 8 and z 8 and looks south, and on top of the flat ground. */
    private static final Pos CORNER = new Pos(8, 65, 11);
    private final Fixture fixture;
    private final Rotation turn;

    PlacedFixture(Fixture fixture, Rotation turn) { this.fixture = fixture; this.turn = turn; }

    void build(GameContext context) {
        GameWorld world = context.runtime().world();
        Map<BlockPosition, BlockState> blocks = new LinkedHashMap<>();
        for (Map.Entry<BlockPosition, Fixture.Cell> cell : fixture.cells().entrySet())
            blocks.put(at(cell.getKey()), state(cell.getValue()));
        for (BlockPosition refused : world.build(blocks))
            throw new IllegalStateException("the game does not keep " + Blocks.describe(blocks.get(refused)) + " at "
                    + name(refused) + source(refused) + ": it has nothing to stand on there");
        for (Map.Entry<BlockPosition, Fixture.Cell> cell : fixture.cells().entrySet())
            fill(world, at(cell.getKey()), cell.getValue());
    }

    private void fill(GameWorld world, Pos at, Fixture.Cell cell) {
        try {
            if (cell.data != null && !world.setSavedData(at, turned(cell.data)))
                throw new IllegalArgumentException(cell.block.key() + " has no block entity for its data");
            for (Consumer<Container> items : cell.contents) items.accept(new Container(world, at));
        } catch (IllegalArgumentException failure) {
            throw new IllegalStateException(name(at) + source(at) + ": " + failure.getMessage(), failure);
        }
    }

    private BlockState state(Fixture.Cell cell) {
        BlockState state;
        try { state = cell.block.state(); }
        catch (IllegalArgumentException unknown) {
            throw new IllegalStateException(cell.source == null ? unknown.getMessage()
                    : cell.source + ": " + unknown.getMessage(), unknown);
        }
        return new BlockState(state.legacyId(), Blocks.byId(state.legacyId()) == null
                ? Registry.active().turn(cell.block.key(), state.metadata(), turn.quarters())
                : Turns.metadata(state.legacyId(), state.metadata(), turn.quarters()));
    }

    /** A block that a piston moves keeps its direction in its data too. */
    private Map<String, Object> turned(Map<String, Object> data) {
        if (!(data.get("facing") instanceof Integer)) return data;
        Map<String, Object> copy = new LinkedHashMap<>(data);
        copy.put("facing", Turns.metadata(Blocks.PISTON.legacyId(), (Integer) data.get("facing"), turn.quarters()));
        return copy;
    }

    /** Positions outside the box are fine: they are its neighbours. */
    Pos rel(int x, int y, int z) { return at(new Pos(x, y, z)); }

    private Pos at(BlockPosition inside) {
        Pos turned = turn.turn(inside.x(), inside.y(), inside.z(), fixture.width(), fixture.depth());
        return new Pos(CORNER.x() + turned.x(), CORNER.y() + turned.y(), CORNER.z() + turned.z());
    }

    /** A world position as the test names it. */
    String name(BlockPosition at) {
        Pos back = back(at);
        return "rel" + back;
    }

    private Pos back(BlockPosition at) {
        return turn.back(at.x() - CORNER.x(), at.y() - CORNER.y(), at.z() - CORNER.z(),
                fixture.width(), fixture.depth());
    }

    boolean holds(BlockPosition at) {
        Pos back = back(at);
        return fixture.holds(back.x(), back.y(), back.z());
    }

    private String source(BlockPosition at) {
        Fixture.Cell cell = fixture.cells().get(back(at));
        return cell == null || cell.source == null ? "" : " (" + cell.source + ")";
    }

    /** After every tick, no block may stand outside the box that did not stand there at the start. */
    Runnable seal(GameContext context) {
        List<BlockPosition> ground = outside(context);
        return () -> {
            for (BlockPosition stray : outside(context)) if (!ground.contains(stray))
                throw new WorldlineAssertionError("write outside the sealed area: "
                        + Blocks.describe(context.runtime().world().block(stray)) + " at " + name(stray),
                        "nothing outside " + fixture, name(stray));
        };
    }

    private List<BlockPosition> outside(GameContext context) {
        boolean sideways = turn.quarters() % 2 == 1;
        int width = sideways ? fixture.depth() : fixture.width(), depth = sideways ? fixture.width() : fixture.depth();
        return new ArrayList<>(context.runtime().world().blocksOutside(CORNER,
                new Pos(CORNER.x() + width - 1, CORNER.y() + fixture.height() - 1, CORNER.z() + depth - 1)));
    }
}
