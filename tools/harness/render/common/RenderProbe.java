import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.lwjgl.input.Mouse;

/**
 * Name-independent scene probe: drives the open {@code GuiScreen} through its own input methods
 * ({@code mouseClicked}, {@code mouseMovedOrUp}, {@code keyTyped}, the {@code GuiSlot} mouse
 * poll) and writes the screen's widgets and fields after every action. Both twins run the same
 * code; {@link RenderNames} supplies the official names.
 */
public final class RenderProbe {
  static final String SCREEN = "net/minecraft/src/GuiScreen";
  static final String BUTTON = "net/minecraft/src/GuiButton";
  static final String FIELD = "net/minecraft/src/GuiTextField";
  static final String MC = "net/minecraft/client/Minecraft";

  final RenderNames names;
  final Object mc;
  final java.nio.file.Path runDir;
  final List<String> lines = new ArrayList<>();
  private List<String> previous = java.util.Collections.emptyList();
  final RenderProbeFiles files;
  final RenderProbeState state;
  final RenderProbeSlots slots;
  final RenderProbeExtras extras;
  final RenderProbeMedia media;

  RenderProbe(RenderNames names, Object mc, java.nio.file.Path runDir) {
    this.names = names;
    this.mc = mc;
    this.runDir = runDir;
    this.files = new RenderProbeFiles(this);
    this.state = new RenderProbeState(this);
    this.slots = new RenderProbeSlots(this);
    this.extras = new RenderProbeExtras(this);
    this.media = new RenderProbeMedia(this);
  }

  /** Applies one {@code probe} directive line and records it before its output. */
  void applyLine(String line) throws Exception {
    String[] op = line.trim().split("\\s+");
    lines.add("probe " + line.trim());
    apply(op, line.trim().substring(op[0].length()).trim());
  }

  /** Applies one {@code probe} op; {@code tail} is the op line after its name. */
  void apply(String[] op, String tail) throws Exception {
    switch (op[0]) {
      case "widgets": dump(); break;
      case "click": click(Integer.parseInt(op[1])); break;
      case "press": press(Integer.parseInt(op[1]), Integer.parseInt(op[2]), "press"); break;
      case "slider": slider(Integer.parseInt(op[1]), Float.parseFloat(op[2])); break;
      case "type": type(tail); break;
      case "key": key(Integer.parseInt(op[1]), op.length > 2 ? Integer.parseInt(op[2]) : 0); break;
      case "slot-press": slotPress(Integer.parseInt(op[1]), Integer.parseInt(op[2])); break;
      case "update": update(Integer.parseInt(op[1])); break;
      case "slot": slot(Integer.parseInt(op[1]), Integer.parseInt(op[2])); break;
      case "threads": threads(); break;
      default:
        if (!files.apply(op) && !state.apply(op) && !extras.apply(op, tail) && !media.apply(op)) {
          throw new IllegalArgumentException("unknown probe op: " + op[0]);
        }
        break;
    }
  }

  Object screen() {
    return names.get(mc, MC, "currentScreen");
  }

  String screenName() {
    Object screen = screen();
    return screen == null ? "-" : names.simpleName(screen.getClass());
  }

  private void click(int id) throws Exception {
    Object button = button(id);
    if (button == null) {
      lines.add("gui click " + id + " missing on " + screenName());
      return;
    }
    int x = intOf(button, "xPosition") + intOf(button, "width") / 2;
    int y = intOf(button, "yPosition") + intOf(button, "height") / 2;
    press(x, y, "click " + id);
  }

  private void press(int x, int y, String label) throws Exception {
    press(x, y, 0, label);
  }

  private void slot(int index, int button) throws Exception {
    Object screen = requireScreen();
    if (!slots.isContainer(screen)) {
      throw new IllegalStateException("probe slot on " + screenName());
    }
    int[] at = slots.centre(screen, index);
    press(at[0], at[1], button, "slot " + index + " button=" + button);
  }

  /** Runs the threads the last actions started ({@link RenderDeferred}). */
  private void threads() throws Exception {
    String from = screenName();
    RenderDeferred.drain();
    lines.add("gui threads from=" + from + " to=" + screenName());
    dump();
  }

  void press(int x, int y, int button, String label) throws Exception {
    Object screen = requireScreen();
    String from = screenName();
    names.call(screen, SCREEN, "mouseClicked", "(III)V", x, y, button);
    Object after = screen();
    if (after != null) { // GuiScreen.handleMouseInput sends the release to the screen now open
      names.call(after, SCREEN, "mouseMovedOrUp", "(III)V", x, y, button);
    }
    lines.add("gui " + label + " at=" + x + "," + y + " from=" + from + " to=" + screenName());
    dump();
  }

  private void slider(int id, float fraction) throws Exception {
    Object button = button(id);
    if (button == null) {
      lines.add("gui slider " + id + " missing on " + screenName());
      return;
    }
    int width = intOf(button, "width");
    int x = intOf(button, "xPosition") + 4 + Math.round(fraction * (width - 8));
    int y = intOf(button, "yPosition") + intOf(button, "height") / 2;
    press(x, y, "slider " + id);
  }

  /** Types {@code text} one character at a time; {@code \\s} stands for a space. */
  private void type(String raw) throws Exception {
    String text = raw.replace("\\s", " ");
    Object screen = requireScreen();
    for (char c : text.toCharArray()) {
      names.call(screen, SCREEN, "keyTyped", "(CI)V", c, 0);
    }
    lines.add("gui type \"" + text + "\" on=" + names.simpleName(screen.getClass())
        + " to=" + screenName());
    dump();
  }

  private void key(int code, int character) throws Exception {
    Object screen = requireScreen();
    names.call(screen, SCREEN, "keyTyped", "(CI)V", (char) character, code);
    lines.add("gui key " + code + " char=" + character + " on="
        + names.simpleName(screen.getClass()) + " to=" + screenName());
    dump();
  }

  /**
   * Three {@code drawScreen} calls with button 0 up, down, up: {@code GuiSlot} polls the button
   * in {@code drawScreen} and only takes a press after a frame that saw it released.
   */
  private void slotPress(int x, int y) throws Exception {
    Object screen = requireScreen();
    names.call(screen, SCREEN, "drawScreen", "(IIF)V", x, y, 0.0F);
    Mouse.worldlineButton(0, true);
    try {
      names.call(screen, SCREEN, "drawScreen", "(IIF)V", x, y, 0.0F);
    } finally {
      Mouse.worldlineButton(0, false);
    }
    names.call(screen, SCREEN, "drawScreen", "(IIF)V", x, y, 0.0F);
    lines.add("gui slot-press at=" + x + "," + y + " on=" + names.simpleName(screen.getClass())
        + " to=" + screenName());
    dump();
  }

  private void update(int count) throws Exception {
    Object screen = requireScreen();
    for (int i = 0; i < count; i++) {
      names.call(screen, SCREEN, "updateScreen", "()V");
    }
    lines.add("gui update " + count + " on=" + names.simpleName(screen.getClass()));
    dump();
  }

  /**
   * {@code gui screen}, then every button, text field and instance field of the open screen.
   * While the same screen class stays open only the lines that changed are written ({@code gui
   * gone} for a line that disappeared), so a click on an option button writes one button line.
   */
  void dump() throws Exception {
    List<String> current = snapshot();
    List<String> before = sameScreen(previous, current)
        ? previous : java.util.Collections.emptyList();
    previous = current;
    for (String line : current) {
      if (!before.contains(line)) {
        lines.add(line);
      }
    }
    List<String> keys = new ArrayList<>();
    for (String line : current) {
      keys.add(key(line));
    }
    for (String line : before) {
      if (!current.contains(line) && !keys.contains(key(line))) {
        lines.add("gui gone " + line.substring(4));
      }
    }
  }

  /** Buttons and slots by id, fields by name: a changed line replaces the line it shares. */
  private static String key(String line) {
    String[] words = line.split(" ", 4);
    if ("button".equals(words[1]) || "slot".equals(words[1]) || "screen".equals(words[1])) {
      return words[1] + " " + words[2];
    }
    int eq = line.indexOf('=');
    return eq < 0 ? line : line.substring(0, eq);
  }

  private static boolean sameScreen(List<String> before, List<String> now) {
    return !before.isEmpty() && before.get(0).split(" ")[2].equals(now.get(0).split(" ")[2]);
  }

  private List<String> snapshot() throws Exception {
    List<String> out = new ArrayList<>();
    Object screen = screen();
    if (screen == null) {
      out.add("gui screen - focus=" + names.get(mc, MC, "inGameHasFocus"));
      return out;
    }
    out.add("gui screen " + screenName() + " w=" + intOf(screen, SCREEN, "width")
        + " h=" + intOf(screen, SCREEN, "height"));
    for (Object button : (List<?>) names.get(screen, SCREEN, "controlList")) {
      out.add(String.format(Locale.ROOT,
          "gui button %d %s x=%d y=%d w=%d h=%d enabled=%d visible=%d label=\"%s\"",
          intOf(button, "id"), names.simpleName(button.getClass()), intOf(button, "xPosition"),
          intOf(button, "yPosition"), intOf(button, "width"), intOf(button, "height"),
          bit(names.get(button, BUTTON, "enabled")), bit(names.get(button, BUTTON, "enabled2")),
          names.get(button, BUTTON, "displayString")));
    }
    List<String> fieldLines = new ArrayList<>();
    for (Class<?> type = screen.getClass(); type != names.cls(SCREEN);
        type = type.getSuperclass()) {
      for (Field field : type.getDeclaredFields()) {
        if (!Modifier.isStatic(field.getModifiers())) {
          describe(screen, field, fieldLines);
        }
      }
    }
    fieldLines.sort(Comparator.naturalOrder());
    out.addAll(fieldLines);
    if (slots.isContainer(screen)) {
      slots.dump(screen, out);
    }
    return out;
  }

  private void describe(Object screen, Field field, List<String> out) throws Exception {
    field.setAccessible(true);
    Object value = field.get(screen);
    String name = names.fieldName(field);
    Class<?> type = field.getType();
    if (type == String.class || type.isPrimitive()) {
      out.add("gui field " + name + "=" + quote(value));
    } else if (type == names.cls(FIELD) && value != null) {
      out.add(String.format(Locale.ROOT,
          "gui text %s x=%s y=%s w=%s h=%s focused=%d enabled=%d max=%s text=\"%s\"", name,
          names.get(value, FIELD, "xPos"), names.get(value, FIELD, "yPos"),
          names.get(value, FIELD, "width"), names.get(value, FIELD, "height"),
          bit(names.get(value, FIELD, "isFocused")), bit(names.get(value, FIELD, "isEnabled")),
          names.get(value, FIELD, "maxStringLength"), names.get(value, FIELD, "text")));
    } else if (value instanceof List<?>) {
      List<?> list = (List<?>) value;
      for (int i = 0; i < list.size(); i++) {
        Object element = list.get(i);
        out.add("gui list " + name + "[" + i + "]"
            + fieldsOf(element, element == null ? null : element.getClass()));
      }
    } else if (names.isInstance("net/minecraft/src/GuiSlot", value)) {
      out.add("gui slotlist " + name + fieldsOf(value, names.cls("net/minecraft/src/GuiSlot")));
    } else if (names.isInstance("net/minecraft/src/TileEntitySign", value)) {
      String[] text = (String[]) names.get(value, "net/minecraft/src/TileEntitySign", "signText");
      out.add("gui sign " + name + "=" + quote(String.join("|", Arrays.asList(text))));
    }
  }

  /** Primitive and String instance fields {@code type} declares, sorted by RetroMCP name. */
  private String fieldsOf(Object element, Class<?> type) throws Exception {
    if (element == null || element instanceof String) {
      return " " + quote(element);
    }
    List<String> parts = new ArrayList<>();
    for (Field field : type.getDeclaredFields()) {
      if (!Modifier.isStatic(field.getModifiers())
          && (field.getType() == String.class || field.getType().isPrimitive())) {
        field.setAccessible(true);
        parts.add(names.fieldName(field) + "=" + quote(field.get(element)));
      }
    }
    parts.sort(Comparator.naturalOrder());
    return parts.isEmpty() ? " " + names.simpleName(element.getClass()) : " " + String.join(" ", parts);
  }

  private Object button(int id) {
    Object screen = requireScreen();
    for (Object button : (List<?>) names.get(screen, SCREEN, "controlList")) {
      if (intOf(button, "id") == id) {
        return button;
      }
    }
    return null;
  }

  private Object requireScreen() {
    Object screen = screen();
    if (screen == null) {
      throw new IllegalStateException("probe GUI op without an open screen");
    }
    return screen;
  }

  private int intOf(Object button, String name) {
    return intOf(button, BUTTON, name);
  }

  int intOf(Object target, String owner, String name) {
    return ((Integer) names.get(target, owner, name)).intValue();
  }

  static int bit(Object value) {
    return Boolean.TRUE.equals(value) ? 1 : 0;
  }

  /** Strings in quotes, with the run directory written as {@code $RUN} (it differs per twin). */
  String quote(Object value) {
    if (!(value instanceof String)) {
      return String.valueOf(value);
    }
    String text = (String) value;
    return "\"" + text.replace(runDir.toAbsolutePath().toString(), "$RUN") + "\"";
  }
}
