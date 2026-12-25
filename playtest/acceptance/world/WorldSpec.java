package world;

import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

import java.util.Map;
import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.MouseButton;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Items;

/** The sounds and particles of a world, and the terrain a seed generates. */
public final class WorldSpec extends PlaytestSpec {
    private static Map<String, Integer> first;

    @Override protected void define() {
        describe("sounds and particles", () -> {
            test("a lever clicks where it is, in its tick", game().run(ctx -> {
                // Arrange
                BlockAt lever = ctx.place(Blocks.LEVER.meta(5)).at(8, 65, 10);
                ctx.player().moveTo(8, 65, 8).lookAt(8, 65, 10);
                ctx.tick();

                // Act
                ctx.input().click(MouseButton.RIGHT);

                // Assert
                expect(ctx.sounds().near(lever, 1).atTick(ctx.ticks())).toContain("random.click", 1);
                expect(ctx.sounds()).notToContain("random.explode");
            }));

            test("a broken block sounds like its material", game().run(ctx -> {
                BlockAt glass = ctx.place(Blocks.GLASS).at(8, 65, 10);
                ctx.player().moveTo(8, 65, 8).lookAt(glass);
                ctx.input().holdMouse(MouseButton.LEFT, 20);

                expect(glass).toBe(Blocks.AIR);
                expect(ctx.sounds().near(glass, 1)).toContain("random.glass", 1);
            }));

            test("TNT smokes and then explodes", game().run(ctx -> {
                BlockAt tnt = ctx.place(Blocks.TNT).at(8, 65, 14);
                ctx.place(Blocks.REDSTONE_TORCH_ON).at(8, 65, 15);

                ctx.tick(40);
                expect(tnt).toBe(Blocks.AIR);
                expect(ctx.sounds()).toContain("random.fuse", 1).notToContain("random.explode");
                expect(ctx.particles()).toContain("smoke").notToContain("explode");

                ctx.tick(60);
                expect(ctx.sounds()).toContain("random.explode", 1);
                expect(ctx.particles()).toContain("explode");
            }));

            test("a quiet world is quiet", game().run(ctx -> {
                ctx.tick(5);
                expect(ctx.sounds().near(ctx.block(40, 65, 40), 8)).toBeEmpty();
            }));
        });

        describe("generated terrain", () -> {
            test("has the bedrock, the ores and the ground of the seed", game().seed(42).worldgen().run(ctx -> {
                expect(ctx.block(8, 0, 8)).toBe(Blocks.BEDROCK);
                expect(ctx.chunk(0, 0)).toContain(Blocks.STONE, 5000).toContain(Blocks.COAL_ORE)
                        .notToContain(Blocks.NETHERRACK);
                expect(ctx.chunk(0, 0).count(Blocks.DIAMOND_ORE, 17, 127)).toBe(0);
                first = ctx.chunk(3, -2).blocks();
                expect(ctx.chunk(3, -2).biome()).toBe("Forest");
                expect(first.get("b1.7.3:coal_ore")).toBe(209);
                expect(first.get("b1.7.3:mossy_cobblestone")).toBe(12);
            }));

            test("is the same for the same seed", game().seed("42").worldgen().run(ctx -> {
                expect(ctx.chunk(3, -2).blocks()).toBe(first);
            }));

            test("is another one for another seed", game().seed(43).worldgen().run(ctx -> {
                expect(ctx.chunk(3, -2).blocks()).notToEqual(first);
            }));

            test("keeps a hole after it is saved and opened again", game().seed(42).worldgen().run(ctx -> {
                BlockAt hole = ctx.block(0, 5, 0).set(Blocks.GLASS);
                ctx.save().reopen();
                expect(hole).toBe(Blocks.GLASS);
                expect(ctx.block(8, 0, 8)).toBe(Blocks.BEDROCK);
                expect(ctx.player().give(Items.COAL).inventory()).contains(Items.COAL);
            }));
        });
    }
}
