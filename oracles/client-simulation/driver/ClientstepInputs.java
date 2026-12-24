package net.minecraft.src;

import java.util.List;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * Applies one script input op to the client: keyboard and mouse events go to the LWJGL
 * stand-in queues, GUI clicks are aimed at slot and button centres, and setup ops edit the
 * world or the player directly. Each op returns its {@code i} trace line.
 */
final class ClientstepInputs {
  private final net.minecraft.client.Minecraft mc;
  private final int[] origin;
  private final ClientstepScript script;
  private final ClientstepStats stats;
  private final ClientstepModTrace modTrace;
  int pointerX, pointerY;
  private final ClientstepRejoin rejoin;
  Sink sink = STAND_IN;

  /**
   * Where keyboard and mouse events go. Headless runs queue them in the LWJGL stand-ins; the
   * real-window driver (ClientstepWindowInput) sends them through XTest to its private display.
   * Pointer coordinates are LWJGL window pixels (origin bottom left).
   */
  interface Sink {
    void key(int key, boolean pressed);

    void button(int button, boolean pressed, int x, int y);

    void wheel(int amount, int x, int y);

    void move(int dx, int dy);
  }

  static final Sink STAND_IN = new Sink() {
    public void key(int key, boolean pressed) {
      Keyboard.worldlinePush(key, pressed);
    }

    public void button(int button, boolean pressed, int x, int y) {
      Mouse.worldlinePush(button, pressed, 0, x, y);
    }

    public void wheel(int amount, int x, int y) {
      Mouse.worldlinePush(-1, false, amount, x, y);
    }

    public void move(int dx, int dy) {
      Mouse.worldlineMove(dx, dy);
    }
  };

  ClientstepInputs(net.minecraft.client.Minecraft mc, int[] origin, ClientstepScript script,
      ClientstepStats stats, ClientstepModTrace modTrace) {
    this.mc = mc;
    this.origin = origin;
    this.script = script;
    this.stats = stats;
    rejoin = new ClientstepRejoin(mc, script, this);
    this.modTrace = modTrace;
  }

  void sink(Sink value) {
    sink = value;
  }

  String apply(String[] op) {
    String echo = "i " + String.join(" ", op);
    EntityPlayerSP player = mc.thePlayer;
    World world = mc.theWorld;
    switch (op[0]) {
      case "key":
        sink.key(key(op[1]), down(op[2]));
        return echo;
      case "mouse":
        sink.button(Integer.parseInt(op[1]), down(op[2]), pointerX, pointerY);
        return echo;
      case "wheel":
        sink.wheel(Integer.parseInt(op[1]), pointerX, pointerY);
        return echo;
      case "turn": // mouse motion; the next poll hands it to the frame's mouse look
        sink.move(Integer.parseInt(op[1]), Integer.parseInt(op[2]));
        return echo;
      case "look":
        player.rotationYaw = player.prevRotationYaw = Float.parseFloat(op[1]);
        player.rotationPitch = player.prevRotationPitch = Float.parseFloat(op[2]);
        return echo;
      case "slot":
        return echo + " " + slot(Integer.parseInt(op[1]), Integer.parseInt(op[2]));
      case "outside":
        return echo + " " + (mc.currentScreen == null ? "no-screen" : click(0, 0, Integer.parseInt(op[1])));
      case "button":
        return echo + " " + button(Integer.parseInt(op[1]));
      case "respawn": // the death screen's Respawn button, or Escape for any other open screen
        if (mc.currentScreen instanceof GuiGameOver)
          return echo + " " + button(1);
        if (mc.currentScreen != null) {
          sink.key(1, true);
          sink.key(1, false);
          return echo + " escape";
        }
        return echo + " -";
      case "kill":
        int killed = 0;
        double range = Double.parseDouble(op[1]);
        for (Object value : world.loadedEntityList.toArray()) {
          Entity target = (Entity) value;
          if (target != player && target.getDistanceSqToEntity(player) <= range * range && !target.isDead) {
            target.setEntityDead();
            killed++;
          }
        }
        return echo + " " + killed;
      case "clear":
        java.util.Arrays.fill(player.inventory.mainInventory, null);
        java.util.Arrays.fill(player.inventory.armorInventory, null);
        player.inventory.setItemStack(null);
        return echo;
      case "set":
        return echo + " " + flag(world.setBlockAndMetadataWithNotify(x(op[1]), y(op[2]), z(op[3]),
            resolveId("block", op[4]), Integer.parseInt(op[5])));
      case "fill":
        int changed = 0;
        // corners in either order, like the server's fill (ClientstepServer)
        int fillId = resolveId("block", op[7]), fillMeta = Integer.parseInt(op[8]);
        for (int x = Math.min(x(op[1]), x(op[4])); x <= Math.max(x(op[1]), x(op[4])); x++)
          for (int y = Math.max(y(op[2]), y(op[5])); y >= Math.min(y(op[2]), y(op[5])); y--)
            for (int z = Math.min(z(op[3]), z(op[6])); z <= Math.max(z(op[3]), z(op[6])); z++)
              if (world.setBlockAndMetadataWithNotify(x, y, z, fillId, fillMeta))
                changed++;
        return echo + " " + changed;
      case "give":
        int index = Integer.parseInt(op[1]);
        int giveId = resolveId("item", op[2]);
        ItemStack stack = giveId == 0 ? null
            : new ItemStack(giveId, Integer.parseInt(op[3]), Integer.parseInt(op[4]));
        if (index < 36)
          player.inventory.mainInventory[index] = stack;
        else
          player.inventory.armorInventory[index - 36] = stack;
        return echo;
      case "tp":
        player.setPosition(origin[0] + Double.parseDouble(op[1]),
            origin[1] + Double.parseDouble(op[2]) + player.yOffset, origin[2] + Double.parseDouble(op[3]));
        player.motionX = player.motionY = player.motionZ = 0D;
        player.fallDistance = 0F;
        return echo;
      case "time":
        world.setWorldTime(Long.parseLong(op[1]));
        return echo;
      case "health":
        player.health = Integer.parseInt(op[1]);
        return echo;
      case "spawn":
        Entity entity = "Fireball".equals(op[1]) ? new EntityFireball(world) // EntityList has no name for it
            : EntityList.createEntityInWorld(modTrace != null ? modTrace.entity(op[1]) : op[1], world);
        ClientstepScript.require(entity != null, "unknown entity " + op[1]);
        entity.setLocationAndAngles(x(op[2]) + 0.5D, y(op[3]), z(op[4]) + 0.5D, 0F, 0F);
        String spawned = echo + " " + flag(world.entityJoinedWorld(entity)) + " id=" + entity.entityId;
        for (int more = op.length > 5 ? Integer.parseInt(op[5]) : 1; more > 1; more--) { // as COUNT single lines
          Entity twin = EntityList.createEntityInWorld(op[1], world);
          twin.setLocationAndAngles(x(op[2]) + 0.5D, y(op[3]), z(op[4]) + 0.5D, 0F, 0F);
          world.entityJoinedWorld(twin);
        }
        return spawned;
      case "item":
        EntityItem item = new EntityItem(world, x(op[1]) + 0.5D, y(op[2]) + 0.5D, z(op[3]) + 0.5D,
            new ItemStack(resolveId("item", op[4]), Integer.parseInt(op[5]), Integer.parseInt(op[6])));
        item.delayBeforeCanPickup = 10;
        return echo + " " + flag(world.entityJoinedWorld(item)) + " id=" + item.entityId;
      case "chat":
        StringBuilder message = new StringBuilder();
        for (int word = 1; word < op.length; word++) {
          if (word > 1)
            message.append(' ');
          message.append(op[word]);
        }
        mc.ingameGUI.addChatMessage(message.toString());
        return echo;
      case "weather":
        return echo + " " + weather(world, op);
      case "lightning":
        EntityLightningBolt bolt = new EntityLightningBolt(world, x(op[1]) + 0.5D, y(op[2]), z(op[3]) + 0.5D);
        return echo + " " + flag(world.addWeatherEffect(bolt)) + " id=" + bolt.entityId;
      case "ambient":
        ClientstepReflect.set(world, World.class, "@f:net/minecraft/src/World:soundCounter",
            Integer.parseInt(op[1]));
        return echo;
      case "music":
        ClientstepReflect.set(mc.sndManager, SoundManager.class,
            "@f:net/minecraft/src/SoundManager:ticksBeforeMusic", int.class, Integer.parseInt(op[1]));
        return echo;
      case "particle": // World.spawnParticle for names no vanilla Beta 1.7.3 code spawns (footstep, snowshovel)
        world.spawnParticle(op[1], origin[0] + Double.parseDouble(op[2]), origin[1] + Double.parseDouble(op[3]),
            origin[2] + Double.parseDouble(op[4]), Double.parseDouble(op[5]), Double.parseDouble(op[6]),
            Double.parseDouble(op[7]));
        return echo;
      case "egg":
        int eggs = 0;
        for (Object value : world.loadedEntityList)
          if (value instanceof EntityChicken) {
            ((EntityChicken) value).timeUntilNextEgg = Integer.parseInt(op[1]);
            eggs++;
          }
        return echo + " " + eggs;
      case "rejoin":
        return echo + " " + rejoin.quit();
      case "settings": // the GameSettings toggles and keys Minecraft.runTick reads and changes
        GameSettings options = mc.gameSettings;
        return echo + " hide=" + flag(options.hideGUI) + " debug=" + flag(options.showDebugInfo)
            + " third=" + flag(options.thirdPersonView) + " smooth=" + flag(options.smoothCamera)
            + " distance=" + options.renderDistance + " chat=" + options.keyBindChat.keyCode
            + " fog=" + options.keyBindToggleFog.keyCode;
      case "statfile": // client-trace 5: the stats files' text after this tick
        ClientstepScript.require(stats != null, "statfile needs trace 5");
        stats.file.requestDump();
        return echo;
      case "gui":
        return echo + " " + ClientstepGuiOps.gui(mc, this, op);
      case "type":
        ClientstepGuiOps.type(op);
        return echo;
      default:
        throw new IllegalArgumentException("unknown input op: " + op[0]);
    }
  }

  private static String weather(World world, String[] op) {
    WorldInfo info = world.getWorldInfo();
    int duration = op.length >= 3 ? Integer.parseInt(op[2]) : 12000;
    boolean rain = op[1].equals("rain") || op[1].equals("thunder");
    boolean thunder = op[1].equals("thunder");
    ClientstepScript.require(rain || op[1].equals("clear"), "weather is clear, rain or thunder");
    info.setRaining(rain);
    info.setRainTime(duration);
    info.setThundering(thunder);
    info.setThunderTime(duration);
    return op[1] + ":" + duration;
  }

  /** Moves the pointer to a container slot's centre and clicks it through GuiContainer. */
  private String slot(int index, int button) {
    if (!(mc.currentScreen instanceof GuiContainer))
      return "no-screen";
    GuiContainer screen = (GuiContainer) mc.currentScreen;
    List<?> slots = screen.inventorySlots.slots;
    if (index < 0 || index >= slots.size())
      return "missing";
    Slot slot = (Slot) slots.get(index);
    int left = (screen.width - screen.xSize) / 2, top = (screen.height - screen.ySize) / 2;
    return click(left + slot.xDisplayPosition + 8, top + slot.yDisplayPosition + 8, button);
  }

  String button(int id) {
    if (mc.currentScreen == null)
      return "no-screen";
    for (Object value : mc.currentScreen.controlList) {
      GuiButton button = (GuiButton) value;
      if (button.id == id)
        return click(button.xPosition + button.width / 2, button.yPosition + button.height / 2, 0);
    }
    return "missing";
  }

  /**
   * GuiScreen.handleMouseInput inverted: GUI coordinates to LWJGL event coordinates. Vanilla maps
   * an event at (ex, ey) to (ex * width / displayWidth, height - ey * height / displayHeight - 1)
   * in integer arithmetic; the pointer is the smallest window pixel that maps to (x, y).
   */
  /** A press of the left button at GUI point (x, y), held: the polled state stays down. */
  /** Releases the left button at the pointer. */
  void release() {
    sink.button(0, false, pointerX, pointerY);
  }

  /** The rejoin click due this tick (ClientstepRejoin.step), or null. */
  String rejoinStep() {
    return rejoin.step();
  }

  String press(int x, int y) {
    moveTo(x, y);
    sink.button(0, true, pointerX, pointerY);
    return x + "," + y;
  }

  void moveTo(int x, int y) {
    GuiScreen screen = mc.currentScreen;
    pointerX = ClientstepGuiOps.pixel(x, screen.width, mc.displayWidth);
    pointerY = ClientstepGuiOps.pixel(screen.height - 1 - y, screen.height, mc.displayHeight);
  }

  private String click(int x, int y, int button) {
    ClientstepScript.require(mc.currentScreen != null, "GUI click without a screen");
    moveTo(x, y);
    sink.button(button, true, pointerX, pointerY);
    sink.button(button, false, pointerX, pointerY);
    return x + "," + y;
  }

  private int key(String name) {
    GameSettings options = mc.gameSettings;
    switch (name) {
      case "forward":
        return options.keyBindForward.keyCode;
      case "back":
        return options.keyBindBack.keyCode;
      case "left":
        return options.keyBindLeft.keyCode;
      case "right":
        return options.keyBindRight.keyCode;
      case "jump":
        return options.keyBindJump.keyCode;
      case "sneak":
        return options.keyBindSneak.keyCode;
      case "inventory":
        return options.keyBindInventory.keyCode;
      case "drop":
        return options.keyBindDrop.keyCode;
      case "escape":
        return 1; // Keyboard.KEY_ESCAPE
      default:
        if (name.length() == 2 && name.charAt(0) == 'h' && name.charAt(1) >= '1' && name.charAt(1) <= '9')
          return 2 + name.charAt(1) - '1'; // Keyboard.KEY_1 + n
        return Integer.parseInt(name);
    }
  }

  private static boolean down(String state) {
    ClientstepScript.require(state.equals("down") || state.equals("up"), "key state is down or up");
    return state.equals("down");
  }

  private int x(String value) {
    return origin[0] + Integer.parseInt(value);
  }

  private int y(String value) {
    return origin[1] + Integer.parseInt(value);
  }

  private int z(String value) {
    return origin[2] + Integer.parseInt(value);
  }

  private int resolveId(String kind, String token) {
    return modTrace != null ? modTrace.id(kind, token) : Integer.parseInt(token);
  }

  private static String flag(boolean value) {
    return value ? "1" : "0";
  }
}
