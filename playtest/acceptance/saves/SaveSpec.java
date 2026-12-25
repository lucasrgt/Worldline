package saves;

import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

import java.util.ArrayList;
import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.Player;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Furnace;
import org.lazuria.playtest.vanilla.Items;
import worldline.api.GamePosition;

/** What a world keeps when it is saved and opened again, and what its block entities save. */
public final class SaveSpec extends PlaytestSpec {
    @Override protected void define() {
        describe("a world opened again", () -> {
            test("keeps blocks, metadata and the chest", game().run(ctx -> {
                // Arrange
                BlockAt chest = ctx.place(Blocks.CHEST).at(8, 65, 10);
                chest.container().put(4, Items.COAL, 3);
                BlockAt glass = ctx.place(Blocks.GLASS).at(40, 70, 8);

                // Act
                ctx.save().reopen();

                // Assert
                expect(chest.container().get(4).count()).toBe(3);
                expect(glass).toBe(Blocks.GLASS);
            }));

            test("goes on where it stopped", game().run(ctx -> {
                // Arrange
                BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 10);
                BlockAt untouched = ctx.place(Blocks.CHEST).at(12, 65, 10);
                furnace.container().put(Furnace.FUEL, Items.COAL).put(Furnace.INPUT, Blocks.COBBLESTONE);
                ctx.tick(50);
                long time = ctx.runtime().world().time();
                Object before = furnace.tileEntity().nbt();

                // Act
                ctx.save().reopen();

                // Assert
                expect(ctx.ticks()).toBe(50);
                expect(ctx.runtime().world().time()).toBe(time);
                expect((Object) furnace.tileEntity().nbt()).toBe(before);
                expect(untouched.tileEntity().nbt("Items")).toBe(new ArrayList<>());
                ctx.tickTo(199);
                expect(furnace.container().get(Furnace.OUTPUT)).toBeNull();
                ctx.tickTo(200);
                expect(furnace.container().get(Furnace.OUTPUT)).notToBeNull();
            }));

            test("a furnace takes as long as that when nobody leaves", game().run(ctx -> {
                BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 10);
                furnace.container().put(Furnace.FUEL, Items.COAL).put(Furnace.INPUT, Blocks.COBBLESTONE);
                ctx.tickTo(199);
                expect(furnace.container().get(Furnace.OUTPUT)).toBeNull();
                ctx.tickTo(200);
                expect(furnace.container().get(Furnace.OUTPUT)).notToBeNull();
            }));

            test("keeps the player and the animals", game().run(ctx -> {
                // Arrange
                Player player = ctx.player().give(Items.COAL, 7).moveTo(11, 65, 9);
                ctx.runtime().world().spawn("minecraft:cow", new GamePosition(4.5D, 65.0D, 4.5D));
                ctx.tick(5);
                GamePosition position = player.position();
                int entities = ctx.runtime().world().entities().size();

                // Act
                ctx.save().reopen();

                // Assert
                expect(player.position()).toBe(position);
                expect(player.inventory()).contains(Items.COAL);
                expect(ctx.runtime().world().entities()).toHaveSize(entities);
                ctx.tick(5);
            }));

            test("keeps what was saved before a second change", game().run(ctx -> {
                // Arrange
                BlockAt block = ctx.place(Blocks.GLASS).at(8, 65, 10);
                ctx.save();
                block.set(Blocks.STONE);

                // Act
                ctx.save().reopen();
                ctx.save().reopen();

                // Assert
                expect(block).toBe(Blocks.STONE);
            }));
        });

        test("a chest saves its stacks as numbers and names", game().run(ctx -> {
            // Arrange
            BlockAt chest = ctx.place(Blocks.CHEST).at(8, 65, 10);

            // Act
            chest.container().put(2, Items.COAL, 5);

            // Assert
            expect(chest.tileEntity().nbt("id")).toBe("Chest");
            expect(chest.tileEntity().nbt("Items.0.Slot")).toBe(2);
            expect(chest.tileEntity().nbt("Items.0.Count")).toBe(5);
            expect(chest.tileEntity().nbt("Items.1")).toBeNull();
        }));
    }
}
