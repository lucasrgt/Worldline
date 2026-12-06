package foreignui.testing;

import java.util.List;

/** Test-only foreign UI host; the bridge binds it by method name, like Butter's HostUi. */
public interface HostUi {
    String screen();
    List<HostUiNode> nodes();
    void click(String name);
    void type(char value);
    void backspace();
    void setValue(String name, int value);
    void rightClick(String name);
}
