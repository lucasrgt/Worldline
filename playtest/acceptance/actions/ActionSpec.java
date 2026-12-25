package actions;

import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Expect.expectAtEnd;
import static org.lazuria.playtest.Expect.given;
import static org.lazuria.playtest.Expect.softly;
import static org.lazuria.playtest.Playtest.*;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.Entity;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.Region;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Entities;
import org.lazuria.playtest.vanilla.Furnace;
import org.lazuria.playtest.vanilla.Items;
import worldline.api.BlockFace;

/** What a player and the game do to blocks and mobs, and the ways a test waits for it. */
public final class ActionSpec extends PlaytestSpec {
    @Override protected void define() {
        describe("a right click", () -> {
            test("opens a wooden door", game().run(ctx -> {
                BlockAt door = ctx.place(Blocks.WOODEN_DOOR).at(8, 65, 10);
                expect(door).toChange().from(Blocks.WOODEN_DOOR.meta(0)).to(Blocks.WOODEN_DOOR.meta(4))
                        .when(() -> ctx.useBlock(door));
            }));

            test("lights TNT and wears the flint", game().run(ctx -> {
                BlockAt stone = ctx.place(Blocks.STONE).at(8, 65, 12);
                ctx.useBlock(stone, Items.FLINT_AND_STEEL, BlockFace.UP);
                expect(stone.above()).toBe(Blocks.FIRE);
                expect(ctx.player()).holds(Items.FLINT_AND_STEEL).holds(Items.FLINT_AND_STEEL.damage(1));
            }));

            test("fills a bucket and empties it", game().run(ctx -> {
                BlockAt water = ctx.place(Blocks.WATER).at(8, 65, 10);
                ctx.useBlock(water, Items.BUCKET);
                expect(ctx.player()).holds(Items.WATER_BUCKET);
                expect(water).toBe(Blocks.AIR);
                ctx.useBlock(ctx.block(8, 64, 10), Items.WATER_BUCKET);
                expect(ctx.player()).holds(Items.BUCKET);
                expect(water).toBe(Blocks.FLOWING_WATER);
            }));

            test("puts a torch on the wall that was clicked", game().run(ctx -> {
                BlockAt wall = ctx.place(Blocks.STONE).at(8, 66, 10);
                ctx.useBlock(wall, Blocks.TORCH, BlockFace.WEST);
                expect(wall.west()).toBe(Blocks.TORCH.meta(2));
                expect(ctx.player().inventory()).isEmpty();
            }));

            test("leaves the held item and the head where they were", game().run(ctx -> {
                ctx.player().give(Items.COAL, 3).look(30, 10);
                BlockAt cake = ctx.place(Blocks.CAKE).at(8, 65, 10);
                ctx.useBlock(cake);
                expect(ctx.player()).holds(Items.COAL);
                expect(ctx.player().inventory()).contains(Items.COAL, 3).doesNotContain(Items.CAKE);
                expect(ctx.player().yaw()).toBe(30F);
            }));
        });

        describe("redstone", () -> {
            test("a lever opens an iron door and the world settles", game().run(ctx -> {
                BlockAt door = ctx.place(Blocks.IRON_DOOR).at(8, 65, 8);
                door.above().set(Blocks.IRON_DOOR.meta(8));
                BlockAt lever = ctx.place(Blocks.LEVER.meta(5)).at(7, 65, 8);
                ctx.sequence()
                        .run(() -> ctx.toggleLever(lever))
                        .waitUntil(() -> expect(door).toBe(Blocks.IRON_DOOR.meta(4)), 5)
                        .idle(20)
                        .run(() -> ctx.toggleLever(lever))
                        .waitUntil(() -> expect(door).toBe(Blocks.IRON_DOOR.meta(0)), 5)
                        .thenExpect(() -> expect(lever).toBe(Blocks.LEVER.meta(5)));
                expect(ctx.settle()).toBe(0);
            }));

            test("a button stays pressed for 20 ticks", game().run(ctx -> {
                ctx.place(Blocks.STONE).at(8, 65, 8);
                BlockAt button = ctx.place(Blocks.STONE_BUTTON).meta(2).at(7, 65, 8);
                ctx.pushButton(button);
                expect(button).toBe(Blocks.STONE_BUTTON.meta(10)).throughout(19);
                expect(button).toBe(Blocks.STONE_BUTTON.meta(2)).within(2);
            }));

            test("a pulse lasts as long as asked", game().run(ctx -> {
                BlockAt wire = ctx.place(Blocks.REDSTONE_WIRE).at(8, 65, 8);
                ctx.pulseRedstone(wire.west(), 4);
                expect(wire).toBe(Blocks.REDSTONE_WIRE.meta(15)).throughout(3);
                ctx.tick();
                expect(wire).toBe(Blocks.REDSTONE_WIRE.meta(0));
                expect(wire.west()).toBe(Blocks.AIR);

                BlockAt stone = ctx.place(Blocks.STONE).at(8, 65, 9);
                ctx.pulseRedstone(stone, 2);
                expect(wire).toBe(Blocks.REDSTONE_WIRE.meta(15));
                ctx.tick(2);
                expect(wire).toBe(Blocks.REDSTONE_WIRE.meta(0));
                expect(ctx.region(pos(7, 65, 8), pos(9, 66, 10))).doesNotContain(Blocks.LEVER);
            }));

            test("a forced tick runs the delay of a repeater", game().run(ctx -> {
                BlockAt repeater = ctx.place(Blocks.REPEATER_OFF).meta(1).at(8, 65, 8);
                ctx.pulseRedstone(repeater.west(), 40);
                expect(repeater).toBe(Blocks.REPEATER_OFF);
                ctx.forceScheduledTick(repeater);
                expect(repeater).toBe(Blocks.REPEATER_ON);
            }));

            test("an action on the wrong block fails there", game().run(ctx -> {
                BlockAt floor = ctx.block(8, 64, 8);
                expect(message(() -> ctx.pushButton(floor)))
                        .toBe("pushButton at (8, 64, 8): expected a button, found b1.7.3:stone [1:0]");
                expect(message(() -> ctx.forceRandomTick(floor)))
                        .toBe("forceRandomTick at (8, 64, 8): expected a block with random ticks, "
                                + "found b1.7.3:stone [1:0]");
                expect(message(() -> ctx.forceScheduledTick(floor)))
                        .toBe("forceScheduledTick at (8, 64, 8): no scheduled tick pending");
            }));
        });

        describe("blocks over time", () -> {
            test("a stick burns out", game().run(ctx -> {
                BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
                furnace.container().put(Furnace.FUEL, Items.STICK).put(Furnace.INPUT, Blocks.IRON_ORE);
                expect(furnace).toPassThrough(Blocks.FURNACE, Blocks.LIT_FURNACE, Blocks.FURNACE).within(120);
                expect(ctx.ticks()).toBe(101);
            }));

            test("coal smelts one iron ore", game().run(ctx -> {
                BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
                furnace.container().put(Furnace.FUEL, Items.COAL).put(Furnace.INPUT, Blocks.IRON_ORE);
                expect(() -> furnace.container().get(Furnace.OUTPUT)).toBe(Items.IRON_INGOT).within(220);
                expect(ctx.ticks()).toBe(200);
            }));

            test("a sapling grows into a tree by forced ticks", game().run(ctx -> {
                ctx.place(Blocks.DIRT).at(8, 64, 8);
                BlockAt sapling = ctx.place(Blocks.SAPLING).at(8, 65, 8);
                for (int count = 0; count < 2000 && Blocks.SAPLING.matches(sapling.state()); count++)
                    ctx.forceRandomTick(sapling);
                expect(sapling).toBe(Blocks.LOG);
                expect(ctx.ticks()).toBe(0);
            }));

            test("a cactus ages one step per random tick", game().run(ctx -> {
                ctx.place(Blocks.SAND).at(8, 64, 8);
                BlockAt cactus = ctx.place(Blocks.CACTUS).at(8, 65, 8);
                ctx.forceRandomTick(cactus);
                expect(cactus).toBe(Blocks.CACTUS.meta(1));
            }));

            test("auto-tick waits for water and settle for its end", game().autoTick().run(ctx -> {
                BlockAt source = ctx.place(Blocks.FLOWING_WATER).at(8, 65, 8);
                expect(source.offset(3, 0, 0)).toBe(Blocks.FLOWING_WATER);
                expect(ctx.settle()).toBeGreaterThan(0);
                expect(source.offset(7, 0, 0)).toBe(Blocks.WATER.meta(7)).now();
                expect(source.offset(8, 0, 0)).toBe(Blocks.AIR).now();
            }));

            test("sand lands before the world settles", game().run(ctx -> {
                BlockAt sand = ctx.place(Blocks.SAND).at(8, 75, 8);
                ctx.settle();
                expect(sand).toBe(Blocks.AIR);
                expect(ctx.block(8, 65, 8)).toBe(Blocks.SAND);
            }));
        });

        describe("mobs and items", () -> {
            test("a mob stands, burns and dies", game().run(ctx -> {
                Entity pig = ctx.spawn(Entities.PIG, pos(8, 65, 12));
                expect(pig).isAlive().isAt(pos(8, 65, 12)).hasHealth(10);
                expect(pig).isOnGround().within(5);
                pig.pos();
                ctx.block(pig.pos().x(), 65, pig.pos().z()).set(Blocks.FLOWING_LAVA);
                expect(pig).isBurning().within(10);
                expect(() -> ctx.entities(Entities.PIG)).toBeEmpty().within(200);
                expect(() -> pig.alive()).toBeFalse();
            }));

            test("the only entity of a kind", game().run(ctx -> {
                ctx.spawn(Entities.COW, pos(4, 65, 4));
                expect(ctx.entity(Entities.COW)).isAlive();
                ctx.spawn(Entities.COW, pos(12, 65, 12));
                expect(ctx.entities(Entities.COW)).toHaveSize(2).toAllMatch(cow -> cow.alive());
                expect(ctx.entities(Entities.CHICKEN)).toBeEmpty();
            }));

            test("lit TNT clears a room", game().run(ctx -> {
                Region room = ctx.region(pos(7, 65, 11), pos(9, 66, 13)).fill(Blocks.DIRT);
                given(room).isAll(Blocks.DIRT);
                BlockAt middle = ctx.block(8, 65, 12).set(Blocks.AIR);
                ctx.spawn(Entities.PRIMED_TNT, middle);
                ctx.tick(80);
                expect(room).contains(Blocks.DIRT);
                ctx.tick();
                expect(room).isAll(Blocks.AIR);
            }));

            test("the player stands, falls and holds", game().run(ctx -> {
                ctx.player().moveTo(8, 65, 8).give(Items.DIAMOND_PICKAXE);
                ctx.tick(2);
                expect(ctx.player()).hasHealth(20).isOnGround().isAt(pos(8, 65, 8)).holds(Items.DIAMOND_PICKAXE);
                ctx.onEachTick(() -> expect(ctx.player()).isAlive());
                expectAtEnd(() -> ctx.player().health()).toBe(13);
                ctx.player().moveTo(8, 75, 8);
                ctx.tick();
                expect(ctx.player()).isOnGround().within(60);
            }));

            test("breaking with the right tool drops the right items", game().run(ctx -> {
                ctx.place(Blocks.STONE).at(8, 65, 12).breakByHand();
                expect(ctx.droppedItems()).toBeEmpty();
                ctx.place(Blocks.STONE).at(8, 65, 12).breakWith(Items.STONE_PICKAXE);
                expect(ctx.droppedItems()).toContainExactly(Blocks.COBBLESTONE)
                        .toAllMatch(stack -> stack.count() == 1);
                ctx.spawnItem(Items.COAL).count(3).at(ctx.block(12, 65, 12));
                expect(ctx.droppedItems()).toContainItem(Items.COAL, 3).extracting(stack -> stack.count())
                        .toContainExactly(1, 3);
            }));

            test("softly names everything that is wrong", game().run(ctx -> {
                String message = message(() -> softly(s -> {
                    s.expect(ctx.player().health()).toBe(19);
                    s.expect(ctx.player()).hasHealth(20);
                    s.expect(ctx.player().inventory()).contains(Items.COAL);
                }));
                expect(message).toStartWith("2 of 3 soft assertions failed")
                        .toContain("inventory has too few b1.7.3:coal");
            }));
        });
    }

    private static String message(Runnable action) {
        try { action.run(); return "nothing failed"; }
        catch (AssertionError | RuntimeException failure) { return failure.getMessage(); }
    }
}
