package mods;

import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.GameContext;
import org.lazuria.playtest.MouseButton;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.GameEntity;
import worldline.api.GamePosition;

/** One spec for the probe mod of ModLoader, of Ornithe and of StationAPI, in the official client. */
public final class ProbeBlockSpec extends PlaytestSpec {
    private static final String PROBE = "worldline:probe_block";
    private static String firstWalk;

    @Override protected void define() {
        describe("probe block", () -> {
            test("adds one to its metadata every ten ticks", game().run(ctx -> {
                // Arrange
                BlockAt probe = ctx.place(block(PROBE)).at(8, 65, 10);

                // Act
                ctx.tick(25);

                // Assert
                expect(probe.state().metadata()).toBe(2);
            }));

            test("goes on after the world is saved and opened again", game().run(ctx -> {
                // Arrange
                BlockAt probe = ctx.place(block(PROBE)).at(8, 65, 10);
                ctx.tick(25);

                // Act
                ctx.save().reopen();

                // Assert
                expect(probe.state().legacyId()).toBe(block(PROBE).legacyId());
                expect(probe.state().metadata()).toBe(2);
            }));

            test("goes away when the player digs it", game().run(ctx -> {
                // Arrange
                BlockAt probe = ctx.place(block(PROBE)).at(8, 65, 10);
                ctx.player().moveTo(8, 65, 8).lookAt(probe);

                // Act
                ctx.input().holdMouse(MouseButton.LEFT, 160);

                // Assert
                expect(probe).toBe(Blocks.AIR);
            }));
        });

        describe("every test starts from the same world", () -> {
            test("a cow walks", game().run(ctx -> firstWalk = walk(ctx)));

            test("the same cow walks the same way", game().run(ctx -> expect(walk(ctx)).toBe(firstWalk)));
        });
    }

    private static String walk(GameContext ctx) {
        GamePosition start = new GamePosition(12.5D, 65.0D, 12.5D);
        GameEntity cow = ctx.runtime().world().spawn("minecraft:cow", start);
        ctx.tick(200);
        expect(cow.position()).notToEqual(start);
        return cow.id() + " " + cow.position();
    }
}
