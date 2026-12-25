package worldline.b173;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.src.GuiButton;
import net.minecraft.src.GuiChat;
import net.minecraft.src.GuiChest;
import net.minecraft.src.GuiCrafting;
import net.minecraft.src.GuiDispenser;
import net.minecraft.src.GuiEditSign;
import net.minecraft.src.GuiFurnace;
import net.minecraft.src.GuiGameOver;
import net.minecraft.src.GuiIngameMenu;
import net.minecraft.src.GuiInventory;
import net.minecraft.src.GuiOptions;
import net.minecraft.src.GuiScreen;
import worldline.api.GameUiBounds;
import worldline.api.GameUiNode;

/** Names and buttons of the screens without a semantic tree of their own. */
final class B173Screens {
    private B173Screens() {}

    static String name(GuiScreen screen) {
        if (screen instanceof GuiInventory) return GameUiNode.INVENTORY;
        if (screen instanceof GuiCrafting) return GameUiNode.WORKBENCH;
        if (screen instanceof GuiChest) return "chest";
        if (screen instanceof GuiFurnace) return "furnace";
        if (screen instanceof GuiDispenser) return "dispenser";
        if (screen instanceof GuiEditSign) return "sign";
        if (screen instanceof GuiChat) return "chat";
        if (screen instanceof GuiIngameMenu) return "pause";
        if (screen instanceof GuiGameOver) return "game_over";
        if (screen instanceof GuiOptions) return "options";
        return screen.getClass().getSimpleName();
    }

    static List<GameUiNode> buttons(GuiScreen screen) {
        List<GameUiNode> nodes = new ArrayList<GameUiNode>();
        List<?> controls = controls(screen);
        for (int index = 0; index < controls.size(); index++) {
            GuiButton button = (GuiButton) controls.get(index);
            Map<String, String> attributes = new LinkedHashMap<String, String>();
            attributes.put("id", "button-" + button.id);
            attributes.put("enabled", Boolean.toString(button.enabled));
            attributes.put("visible", Boolean.toString(button.enabled2));
            boolean blank = button.displayString == null || button.displayString.isEmpty();
            nodes.add(new GameUiNode(GameUiNode.BUTTON, blank ? "button-" + button.id : button.displayString,
                    index, -1, 0, attributes));
        }
        return nodes;
    }

    static GameUiBounds bounds(GuiScreen screen, GameUiNode node) {
        List<?> controls = controls(screen);
        if (node.index() < 0 || node.index() >= controls.size())
            throw new IllegalArgumentException("button index out of range: " + node.index());
        GuiButton button = (GuiButton) controls.get(node.index());
        return new GameUiBounds(button.xPosition, button.yPosition,
                B173Reflect.getInt(GuiButton.class, "@f:net/minecraft/src/GuiButton:width", button),
                B173Reflect.getInt(GuiButton.class, "@f:net/minecraft/src/GuiButton:height", button));
    }

    private static List<?> controls(GuiScreen screen) {
        return (List<?>) B173Reflect.get(GuiScreen.class, "@f:net/minecraft/src/GuiScreen:controlList", screen);
    }
}
