package input;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.Key;
import org.lazuria.playtest.MouseButton;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.Screens;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Items;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class InputSpec extends PlaytestSpec {
    @Override protected void define() {
        describe("keyboard", () -> {
            test("holding W walks forward", game().run(ctx -> {
                ctx.player().moveTo(8, 65, 8).look(0, 0);
                ctx.tick();
                double start = ctx.player().position().z();

                ctx.input().holdKey(Key.W, 20);

                expect(ctx.player().position().z() - start).toBeCloseTo(4.0, 0.3);
                expect(ctx.player().position().x()).toBe(8.5);
            }));

            test("number keys and the wheel select a hotbar slot", game().run(ctx -> {
                ctx.input().pressKey(Key.DIGIT_5);
                expect(ctx.player().selectedSlot()).toBe(4);

                ctx.input().scroll(-1);
                ctx.tick();
                expect(ctx.player().selectedSlot()).toBe(5);
            }));

            test("E opens the inventory and Escape closes it", game().run(ctx -> {
                ctx.input().pressKey(Key.E).awaitScreen(Screens.INVENTORY, 0);
                ctx.input().pressKey(Key.ESCAPE);
                expect(ctx.input().screen()).toBe("");
            }));
        });

        describe("mouse", () -> {
            test("holding the left button digs dirt by hand", game().run(ctx -> {
                BlockAt dirt = ctx.place(Blocks.DIRT).at(8, 66, 10);
                ctx.player().moveTo(8, 65, 8).lookAt(dirt);
                ctx.tick();

                ctx.input().holdMouse(MouseButton.LEFT, 15);
                expect(dirt).toBe(Blocks.DIRT);

                ctx.input().holdMouse(MouseButton.LEFT, 1);
                expect(dirt).toBe(Blocks.AIR);
                expect(ctx.droppedItems()).toContainItem(Blocks.DIRT);
            }));

            test("the right button places the held block", game().run(ctx -> {
                ctx.player().moveTo(8, 65, 8).give(Blocks.COBBLESTONE, 2).lookAt(8, 64, 10);
                ctx.tick();

                ctx.input().click(MouseButton.RIGHT);

                expect(ctx.block(8, 65, 10)).toBe(Blocks.COBBLESTONE);
                expect(ctx.player().heldItem().count()).toBe(1);
            }));

            test("the right button opens a chest", game().run(ctx -> {
                BlockAt chest = ctx.place(Blocks.CHEST).at(8, 65, 10);
                ctx.player().moveTo(8, 65, 8).lookAt(chest);
                ctx.tick();

                ctx.input().click(MouseButton.RIGHT).awaitScreen(Screens.CHEST, 1);
            }));
        });

        test("a sign takes what the keyboard types", game().run(ctx -> {
            ctx.player().moveTo(8, 65, 8).give(Items.SIGN).lookAt(8, 64, 10);
            ctx.tick();
            ctx.input().click(MouseButton.RIGHT).awaitScreen(Screens.SIGN, 1);

            ctx.input().typeChars("hello").clickButton("Done");
            ctx.tick();

            expect(ctx.input().screen()).toBe("");
            expect(ctx.block(8, 65, 10)).toBe(Blocks.STANDING_SIGN);
        }));

        test("clicks a button by its label", game().run(ctx -> {
            ctx.input().pressKey(Key.ESCAPE).awaitScreen(Screens.PAUSE, 0);

            ctx.input().clickButton("Back to game");
            ctx.tick();

            expect(ctx.input().screen()).toBe("");
        }));
    }
}
