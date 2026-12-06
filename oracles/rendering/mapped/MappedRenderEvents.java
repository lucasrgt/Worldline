import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityCreature;
import net.minecraft.src.EntityLiving;
import net.minecraft.src.EntityOtherPlayerMP;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.EntitySheep;
import net.minecraft.src.EntitySlime;
import net.minecraft.src.ItemStack;
import net.minecraft.src.PathEntity;
import net.minecraft.src.PathPoint;
import net.minecraft.src.World;

/** Executes deterministic {@code render-scene 2} gameplay events on the mapped client twin. */
final class MappedRenderEvents {
  private static final int ITEM_SHEARS = 359;

  private MappedRenderEvents() {
  }

  static void apply(Minecraft mc, World world, List<Entity> tracked, RenderScene.EventOp event)
      throws Exception {
    String[] a = event.args();
    switch (event.action()) {
      case "walk": {
        Entity entity = tracked.get(Integer.parseInt(a[0]));
        PathEntity path = world.getEntityPathToXYZ(
            entity, Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), 16.0F);
        if (path == null) {
          throw new IllegalStateException("no walk path for entity " + a[0]);
        }
        ((EntityCreature) entity).setPathToEntity(path);
        break;
      }
      case "walk-direct": {
        EntityCreature creature = (EntityCreature) tracked.get(Integer.parseInt(a[0]));
        PathPoint dst = new PathPoint(
            Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]));
        creature.setPathToEntity(new PathEntity(new PathPoint[] {dst}));
        break;
      }
      case "target": {
        EntityCreature creature = (EntityCreature) tracked.get(Integer.parseInt(a[0]));
        creature.setTarget(resolveTarget(mc, tracked, a[1]));
        break;
      }
      case "look-interest": {
        EntityLiving living = (EntityLiving) tracked.get(Integer.parseInt(a[0]));
        Entity target = resolveTarget(mc, tracked, a[1]);
        int ticks = a.length > 2 ? Integer.parseInt(a[2]) : 40;
        RenderReflect.set(living, EntityLiving.class, "currentTarget", target);
        RenderReflect.setInt(living, EntityLiving.class, "numTicksToChaseTarget", ticks);
        break;
      }
      case "hold-slot":
        mc.thePlayer.inventory.currentItem = Integer.parseInt(a[0]);
        break;
      case "damage": {
        Entity victim = tracked.get(Integer.parseInt(a[0]));
        int amount = Integer.parseInt(a[1]);
        Entity attacker = a.length > 2 ? resolveTarget(mc, tracked, a[2]) : mc.thePlayer;
        victim.attackEntityFrom(attacker, amount);
        break;
      }
      case "camera-hurt":
        mc.thePlayer.hurtTime = 10;
        mc.thePlayer.maxHurtTime = 10;
        mc.thePlayer.attackedAtYaw = Float.parseFloat(a[0]);
        break;
      case "heal":
        ((EntityLiving) tracked.get(Integer.parseInt(a[0]))).heal(Integer.parseInt(a[1]));
        break;
      case "shear": {
        EntitySheep sheep = (EntitySheep) tracked.get(Integer.parseInt(a[0]));
        int slot = mc.thePlayer.inventory.currentItem;
        ItemStack prev = mc.thePlayer.inventory.mainInventory[slot];
        mc.thePlayer.inventory.mainInventory[slot] = new ItemStack(ITEM_SHEARS, 1, 0);
        sheep.interact(mc.thePlayer);
        mc.thePlayer.inventory.mainInventory[slot] = prev;
        break;
      }
      case "move-player": {
        EntityOtherPlayerMP other = (EntityOtherPlayerMP) tracked.get(Integer.parseInt(a[0]));
        other.setPositionAndRotation2(
            Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]),
            Float.parseFloat(a[4]), 0.0F, Integer.parseInt(a[5]));
        break;
      }
      case "swing":
        ((EntityPlayer) tracked.get(Integer.parseInt(a[0]))).swingItem();
        break;
      case "slime-hop": {
        EntitySlime slime = (EntitySlime) tracked.get(Integer.parseInt(a[0]));
        int delay = a.length > 1 ? Integer.parseInt(a[1]) : 0;
        RenderReflect.setInt(slime, EntitySlime.class, "slimeJumpDelay", delay);
        break;
      }
      case "local-skin": {
        EntityOtherPlayerMP other = (EntityOtherPlayerMP) tracked.get(Integer.parseInt(a[0]));
        String label = a.length > 1 ? a[1] : other.username;
        try (RenderLocalSkin skin = RenderLocalSkin.start()) {
          String url = skin.url(label);
          other.skinUrl = url;
          other.cloakUrl = null;
          other.playerCloakUrl = null;
          mc.renderEngine.obtainImageData(url, new net.minecraft.src.ImageBufferDownload());
          RenderDeferred.drain();
          skin.awaitServed();
        }
        break;
      }
      case "release-skin": {
        EntityOtherPlayerMP other = (EntityOtherPlayerMP) tracked.get(Integer.parseInt(a[0]));
        if (other.skinUrl != null) {
          mc.renderEngine.releaseImageData(other.skinUrl);
          other.skinUrl = null;
        }
        break;
      }
      default:
        if (!RenderSceneEvents.apply(mc, world, tracked, event)) {
          throw new IllegalArgumentException("unknown event action: " + event.action());
        }
        break;
    }
  }

  private static Entity resolveTarget(Minecraft mc, List<Entity> tracked, String spec) {
    if ("none".equals(spec)) {
      return null;
    }
    if ("camera".equals(spec)) {
      return mc.thePlayer;
    }
    return tracked.get(Integer.parseInt(spec));
  }
}
