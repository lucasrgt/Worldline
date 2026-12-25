package furnace;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Furnace;
import org.lazuria.playtest.vanilla.Items;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class FurnaceSpec extends PlaytestSpec {
    @Override protected void define() {
        test("a stick burns for 100 ticks", game().run(ctx -> {
            // Arrange
            BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
            furnace.container()
                .put(Furnace.FUEL, Items.STICK)
                .put(Furnace.INPUT, Blocks.IRON_ORE);

            // Act
            ctx.tickTo(100);

            // Assert
            expect(furnace).toBe(Blocks.LIT_FURNACE);

            // Act
            ctx.tick();

            // Assert
            expect(furnace).toBe(Blocks.FURNACE);
        }));
    }
}
