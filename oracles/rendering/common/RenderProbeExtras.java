import java.util.Calendar;
import java.util.TimeZone;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * Additional name-independent probe ops for world effects, block-hit particles, shift/button
 * input, {@code GuiSlot} drag/double-click, formatted chat, statistics, and clock date checks.
 */
final class RenderProbeExtras {
  private static final String MC = RenderProbe.MC;
  private static final String SCREEN = RenderProbe.SCREEN;
  private static final String SRC = "net/minecraft/src/";
  private final RenderProbe probe;

  RenderProbeExtras(RenderProbe probe) {
    this.probe = probe;
  }

  boolean apply(String[] op, String tail) throws Exception {
    switch (op[0]) {
      case "aux-sfx":
        auxSfx(Integer.parseInt(op[1]), Integer.parseInt(op[2]), Integer.parseInt(op[3]),
            Integer.parseInt(op[4]), Integer.parseInt(op[5]));
        break;
      case "block-hit":
        blockHit(Integer.parseInt(op[1]), Integer.parseInt(op[2]), Integer.parseInt(op[3]),
            Integer.parseInt(op[4]));
        break;
      case "particle":
        particle(op[1], Double.parseDouble(op[2]), Double.parseDouble(op[3]),
            Double.parseDouble(op[4]), Double.parseDouble(op[5]), Double.parseDouble(op[6]),
            Double.parseDouble(op[7]));
        break;
      case "key-hold":
        Keyboard.worldlineKey(Integer.parseInt(op[1]), Integer.parseInt(op[2]) != 0);
        probe.lines.add("extra key-hold " + op[1] + " " + op[2]);
        break;
      case "press-btn":
        probe.press(Integer.parseInt(op[1]), Integer.parseInt(op[2]), Integer.parseInt(op[3]),
            "press-btn " + op[3]);
        break;
      case "slot-drag":
        slotDrag(Integer.parseInt(op[1]), Integer.parseInt(op[2]), Integer.parseInt(op[3]),
            Integer.parseInt(op[4]));
        break;
      case "slot-dbl":
        slotDoubleClick(Integer.parseInt(op[1]), Integer.parseInt(op[2]));
        break;
      case "chat-add":
        chatAdd(tail);
        break;
      case "break-target":
        breakTarget(Integer.parseInt(op[1]), Integer.parseInt(op[2]), Integer.parseInt(op[3]),
            Integer.parseInt(op[4]), Float.parseFloat(op[5]));
        break;
      case "stat":
        addStat(Integer.parseInt(op[1]), Integer.parseInt(op[2]));
        break;
      case "clock-date":
        clockDate(op[1]);
        break;
      case "reopen-main-menu":
        reopenMainMenu();
        break;
      case "refresh-textures":
        probe.names.call(probe.names.get(probe.mc, MC, "renderEngine"),
            SRC + "RenderEngine", "refreshTextures", "()V");
        probe.lines.add("extra refresh-textures");
        break;
      default:
        return false;
    }
    return true;
  }

  private void auxSfx(int code, int x, int y, int z, int data) {
    Object world = probe.names.get(probe.mc, MC, "theWorld");
    probe.names.call(world, SRC + "World", "func_28106_e", "(IIIII)V", code, x, y, z, data);
    probe.lines.add("extra aux-sfx " + code + " at=" + x + "," + y + "," + z + " data=" + data);
  }

  private void blockHit(int x, int y, int z, int side) {
    Object fx = probe.names.get(probe.mc, MC, "effectRenderer");
    probe.names.call(fx, SRC + "EffectRenderer", "addBlockHitEffects", "(IIII)V", x, y, z, side);
    probe.lines.add("extra block-hit " + x + "," + y + "," + z + " side=" + side);
  }

  private void particle(String name, double x, double y, double z,
      double vx, double vy, double vz) {
    Object world = probe.names.get(probe.mc, MC, "theWorld");
    probe.names.call(world, SRC + "World", "spawnParticle", "(Ljava/lang/String;DDDDDD)V",
        name, x, y, z, vx, vy, vz);
    probe.lines.add("extra particle " + name);
  }

  private void slotDrag(int x1, int y1, int x2, int y2) throws Exception {
    Object screen = probe.screen();
    if (screen == null) {
      throw new IllegalStateException("slot-drag without an open screen");
    }
    Mouse.worldlineButton(0, false);
    probe.names.call(screen, SCREEN, "drawScreen", "(IIF)V", x1, y1, 0.0F);
    Mouse.worldlineButton(0, true);
    try {
      probe.names.call(screen, SCREEN, "drawScreen", "(IIF)V", x1, y1, 0.0F);
      probe.names.call(screen, SCREEN, "drawScreen", "(IIF)V", x2, y2, 0.0F);
    } finally {
      Mouse.worldlineButton(0, false);
    }
    probe.names.call(screen, SCREEN, "drawScreen", "(IIF)V", x2, y2, 0.0F);
    probe.lines.add("extra slot-drag " + x1 + "," + y1 + "->" + x2 + "," + y2);
    probe.dump();
  }

  private void slotDoubleClick(int x, int y) throws Exception {
    Object screen = probe.screen();
    if (screen == null) {
      throw new IllegalStateException("slot-dbl without an open screen");
    }
    for (int i = 0; i < 2; i++) {
      Mouse.worldlineButton(0, false);
      probe.names.call(screen, SCREEN, "drawScreen", "(IIF)V", x, y, 0.0F);
      Mouse.worldlineButton(0, true);
      try {
        probe.names.call(screen, SCREEN, "drawScreen", "(IIF)V", x, y, 0.0F);
      } finally {
        Mouse.worldlineButton(0, false);
      }
      RenderClock.advanceTick();
    }
    probe.names.call(screen, SCREEN, "drawScreen", "(IIF)V", x, y, 0.0F);
    probe.lines.add("extra slot-dbl " + x + "," + y + " to=" + probe.screenName());
    probe.dump();
  }

  private void chatAdd(String raw) {
    String msg = raw.replace("\\s", " ").replace("\\p", "\u00A7");
    Object ingame = probe.names.get(probe.mc, MC, "ingameGUI");
    probe.names.call(ingame, SRC + "GuiIngame", "addChatMessage", "(Ljava/lang/String;)V", msg);
    probe.lines.add("extra chat-add len=" + msg.length());
  }

  private void breakTarget(int x, int y, int z, int side, float damage) throws Exception {
    Object vec = probe.names.call(null, SRC + "Vec3D", "createVectorHelper",
        "(DDD)L" + SRC + "Vec3D;", x + 0.5D, y + 0.5D, z + 0.5D);
    Object mop = probe.names.cls(SRC + "MovingObjectPosition")
        .getConstructor(int.class, int.class, int.class, int.class, probe.names.cls(SRC + "Vec3D"))
        .newInstance(x, y, z, side, vec);
    probe.names.set(probe.mc, MC, "objectMouseOver", mop);
    Object global = probe.names.get(probe.mc, MC, "renderGlobal");
    probe.names.set(global, SRC + "RenderGlobal", "damagePartialTime", damage);
    probe.lines.add("extra break-target " + x + "," + y + "," + z + " dmg=" + damage);
  }

  private void addStat(int statId, int amount) {
    Object stat = probe.names.call(null, SRC + "StatList", "func_27361_a",
        "(I)L" + SRC + "StatBase;", statId);
    if (stat == null) {
      throw new IllegalStateException("unknown stat id: " + statId);
    }
    Object writer = probe.names.get(probe.mc, MC, "statFileWriter");
    probe.names.call(writer, SRC + "StatFileWriter", "readStat",
        "(L" + SRC + "StatBase;I)V", stat, amount);
    probe.lines.add("extra stat " + statId + " +" + amount);
  }

  private void clockDate(String isoDate) {
    String[] p = isoDate.split("-");
    Calendar cal = Calendar.getInstance(TimeZone.getDefault());
    cal.clear();
    cal.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]), 12, 0, 0);
    RenderClock.setMillis(cal.getTimeInMillis());
    probe.lines.add("extra clock-date " + isoDate);
  }

  private void reopenMainMenu() throws Exception {
    Object menu = probe.names.cls(SRC + "GuiMainMenu").getDeclaredConstructor().newInstance();
    probe.names.call(probe.mc, MC, "displayGuiScreen", "(L" + SRC + "GuiScreen;)V", menu);
    probe.lines.add("extra reopen-main-menu");
    probe.dump();
  }
}
