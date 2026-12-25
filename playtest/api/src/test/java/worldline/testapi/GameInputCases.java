package worldline.testapi;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.lazuria.playtest.GameBody;
import org.lazuria.playtest.ItemType;
import org.lazuria.playtest.Key;
import org.lazuria.playtest.MouseButton;
import org.lazuria.playtest.TestContext;
import org.lazuria.playtest.TestHook;
import org.lazuria.playtest.WorldlineAssertionError;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Items;
import worldline.api.AutomatedMinecraftRuntime;
import worldline.api.GameInput;
import worldline.api.GameUi;
import worldline.api.GameUiNode;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.block;
import static org.lazuria.playtest.Playtest.game;
import static org.lazuria.playtest.Playtest.item;

/** Keyboard and mouse calls against a recorder, and the vanilla block and item names. */
final class GameInputCases {
    private GameInputCases() {}

    static void run() throws Exception {
        keyboardAndMouse();
        screens();
        names();
        numbers();
    }

    private static void keyboardAndMouse() throws Exception {
        List<String> log = new Client("").play(ctx -> {
            ctx.input().holdKey(Key.W, 2).pressKey(Key.DIGIT_5);
            ctx.input().click(MouseButton.RIGHT).moveCursor(4, 5).scroll(-1);
        });
        require(log.equals(Arrays.asList("+17w", "tick", "tick", "-17", "+65", "-6", "tick",
                "mouse+1", "mouse-1", "tick", "cursor 4 5", "scroll -1")), log.toString());
        fails(ctx -> ctx.input().holdKey(Key.W, 0), "ticks must be at least 1");
        fails(ctx -> ctx.input().typeChars("a"), "no screen is open to type into");
    }

    private static void screens() throws Exception {
        List<String> log = new Client("pause").play(ctx -> {
            ctx.input().awaitScreen("pause", 0).typeChars("A\n").clickButton("Resume");
        });
        require(log.equals(Arrays.asList("+30A", "-30", "+28\r", "-28", "click Resume")), log.toString());
        fails(ctx -> ctx.input().awaitScreen("chest", 2), "screen did not open within 2 ticks");
        fails(ctx -> ctx.input().clickButton("Quit"), "no button \"Quit\" on no screen");
        try {
            new Client("pause").play(ctx -> ctx.input().clickButton("Quit"));
            throw new AssertionError("a missing button was clicked");
        } catch (WorldlineAssertionError failure) {
            require("\"Resume\", \"Stats\"".equals(failure.received()), String.valueOf(failure.received()));
        }
        try {
            new Client("pause").play(ctx -> ctx.input().clickButton("Stats"));
            throw new AssertionError("a disabled button was clicked");
        } catch (WorldlineAssertionError failure) {
            require("button \"Stats\" is disabled".equals(failure.getMessage()), failure.getMessage());
        }
    }

    /** The constants follow the block census; an item is a block or one of the 106 others. */
    private static void names() throws IOException {
        List<String> rows = Files.readAllLines(Paths.get("census/functional/b1.7.3/subjects.tsv"));
        require(rows.size() == Blocks.values().length, "one constant for each block, and air for the header");
        for (String row : rows.subList(1, rows.size())) {
            String[] column = row.split("\t");
            String name = column[2].replace("still-", "").replace('-', '_').toUpperCase(Locale.ROOT);
            require(Blocks.valueOf(name).legacyId() == Integer.parseInt(column[1]), row);
            require(Blocks.byId(Integer.parseInt(column[1])) == Blocks.valueOf(name), row);
        }
        List<String> census = Files.readAllLines(Paths.get("census/functional/items/attributes.tsv"));
        int others = 0;
        for (String row : census.subList(1, census.size())) {
            int id = Integer.parseInt(row.split("\t")[1]);
            if (id < 256) continue;
            others++;
            require(Items.byId(id) != null, row);
        }
        require(others == Items.values().length, "one constant for each item of the census");
        require(block("b1.7.3:cobblestone").legacyId() == 4 && item("b1.7.3:bucket").legacyId() == 325, "keys");
        ItemType red = Items.DYE.damage(1);
        require(red.equals(Items.DYE.damage(1)) && !red.equals(Items.DYE), "item variants");
        require(red.toString().equals("b1.7.3:dye [351:1]"), red.toString());
    }

    private static void numbers() {
        expect(1.05).toBeCloseTo(1, 0.1);
        expect(3).toBe(3);
        try {
            expect(2.0).toBeCloseTo(1, 0.5);
            throw new AssertionError("a distant number passed");
        } catch (WorldlineAssertionError failure) {
            require("2.0 (off by 1.0)".equals(failure.received()), String.valueOf(failure.received()));
        }
    }

    private static void fails(GameBody body, String message) throws Exception {
        try {
            new Client("").play(body);
        } catch (RuntimeException | WorldlineAssertionError failure) {
            require(message.equals(failure.getMessage()), failure.getMessage());
            return;
        }
        throw new AssertionError("expected: " + message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    /** Records what reaches the client; the open screen has two buttons, one of them disabled. */
    private static final class Client implements GameInput, GameUi, TestContext {
        private final List<String> log = new ArrayList<>();
        private final String screen;

        Client(String screen) { this.screen = screen; }

        List<String> play(GameBody body) throws Exception { game().run(body).run(this); return log; }

        @Override public void key(int code, char character, boolean pressed) {
            log.add((pressed ? "+" : "-") + code + (character == 0 ? "" : String.valueOf(character)));
        }
        @Override public void mouse(int button, boolean pressed) { log.add("mouse" + (pressed ? "+" : "-") + button); }
        @Override public void cursor(int x, int y) { log.add("cursor " + x + " " + y); }
        @Override public void scroll(int notches) { log.add("scroll " + notches); }

        @Override public String screen() { return screen; }
        @Override public List<GameUiNode> nodes() {
            return screen.isEmpty() ? Collections.<GameUiNode>emptyList() : Arrays.asList(
                    new GameUiNode(GameUiNode.BUTTON, "Resume", 0, -1, 0), new GameUiNode(GameUiNode.BUTTON, "Stats",
                            1, -1, 0, Collections.singletonMap("enabled", "false")));
        }
        @Override public void click(GameUiNode node) { log.add("click " + node.label()); }
        @Override public GameUiNode node(String role, String name) { throw new UnsupportedOperationException(); }
        @Override public GameUiNode slot(int index) { throw new UnsupportedOperationException(); }
        @Override public void openInventory() {}
        @Override public void close() {}

        @Override public GameUi ui() { return this; }
        @Override public void tick() { log.add("tick"); }
        @Override public AutomatedMinecraftRuntime runtime() {
            return (AutomatedMinecraftRuntime) java.lang.reflect.Proxy.newProxyInstance(
                    AutomatedMinecraftRuntime.class.getClassLoader(), new Class<?>[] {AutomatedMinecraftRuntime.class},
                    (proxy, method, arguments) -> {
                        if (method.getName().equals("input")) return this;
                        throw new UnsupportedOperationException(method.getName());
                    });
        }
        @Override public java.nio.file.Path artifactDirectory() { return null; }
        @Override public long seed() { return 0; }
        @Override public int attempt() { return 1; }
        @Override public void attach(String name, byte[] bytes) {}
        @Override public void skip(String reason) {}
        @Override public void step(String name, TestAction action) {}
        @Override public void onFinished(TestHook hook) {}
        @Override public void onFailed(TestHook hook) {}
    }
}
