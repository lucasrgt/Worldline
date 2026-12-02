package worldline.b173;

import java.util.Arrays;
import java.util.List;
import foreignui.testing.HostUi;
import foreignui.testing.HostUiNode;
import worldline.api.GameUi;
import worldline.api.GameUiCapability;
import worldline.api.GameUiContract;
import worldline.api.GameUiNode;
import worldline.api.GameUiKey;

/**
 * Host-only acceptance of the foreign UI reflection bridge. With no argument it proves the
 * default host list (Butter) and that an unlisted host is not bound; with {@code registered}
 * the test host is listed in {@code worldline.ui.hosts} and the whole contract runs.
 */
public final class B173ForeignUiContract {
    private B173ForeignUiContract() {}

    public static void main(String[] arguments) {
        Screen screen = new Screen();
        if (arguments.length == 0) {
            require(B173ForeignUiHosts.names().equals(Arrays.asList(B173ForeignUiHosts.DEFAULT)),
                    "default foreign UI hosts drifted: " + B173ForeignUiHosts.names());
            require(B173ForeignUi.bind(screen) == null, "unlisted foreign UI host was bound");
            System.out.println("B173ForeignUiContract default hosts passed");
            return;
        }
        require(Arrays.asList("registered").equals(Arrays.asList(arguments)), "usage: [registered]");
        GameUi ui = B173ForeignUi.bind(screen);
        require(ui != null, "registered foreign UI host was not bound");
        GameUiContract.validate(ui);
        require(ui.supports(GameUiCapability.TEXT_INPUT)
                && ui.supports(GameUiCapability.FOCUS)
                && ui.supports(GameUiCapability.SECONDARY_CLICK)
                && ui.supports(GameUiCapability.VALUE_INPUT), "extended capabilities missing");
        ui.getByLabel("Search").focus().type("ore").rightClick().setValue(7);
        require("search".equals(screen.focused) && "ore".equals(screen.typed)
                && "search".equals(screen.secondary) && screen.value == 7, "extended actions drifted");
        require(ui.getByRole(GameUiNode.TEXT_FIELD).shouldBeFocused().single().enabled(),
                "node attributes drifted");
        require("Provider description".equals(ui.getByLabel("Search").single().attributes().get("description"))
                && "observed".equals(ui.getByLabel("Search").single().attributes().get("text")),
                "provider attributes lost");
        require(ui.supports(GameUiCapability.KEYBOARD), "optional keyboard capability missing");
        ui.press(GameUiKey.REVERSE_TAB); require("SHIFT_TAB".equals(screen.key), "reverse tab translation");
        System.out.println("B173ForeignUiContract passed");
    }

    private static final class Screen implements HostUi {
        String focused, typed = "", secondary, key; int value;
        @Override public String screen() { return "foreign"; }
        @Override public List<HostUiNode> nodes() {
            return Arrays.asList(new HostUiNode("screen", "foreign", "", -1, -1, 0, true, false),
                    new HostUiNode("textbox", "search", "Search", -1, -1, 0, true,
                            "search".equals(focused)));
        }
        public void press(String input) { key = input; }
        @Override public void click(String name) { focused = name; }
        @Override public void type(char item) { typed += item; }
        @Override public void backspace() {
            if (!typed.isEmpty()) typed = typed.substring(0, typed.length() - 1);
        }
        @Override public void setValue(String name, int item) { focused = name; value = item; }
        @Override public void rightClick(String name) { secondary = name; }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
