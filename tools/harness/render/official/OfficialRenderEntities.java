import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/** Official-JAR player, inventory, and showcase entity setup. */
final class OfficialRenderEntities {
  private OfficialRenderEntities() {
  }

  static void setupPlayer(Minecraft mc, fd world, RenderScene scene) {
    int dim = "nether".equals(scene.worldMode) ? -1 : 0;
    dc player = new dc(mc, world, mc.k, dim);
    player.bA = null;
    player.n = null;
    player.a = new lr(mc.z);
    double y = scene.camY;
    if (scene.camYRelative) {
      int gx = (int) Math.floor(scene.camX);
      int gz = (int) Math.floor(scene.camZ);
      y = world.d(gx, gz) + scene.camY;
    }
    player.c(scene.camX, y, scene.camZ, scene.yaw, scene.pitch);
    freezePose(player, scene.yaw, scene.pitch, false);
    player.Y = scene.health;
    player.Z = scene.health;
    player.bz = scene.air;
    if (scene.health <= 0) {
      player.ad = 10;
    }
    for (int i = 0; i < 4; i++) {
      int itemId = scene.armor[i];
      if (itemId > 0) {
        player.c.b[3 - i] = new iz(itemId, 1, 0);
      }
    }
    for (RenderScene.SlotItem item : scene.hotbar) {
      player.c.a[item.slot()] = new iz(item.itemId(), item.count(), item.damage());
    }
    for (RenderScene.SlotItem item : scene.inventory) {
      player.c.a[item.slot()] = new iz(item.itemId(), item.count(), item.damage());
    }
    player.c.c = scene.heldSlot;
    mc.h = player;
    mc.i = player;
    if (scene.playerInWorld) {
      RenderReflect.addToList(world.d, player);
    }
  }

  static List<sn> spawnAll(fd world, RenderScene scene) {
    List<sn> tracked = new ArrayList<>();
    for (RenderScene.MobOp op : scene.mobs) {
      sn entity = jc.a(op.type(), world);
      if (entity == null) {
        throw new IllegalArgumentException("unknown mob type: " + op.type());
      }
      boolean airborne = applyMobExtra(entity, op.extra());
      entity.c(op.x(), op.y(), op.z(), op.yaw(), 0.0F);
      freezePose(entity, op.yaw(), 0.0F, airborne);
      world.b(entity);
      tracked.add(entity);
    }
    for (RenderScene.OtherPlayerOp op : scene.otherPlayers) {
      xz other = new xz(world, op.username());
      other.bA = null;
      other.n = null;
      other.bB = null;
      if (op.heldId() > 0) {
        other.c(0, op.heldId(), 0);
      }
      other.c(op.x(), op.y(), op.z(), op.yaw(), 0.0F);
      freezePose(other, op.yaw(), 0.0F, false);
      world.b(other);
      tracked.add(other);
    }
    for (RenderScene.DropOp op : scene.drops) {
      iz stack = new iz(op.itemId(), op.count(), op.damage());
      hl drop = new hl(world, op.x(), op.y(), op.z(), stack);
      drop.b = 0;
      drop.c = 10;
      drop.d = 0.0F;
      freezePose(drop, 0.0F, 0.0F, false);
      world.b(drop);
    }
    for (RenderScene.MinecartOp op : scene.minecarts) {
      yl cart = new yl(world, op.x(), op.y(), op.z(), op.type());
      freezePose(cart, op.yaw(), 0.0F, false);
      world.b(cart);
    }
    for (RenderScene.BoatOp op : scene.boats) {
      fz boat = new fz(world, op.x(), op.y(), op.z());
      freezePose(boat, op.yaw(), 0.0F, false);
      world.b(boat);
    }
    for (RenderScene.ArrowOp op : scene.arrows) {
      sl arrow = new sl(world, op.x(), op.y(), op.z());
      freezePose(arrow, op.yaw(), op.pitch(), false);
      world.b(arrow);
    }
    for (RenderScene.PaintingOp op : scene.paintings) {
      qv painting = new qv(world, op.x(), op.y(), op.z(), op.direction(), op.title());
      freezePose(painting, painting.aS, 0.0F, false);
      world.b(painting);
    }
    return tracked;
  }

  private static boolean applyMobExtra(sn entity, String extra) {
    boolean airborne = false;
    if (extra == null || extra.isEmpty()) {
      return false;
    }
    for (String token : extra.split(",")) {
      String[] kv = token.split("=", 2);
      if (kv.length != 2) {
        continue;
      }
      if ("color".equals(kv[0]) && entity instanceof dl sheep) {
        sheep.e_(Integer.parseInt(kv[1]));
      } else if ("sheared".equals(kv[0]) && entity instanceof dl sheep) {
        sheep.a(Integer.parseInt(kv[1]) != 0);
      } else if ("size".equals(kv[0]) && entity instanceof uw slime) {
        slime.e(Integer.parseInt(kv[1]));
      } else if ("jump_delay".equals(kv[0]) && entity instanceof uw slime) {
        RenderReflect.setInt(slime, uw.class, "c", Integer.parseInt(kv[1]));
      } else if ("saddle".equals(kv[0]) && entity instanceof wh pig) {
        pig.a(Integer.parseInt(kv[1]) != 0);
      } else if ("tamed".equals(kv[0]) && entity instanceof gi wolf) {
        wolf.d(Integer.parseInt(kv[1]) != 0);
      } else if ("sitting".equals(kv[0]) && entity instanceof gi wolf) {
        wolf.b(Integer.parseInt(kv[1]) != 0);
      } else if ("angry".equals(kv[0]) && entity instanceof gi wolf) {
        wolf.c(Integer.parseInt(kv[1]) != 0);
      } else if ("owner".equals(kv[0]) && entity instanceof gi wolf) {
        wolf.a(kv[1]);
      } else if ("health".equals(kv[0]) && entity instanceof ls living) {
        int hp = Integer.parseInt(kv[1]);
        living.Y = hp;
        living.Z = hp;
        if (living instanceof gi wolf) {
          ud dw = (ud) RenderReflect.get(wolf, sn.class, "bD");
          dw.b(18, Integer.valueOf(hp));
        }
      } else if ("airborne".equals(kv[0])) {
        airborne = Integer.parseInt(kv[1]) != 0;
      }
    }
    return airborne;
  }

  private static void freezePose(sn entity, float yaw, float pitch, boolean airborne) {
    entity.aP = 0.0D;
    entity.aQ = 0.0D;
    entity.aR = 0.0D;
    entity.aJ = entity.aM;
    entity.aK = entity.aN;
    entity.aL = entity.aO;
    entity.bl = entity.aM;
    entity.bm = entity.aN;
    entity.bn = entity.aO;
    entity.aS = yaw;
    entity.aU = yaw;
    entity.aT = pitch;
    entity.aV = pitch;
    entity.aX = !airborne;
    entity.bt = 0;
    if (entity instanceof ls living) {
      living.H = yaw;
      living.I = yaw;
    }
  }
}
