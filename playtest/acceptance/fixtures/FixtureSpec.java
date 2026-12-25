package fixtures;

import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Expect.given;
import static org.lazuria.playtest.Playtest.*;
import static org.lazuria.playtest.Rotation.ALL;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.BlockType;
import org.lazuria.playtest.Entity;
import org.lazuria.playtest.Fixture;
import org.lazuria.playtest.ItemType;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.Stack;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Entities;
import org.lazuria.playtest.vanilla.Furnace;
import org.lazuria.playtest.vanilla.Items;
import org.lazuria.playtest.vanilla.Turns;
import worldline.api.BlockFace;

/** The conditions and the structures that a test starts with, alone, turned and shared by a group. */
public final class FixtureSpec extends PlaytestSpec {
    @Override protected void define() {
        environment("night", time(18000).difficulty(2));
        environments();
        fixture("post", empty(1, 2, 1).floor(Blocks.STONE).set(0, 1, 0, Blocks.TORCH.meta(5)));
        structures();
        describe("turned", () -> turned());
        describe("sealed", () -> sealed());
        describe("a group", game().fixture("post").setupTicks(5), () -> {
            beforeEach(ctx -> {
                ctx.place(Blocks.GLASS).at(ctx.rel(2, 0, 0));
                ctx.tick(3);
            });

            test("starts from its fixture and its hook", ctx -> {
                expect(ctx.ticks()).toBe(0);
                expect(ctx.rel(0, 1, 0)).toBe(Blocks.TORCH);
                expect(ctx.rel(2, 0, 0)).toBe(Blocks.GLASS);
                ctx.rel(2, 0, 0).set(Blocks.AIR);
            });

            test("starts again for each test", game().seed(7).run(ctx -> {
                expect(ctx.seed()).toBe(7L);
                expect(ctx.rel(2, 0, 0)).toBe(Blocks.GLASS);
                expect(ctx.runtime().world().time()).toBe(8L);
            }));
        });
        batch("one world", game().fixture("post").setupTicks(5), () -> {
            beforeEach(ctx -> expect(ctx.rel(0, 1, 0)).toBe(Blocks.TORCH));

            test("a pig is let in", ctx -> {
                expect(ctx.ticks()).toBe(0);
                ctx.spawn(Entities.PIG, ctx.rel(0, 0, 5));
                ctx.pulseRedstone(ctx.rel(3, 0, 0), 8);
                ctx.tick(6);
            });

            describe("later", () -> test("it is still there", ctx -> {
                expect(ctx.ticks()).toBe(6);
                expect(ctx.entity(Entities.PIG)).isAlive();
                expect(ctx.rel(3, 0, 0)).toBe(Blocks.AIR).within(2);
            }));

            test("the clock goes on", ctx -> {
                expect(ctx.ticks()).toBe(8);
                expect(ctx.runtime().world().time()).toBe(13L);
            });
        });
        test("a plain test has no game", () -> expect(Blocks.GLASS.legacyId()).toBe(20));
    }

    private static void environments() {
        describe("an environment", () -> {
            test("keeps a zombie through the night", game().environment("night").run(ctx -> {
                Entity zombie = ctx.spawn(Entities.ZOMBIE, pos(8, 65, 20));
                expect(() -> zombie.alive()).toBeTrue().throughout(60);
                expect(ctx.runtime().world().time()).toBe(18060L);
            }));

            test("burns it at noon", game().environment(time(6000).difficulty(2)).run(ctx ->
                    expect(ctx.spawn(Entities.ZOMBIE, pos(8, 65, 20))).isBurning().within(60)));

            test("waters a field with rain", game().environment(rain()).run(ctx -> {
                BlockAt field = ctx.place(Blocks.FARMLAND).at(8, 65, 14);
                for (int count = 0; count < 100 && Blocks.FARMLAND.meta(0).matches(field.state()); count++)
                    ctx.forceRandomTick(field);
                expect(field).toBe(Blocks.FARMLAND.meta(7));
            }));

            test("leaves it dry without", game().run(ctx -> {
                BlockAt field = ctx.place(Blocks.FARMLAND).at(8, 65, 14);
                for (int count = 0; count < 100 && Blocks.FARMLAND.meta(0).matches(field.state()); count++)
                    ctx.forceRandomTick(field);
                expect(field).toBe(Blocks.DIRT);
            }));

            test("comes from a file", game().environment("storm").run(ctx -> {
                expect(ctx.runtime().world().time()).toBe(18000L);
                expect(ctx.runtime().world().peaceful()).toBeFalse();
                expect(ctx.runtime().world().spawnPoint()).toBe(pos(4, 65, 4));
                ctx.tick(5);
                ctx.save().reopen();
                expect(ctx.runtime().world().time()).toBe(18005L);
            }));
        });
    }

    private static void structures() {
        describe("a fixture", () -> {
            test("lets sand fall onto its floor", game().fixture(empty(3, 4, 3).floor(Blocks.STONE)).run(ctx -> {
                BlockAt sand = ctx.place(Blocks.SAND).at(ctx.rel(1, 3, 1));
                ctx.tick(20);
                expect(sand.offset(0, -2, 0)).toBe(Blocks.SAND);
            }));

            test("fills its furnace", game().fixture(empty(3, 2, 3).set(1, 0, 1, Blocks.FURNACE)
                    .contents(1, 0, 1, c -> c.put(Furnace.FUEL, Items.COAL).put(Furnace.INPUT, Blocks.IRON_ORE)))
                    .setupTicks(1).run(ctx -> {
                        expect(ctx.rel(1, 0, 1)).toBe(Blocks.LIT_FURNACE);
                        ctx.tick(199);
                        expect(ctx.rel(1, 0, 1).container().get(Furnace.OUTPUT)).toBe(Items.IRON_INGOT);
                    }));

            test("lets its water run and its sand fall", game().fixture(empty(5, 3, 1)
                    .set(0, 0, 0, Blocks.WATER).set(4, 2, 0, Blocks.SAND)).run(ctx -> {
                        given(ctx.rel(4, 2, 0)).is(Blocks.SAND);
                        ctx.settle();
                        expect(ctx.rel(3, 0, 0)).toBe(Blocks.WATER.meta(3));
                        expect(ctx.rel(4, 0, 0)).toBe(Blocks.SAND);
                    }));

            test("comes from a file with its data", game().fixture("workshop").run(ctx -> {
                expect(ctx.rel(0, 1, 0).container().get(0)).toBe(Stack.of(Items.COAL, 16));
                expect(ctx.rel(0, 1, 0).container().get(26)).toBe(Stack.of(Blocks.WOOL.damage(14), 2));
                expect(ctx.rel(1, 1, 1)).toBe(Blocks.TORCH);
                expect(ctx.rel(3, 0, 0).tileEntity().nbt("EntityId")).toBe("Skeleton");
                expect(ctx.rel(4, 0, 1).tileEntity().nbt("Text1")).toBe("say \"hi\"");
                expect(ctx.rel(4, 0, 2)).toBe(Blocks.WOOL.meta(14));
                ctx.tick(64);
                expect(ctx.rel(2, 0, 0).container().get(Furnace.OUTPUT)).toBeNull();
                ctx.tick();
                expect(ctx.rel(2, 0, 0).container().get(Furnace.OUTPUT)).toBe(Items.IRON_INGOT);
            }));

            test("names its positions in a failure", game().fixture("post").rotations(ALL).run(ctx ->
                    expect(message(() -> expect(ctx.rel(0, 1, 0)).toBe(Blocks.STONE).now()))
                            .toStartWith("block at rel(0, 1, 0) is not b1.7.3:stone at tick 0")));
        });
    }

    private static void turned() {
        Fixture line = empty(7, 3, 2).floor(Blocks.STONE)
                .set(1, 1, 1, Blocks.STONE).set(1, 1, 0, Blocks.LEVER.meta(4))
                .set(2, 1, 1, Blocks.REDSTONE_WIRE).set(3, 1, 1, Blocks.REPEATER_OFF.meta(1))
                .set(4, 1, 1, Blocks.PISTON.meta(5)).set(5, 1, 1, Blocks.GLASS);
        test("a repeater drives a piston", game().fixture(line).rotations(ALL).run(ctx -> {
            ctx.toggleLever(ctx.rel(1, 1, 0));
            expect(ctx.rel(6, 1, 1)).toBe(Blocks.GLASS).within(20);
            ctx.toggleLever(ctx.rel(1, 1, 0));
            expect(ctx.rel(5, 1, 1)).toBe(Blocks.AIR).within(20);
        }));

        Fixture tower = empty(5, 3, 5).set(2, 0, 2, Blocks.STONE).set(2, 1, 2, Blocks.STONE)
                .set(2, 2, 2, Blocks.STONE)
                .set(3, 0, 2, Blocks.TORCH.meta(1)).set(1, 0, 2, Blocks.STONE_BUTTON.meta(2))
                .set(2, 0, 3, Blocks.LEVER.meta(3)).set(2, 0, 1, Blocks.REDSTONE_TORCH_ON.meta(4))
                .set(3, 1, 2, Blocks.LADDER.meta(5)).set(1, 1, 2, Blocks.WALL_SIGN.meta(4))
                .set(2, 1, 3, Blocks.LADDER.meta(3)).set(2, 1, 1, Blocks.WALL_SIGN.meta(2))
                .set(3, 2, 2, Blocks.TRAPDOOR.meta(3)).set(1, 2, 2, Blocks.TRAPDOOR.meta(2))
                .set(2, 2, 3, Blocks.TRAPDOOR.meta(1)).set(2, 2, 1, Blocks.TRAPDOOR.meta(0));
        test("what hangs on a wall still hangs", game().fixture(tower).rotations(ALL).run(ctx -> {
            ctx.settle();
            expect(ctx.droppedItems()).toBeEmpty();
            ctx.rel(2, 0, 2).set(Blocks.AIR);
            ctx.rel(2, 1, 2).set(Blocks.AIR);
            ctx.rel(2, 2, 2).set(Blocks.AIR);
            expect(ctx.region(ctx.rel(0, 0, 0), ctx.rel(4, 2, 4))).isAll(Blocks.AIR);
        }));

        Fixture track = empty(4, 2, 3).floor(Blocks.STONE).set(3, 1, 1, Blocks.STONE)
                .set(2, 1, 1, Blocks.RAIL.meta(2)).set(0, 1, 0, Blocks.BED.meta(3)).set(1, 1, 0, Blocks.BED.meta(11));
        test("a slope keeps its rail and a bed its other half", game().fixture(track).rotations(ALL).run(ctx -> {
            ctx.rel(2, 1, 0).set(Blocks.STONE).set(Blocks.AIR);
            ctx.rel(2, 1, 2).set(Blocks.STONE).set(Blocks.AIR);
            expect(ctx.rel(2, 1, 1)).toBe(Blocks.RAIL);
            expect(ctx.rel(0, 1, 0)).toBe(Blocks.BED);
            ctx.rel(3, 1, 1).set(Blocks.AIR);
            expect(ctx.rel(2, 1, 1)).toBe(Blocks.AIR);
        }));

        each(java.util.Arrays.<ItemType>asList(Blocks.WOOD_STAIRS, Blocks.PUMPKIN, Blocks.PISTON, Blocks.FURNACE,
                Blocks.DISPENSER, Items.SIGN, Items.REPEATER, Items.WOODEN_DOOR, Items.BED))
                .test("%s turns as the game places it", (ctx, item) -> {
                    int[][] sides = {{8, 6}, {10, 8}, {8, 10}, {6, 8}}; // north, east, south and west of the block
                    BlockAt ground = ctx.block(8, 64, 8);
                    BlockType[] placed = new BlockType[sides.length];
                    for (int side = 0; side < sides.length; side++) {
                        ctx.player().moveTo(sides[side][0], 65, sides[side][1]);
                        ctx.useBlock(ground, item, BlockFace.UP);
                        int id = ground.above().state().legacyId();
                        placed[side] = Blocks.byId(id).meta(ground.above().state().metadata());
                        given(ground.above()).is(placed[side]);
                        expect(placed[side].legacyId()).toBeGreaterThan(0);
                        ground.above(2).set(Blocks.AIR);
                        ground.above().set(Blocks.AIR);
                    }
                    for (int side = 0; side < sides.length; side++)
                        expect(Turns.metadata(placed[side].legacyId(), placed[side].metadata(), 1))
                                .toBe(placed[(side + 1) % sides.length].metadata());
                });
    }

    private static void sealed() {
        test("holds water inside walls", game().fixture(empty(5, 2, 5).floor(Blocks.STONE).walls(Blocks.GLASS)
                .set(2, 1, 2, Blocks.WATER)).sealed().rotations(ALL).run(ctx -> {
                    ctx.settle();
                    expect(ctx.rel(1, 1, 1)).toBe(Blocks.WATER);
                    expect(ctx.block(20, 64, 20)).toBe(Blocks.AIR);
                    expect(ctx.player()).isOnGround();
                }));

        test("fails when something gets out", game().fixture(empty(2, 1, 1).set(0, 0, 0, Blocks.WATER)).sealed()
                .run(ctx -> expect(message(() -> ctx.tick(60))).toStartWith("write outside the sealed area: ")));
    }

    private static String message(Runnable action) {
        try { action.run(); return "nothing failed"; }
        catch (AssertionError | RuntimeException failure) { return failure.getMessage(); }
    }
}
