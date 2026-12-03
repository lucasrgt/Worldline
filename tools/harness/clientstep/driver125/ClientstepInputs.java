package net.minecraft.src;

import java.util.Arrays;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * Applies script input and setup ops to the Minecraft 1.2.5 client: keyboard/mouse queues,
 * delegated GUI clicks, and direct world, player, XP, food, potion, and entity ops.
 */
final class ClientstepInputs {
  private final net.minecraft.client.Minecraft mc;
  private final int[] origin;
  private final ClientstepScript script;
  private final ClientstepModTrace modTrace;
  final ClientstepGuiInputs gui;
  private final ClientstepRejoin rejoin;

  ClientstepInputs(net.minecraft.client.Minecraft mc, int[] origin, ClientstepScript script,
      ClientstepModTrace modTrace) {
    this.mc = mc;
    this.origin = origin;
    this.script = script;
    this.modTrace = modTrace;
    this.gui = new ClientstepGuiInputs(mc);
    this.rejoin = new ClientstepRejoin(mc, script, gui);
  }

  String apply(String[] op) {
    String echo = "i " + join(op);
    EntityPlayerSP player = mc.thePlayer;
    World world = mc.theWorld;
    String cmd = op[0];
    if ("key".equals(cmd)) {
      Keyboard.worldlinePush(gui.key(op[1]), down(op[2]));
      return echo;
    }
    if ("mouse".equals(cmd)) {
      Mouse.worldlinePush(Integer.parseInt(op[1]), down(op[2]), 0, gui.pointerX, gui.pointerY);
      return echo;
    }
    if ("wheel".equals(cmd)) {
      Mouse.worldlinePush(-1, false, Integer.parseInt(op[1]), gui.pointerX, gui.pointerY);
      return echo;
    }
    if ("turn".equals(cmd)) { // mouse motion; the next poll hands it to the frame's mouse look
      Mouse.worldlineMove(Integer.parseInt(op[1]), Integer.parseInt(op[2]));
      return echo;
    }
    if ("look".equals(cmd)) {
      player.rotationYaw = player.prevRotationYaw = Float.parseFloat(op[1]);
      player.rotationPitch = player.prevRotationPitch = Float.parseFloat(op[2]);
      return echo;
    }
    if ("slot".equals(cmd)) {
      return echo + " " + gui.slot(Integer.parseInt(op[1]), Integer.parseInt(op[2]), true);
    }
    if ("hover".equals(cmd)) {
      return echo + " " + gui.slot(Integer.parseInt(op[1]), 0, false);
    }
    if ("enchant".equals(cmd)) {
      return echo + " " + gui.enchantOption(Integer.parseInt(op[1]));
    }
    if ("outside".equals(cmd)) {
      return echo + " "
          + (mc.currentScreen == null ? "no-screen" : gui.click(0, 0, Integer.parseInt(op[1])));
    }
    if ("button".equals(cmd)) {
      return echo + " " + gui.button(Integer.parseInt(op[1]));
    }
    if ("respawn".equals(cmd)) {
      return echo + " " + gui.respawn();
    }
    if ("gui".equals(cmd)) {
      return echo + " " + gui.gui(op);
    }
    if ("type".equals(cmd)) {
      ClientstepGuiInputs.type(op);
      return echo;
    }
    return applyWorldOp(cmd, op, echo, player, world);
  }

  private String applyWorldOp(String cmd, String[] op, String echo,
      EntityPlayerSP player, World world) {
    if ("set".equals(cmd)) {
      return echo + " " + flag(world.setBlockAndMetadataWithNotify(
          x(op[1]), y(op[2]), z(op[3]), resolveId("block", op[4]), Integer.parseInt(op[5])));
    }
    if ("fill".equals(cmd)) {
      int changed = 0;
      int fillId = resolveId("block", op[7]);
      int fillMeta = Integer.parseInt(op[8]);
      // corners in either order, like the server's fill (ClientstepServer)
      for (int bx = Math.min(x(op[1]), x(op[4])); bx <= Math.max(x(op[1]), x(op[4])); bx++) {
        for (int by = Math.max(y(op[2]), y(op[5])); by >= Math.min(y(op[2]), y(op[5])); by--) {
          for (int bz = Math.min(z(op[3]), z(op[6])); bz <= Math.max(z(op[3]), z(op[6])); bz++) {
            if (world.setBlockAndMetadataWithNotify(bx, by, bz, fillId, fillMeta)) {
              changed++;
            }
          }
        }
      }
      return echo + " " + changed;
    }
    if ("give".equals(cmd)) {
      int index = Integer.parseInt(op[1]);
      int id = resolveId("item", op[2]);
      ItemStack stack = id == 0 ? null
          : new ItemStack(id, Integer.parseInt(op[3]), Integer.parseInt(op[4]));
      if (index < 36) {
        player.inventory.mainInventory[index] = stack;
      } else {
        player.inventory.armorInventory[index - 36] = stack;
      }
      return echo;
    }
    if ("clear".equals(cmd)) {
      Arrays.fill(player.inventory.mainInventory, null);
      Arrays.fill(player.inventory.armorInventory, null);
      player.inventory.setItemStack(null);
      return echo;
    }
    if ("tp".equals(cmd)) {
      player.setPosition(origin[0] + Double.parseDouble(op[1]),
          origin[1] + Double.parseDouble(op[2]) + player.yOffset,
          origin[2] + Double.parseDouble(op[3]));
      player.motionX = player.motionY = player.motionZ = 0D;
      player.fallDistance = 0F;
      return echo;
    }
    if ("time".equals(cmd)) {
      world.setWorldTime(Long.parseLong(op[1]));
      return echo;
    }
    if ("health".equals(cmd)) {
      player.setEntityHealth(Integer.parseInt(op[1]));
      return echo;
    }
    if ("food".equals(cmd)) {
      FoodStats fs = player.getFoodStats();
      ClientstepReflect.set(fs, FoodStats.class,
          "@f:net/minecraft/src/FoodStats:foodLevel", Integer.valueOf(Integer.parseInt(op[1])));
      if (op.length >= 3) {
        ClientstepReflect.set(fs, FoodStats.class,
            "@f:net/minecraft/src/FoodStats:foodSaturationLevel",
            Float.valueOf(Float.parseFloat(op[2])));
      }
      return echo;
    }
    if ("xp".equals(cmd)) {
      player.addExperience(Integer.parseInt(op[1]));
      return echo;
    }
    if ("potion".equals(cmd)) {
      player.addPotionEffect(new PotionEffect(
          Integer.parseInt(op[1]), Integer.parseInt(op[2]), Integer.parseInt(op[3])));
      return echo;
    }
    if ("gamemode".equals(cmd)) {
      int mode = Integer.parseInt(op[1]);
      if (mode == 1) {
        mc.playerController = new PlayerControllerCreative(mc);
        PlayerControllerCreative.enableAbilities(player);
      } else {
        mc.playerController = new PlayerControllerSP(mc);
        PlayerControllerCreative.disableAbilities(player);
      }
      return echo + " " + mode;
    }
    return applyEntityOp(cmd, op, echo, player, world);
  }

  private String applyEntityOp(String cmd, String[] op, String echo,
      EntityPlayerSP player, World world) {
    if ("spawn".equals(cmd)) {
      String ename = modTrace != null ? modTrace.entity(op[1]) : op[1];
      Entity entity = EntityList.createEntityByName(ename, world);
      ClientstepScript.require(entity != null, "unknown 1.2.5 entity " + op[1]);
      entity.setLocationAndAngles(x(op[2]) + 0.5D, y(op[3]), z(op[4]) + 0.5D, 0F, 0F);
      return echo + " " + flag(world.spawnEntityInWorld(entity)) + " id=" + entity.entityId;
    }
    if ("xporb".equals(cmd)) {
      EntityXPOrb orb = new EntityXPOrb(
          world, x(op[1]) + 0.5D, y(op[2]) + 0.5D, z(op[3]) + 0.5D, Integer.parseInt(op[4]));
      return echo + " " + flag(world.spawnEntityInWorld(orb)) + " id=" + orb.entityId;
    }
    if ("item".equals(cmd)) {
      EntityItem item = new EntityItem(world, x(op[1]) + 0.5D, y(op[2]) + 0.5D, z(op[3]) + 0.5D,
          new ItemStack(resolveId("item", op[4]), Integer.parseInt(op[5]), Integer.parseInt(op[6])));
      item.delayBeforeCanPickup = 10;
      return echo + " " + flag(world.spawnEntityInWorld(item)) + " id=" + item.entityId;
    }
    if ("kill".equals(cmd)) {
      int killed = 0;
      double range = Double.parseDouble(op[1]);
      for (Object value : world.loadedEntityList.toArray()) {
        Entity target = (Entity) value;
        if (target != player && target.getDistanceSqToEntity(player) <= range * range
            && !target.isDead) {
          target.setDead();
          killed++;
        }
      }
      return echo + " " + killed;
    }
    if ("chat".equals(cmd)) {
      StringBuilder message = new StringBuilder();
      for (int word = 1; word < op.length; word++) {
        if (word > 1) {
          message.append(' ');
        }
        message.append(op[word]);
      }
      mc.ingameGUI.addChatMessage(message.toString());
      return echo;
    }
    if ("weather".equals(cmd)) {
      return echo + " " + weather(world, op);
    }
    if ("lightning".equals(cmd)) {
      EntityLightningBolt bolt = new EntityLightningBolt(
          world, x(op[1]) + 0.5D, y(op[2]), z(op[3]) + 0.5D);
      return echo + " " + flag(world.addWeatherEffect(bolt)) + " id=" + bolt.entityId;
    }
    if ("particle".equals(cmd)) {
      world.spawnParticle(op[1], origin[0] + Double.parseDouble(op[2]),
          origin[1] + Double.parseDouble(op[3]), origin[2] + Double.parseDouble(op[4]),
          Double.parseDouble(op[5]), Double.parseDouble(op[6]), Double.parseDouble(op[7]));
      return echo;
    }
    if ("egg".equals(cmd)) {
      int eggs = 0;
      for (Object value : world.loadedEntityList) {
        if (value instanceof EntityChicken) {
          ((EntityChicken) value).timeUntilNextEgg = Integer.parseInt(op[1]);
          eggs++;
        }
      }
      return echo + " " + eggs;
    }
    if ("rejoin".equals(cmd)) {
      return echo + " " + rejoin.quit();
    }
    throw new IllegalArgumentException("unknown 1.2.5 input op: " + cmd);
  }

  /** The rejoin click due this tick (ClientstepRejoin.step), or null. */
  String rejoinStep() {
    return rejoin.step();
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

  private static boolean down(String state) {
    ClientstepScript.require("down".equals(state) || "up".equals(state),
        "key state is down or up");
    return "down".equals(state);
  }

  private static String join(String[] parts) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < parts.length; i++) {
      if (i > 0) {
        sb.append(' ');
      }
      sb.append(parts[i]);
    }
    return sb.toString();
  }

  private int resolveId(String kind, String token) {
    return modTrace != null ? modTrace.id(kind, token) : Integer.parseInt(token);
  }

  private int x(String value) { return origin[0] + Integer.parseInt(value); }
  private int y(String value) { return origin[1] + Integer.parseInt(value); }
  private int z(String value) { return origin[2] + Integer.parseInt(value); }
  private static String flag(boolean value) { return value ? "1" : "0"; }
}
