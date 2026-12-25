package stateful;

import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Expect.given;
import static org.lazuria.playtest.Playtest.game;
import static org.lazuria.playtest.Playtest.stateful;
import static org.lazuria.playtest.Playtest.test;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.Container;
import org.lazuria.playtest.Model;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Chest;
import org.lazuria.playtest.vanilla.Items;

/** Sequences of what a player does with a furnace, and the moves they are made of. */
public final class StatefulSpec extends PlaytestSpec {
    @Override protected void define() {
        stateful("a furnace never loses items", Model.of(FurnaceModel::new)).actions(30);

        test("items move as far as they fit", game().run(ctx -> {
            Container chest = ctx.place(Blocks.CHEST).at(8, 65, 11).container();
            ctx.player().give(Items.COAL, 100).give(Items.EGG, 20);
            given(ctx.countEverywhere(Items.COAL) == 100).toBeTrue();

            expect(ctx.player().moveItems(chest, Chest.slot(0), Items.COAL, 70)).toBe(64);
            expect(ctx.player().moveItems(chest, Chest.slot(0), Items.COAL, 1)).toBe(0);
            expect(ctx.player().moveItems(chest, Chest.slot(0), Items.EGG, 1)).toBe(0);
            expect(ctx.player().moveItems(chest, Chest.slot(1), Items.EGG, 20)).toBe(16);
            expect(ctx.player().moveItems(chest, Chest.slot(2), Items.STICK, 1)).toBe(0);
            expect(ctx.player().inventory()).contains(Items.COAL, 36);
            expect(ctx.countEverywhere(Items.COAL)).toBe(100);
        }));

        test("a full inventory leaves the rest", game().run(ctx -> {
            Container chest = ctx.place(Blocks.CHEST).at(8, 65, 11).container();
            chest.put(0, Items.COAL, 40);
            for (int slot = 0; slot < 35; slot++) ctx.player().inventory().put(slot, Blocks.STONE, 64);
            ctx.player().inventory().put(35, Items.COAL, 50);

            expect(ctx.player().takeAll(chest, Chest.slot(0))).toBe(14);
            expect(chest.get(0).count()).toBe(26);
            expect(ctx.player().inventory().get(35).count()).toBe(64);
            expect(ctx.player().takeAll(chest, Chest.slot(1))).toBe(0);
        }));

        test("items on the ground still count", game().run(ctx -> {
            BlockAt chest = ctx.place(Blocks.CHEST).at(8, 65, 14);
            chest.container().put(0, Items.COAL, 40);
            chest.breakByHand();
            ctx.tick(5);

            expect(ctx.player().inventory()).doesNotContain(Items.COAL);
            expect(ctx.countEverywhere(Items.COAL)).toBe(40);
        }));
    }
}
