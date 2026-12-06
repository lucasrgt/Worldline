import java.io.IOException;
import java.lang.reflect.Constructor;
import java.util.List;

/**
 * The {@code render-scene 2} event verbs that both twins run through RetroMCP names
 * ({@link RenderNames}). Each verb is one vanilla call: the packet handler call a multiplayer
 * client makes for a remote player, or the {@code PlayerController} call a click makes.
 */
final class RenderSceneEvents {
  private static final String SRC = "net/minecraft/src/";
  private static final String MC = "net/minecraft/client/Minecraft";
  private static final String ENTITY = SRC + "Entity";
  private static final String WORLD = SRC + "World";
  private static final String PLAYER = SRC + "EntityPlayer";
  private static final String STACK = SRC + "ItemStack";
  private static final String CONTROLLER = SRC + "PlayerController";
  private static final String PLACE = "(L" + PLAYER + ";L" + WORLD + ";L" + STACK + ";IIII)Z";
  private static final String USE = "(L" + PLAYER + ";L" + WORLD + ";L" + STACK + ";)Z";
  private static RenderNames names;

  private RenderSceneEvents() {
  }

  /** Runs one verb; false when it is not one of these. */
  static boolean apply(Object mc, Object world, List<?> tracked, RenderScene.EventOp event)
      throws IOException, ReflectiveOperationException {
    if (names == null) {
      names = RenderNames.load();
    }
    String[] a = event.args();
    Object camera = names.get(mc, MC, "thePlayer");
    switch (event.action()) {
      case "equip": // Packet5PlayerInventory: slot 0 held, 1..4 boots to helmet, -1 empty
        names.call(entity(camera, tracked, a[0]), ENTITY, "outfitWithItem", "(III)V",
            Integer.parseInt(a[1]), Integer.parseInt(a[2]), a.length > 3 ? Integer.parseInt(a[3]) : 0);
        break;
      case "sneak": // Packet40EntityMetadata: watched byte 0, flag bit 1
        sneak(entity(camera, tracked, a[0]), Integer.parseInt(a[1]) != 0);
        break;
      case "status": // Packet38EntityStatus: 2 hurt, 3 death
        names.call(entity(camera, tracked, a[0]), ENTITY, "handleHealthUpdate", "(B)V",
            (byte) Integer.parseInt(a[1]));
        break;
      case "use-item": { // right click in the air (Minecraft.clickMouse(1))
        Object player = entity(camera, tracked, a[0]);
        Object stack = names.call(player, PLAYER, "getCurrentEquippedItem", "()L" + STACK + ";");
        if (stack != null) { // Minecraft.clickMouse(1) only uses a held stack
          names.call(controller(mc), CONTROLLER, "sendUseItem", USE, player, world, stack);
        }
        break;
      }
      case "use-block": { // right click on a block face
        Object stack = names.call(camera, PLAYER, "getCurrentEquippedItem", "()L" + STACK + ";");
        names.call(controller(mc), CONTROLLER, "sendPlaceBlock", PLACE, camera, world, stack,
            Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]),
            Integer.parseInt(a[3]));
        break;
      }
      case "break-block": // the camera player finishes breaking a block
        names.call(controller(mc), CONTROLLER, "sendBlockRemoved", "(IIII)Z",
            Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]),
            Integer.parseInt(a[3]));
        break;
      case "set-block":
        names.call(world, WORLD, "setBlockAndMetadataWithNotify", "(IIIII)Z",
            Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]),
            Integer.parseInt(a[3]), a.length > 4 ? Integer.parseInt(a[4]) : 0);
        break;
      case "strike": { // World.tick's thunder strike
        Constructor<?> bolt = names.cls(SRC + "EntityLightningBolt").getConstructor(
            names.cls(WORLD), double.class, double.class, double.class);
        names.call(world, WORLD, "addWeatherEffect", "(L" + ENTITY + ";)Z", bolt.newInstance(
            world, Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2])));
        break;
      }
      case "key-state": // Minecraft.runTick hands every key event to the player
        names.call(camera, SRC + "EntityPlayerSP", "handleKeyPress", "(IZ)V",
            Integer.parseInt(a[0]), Integer.parseInt(a[1]) != 0);
        break;
      case "join-camera": // Minecraft.changeWorld: the camera player enters the entity list
        names.call(world, WORLD, "spawnPlayerWithLoadedChunks", "(L" + PLAYER + ";)V", camera);
        break;
      case "craft": { // SlotCrafting.onPickupFromSlot: the crafted stack's stats
        Object stack = names.cls(STACK).getConstructor(int.class, int.class, int.class)
            .newInstance(Integer.parseInt(a[0]), Integer.parseInt(a[1]), 0);
        names.call(stack, STACK, "onCrafting", "(L" + WORLD + ";L" + PLAYER + ";)V", world,
            camera);
        break;
      }
      default:
        return false;
    }
    return true;
  }

  private static void sneak(Object entity, boolean on) throws ReflectiveOperationException {
    Object watcher = names.call(entity, ENTITY, "getDataWatcher", "()L" + SRC + "DataWatcher;");
    byte flags = (Byte) names.call(watcher, SRC + "DataWatcher", "getWatchableObjectByte", "(I)B", 0);
    byte next = (byte) (on ? flags | 2 : flags & ~2);
    Object item = names.cls(SRC + "WatchableObject")
        .getConstructor(int.class, int.class, Object.class).newInstance(0, 0, Byte.valueOf(next));
    names.call(watcher, SRC + "DataWatcher", "updateWatchedObjectsFromList", "(Ljava/util/List;)V",
        new java.util.ArrayList<>(java.util.Collections.singletonList(item)));
  }

  private static Object controller(Object mc) {
    return names.get(mc, MC, "playerController");
  }

  private static Object entity(Object camera, List<?> tracked, String spec) {
    return "camera".equals(spec) ? camera : tracked.get(Integer.parseInt(spec));
  }
}
