package ruby;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Items;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class RubyBlockSpec extends PlaytestSpec {
    @Override protected void define() {
        describe("ruby block", () -> {
            test("places a ruby block", game().run(ctx -> {
                // Arrange
                BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);

                // Act
                ctx.tick();

                // Assert
                expect(ruby).toBe(block("examplemod:ruby_block"));
            }));

            test("drops a ruby when broken", game().run(ctx -> {
                // Arrange
                BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);

                // Act
                ruby.breakWith(Items.IRON_PICKAXE);

                // Assert
                expect(ruby).toBe(Blocks.AIR);
                expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"));
            }));

            test("the player picks up a ruby", game().run(ctx -> {
                // Arrange
                ctx.player().moveTo(8, 65, 10);
                ctx.spawnItem(item("examplemod:ruby")).at(8, 65, 10);

                // Act
                ctx.tick(20);

                // Assert
                expect(ctx.player().inventory()).contains(item("examplemod:ruby"));
            }));
        });
    }
}
