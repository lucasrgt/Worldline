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
    if (scene.hurtTime > 0) {
      player.aa = scene.hurtTime;
      player.ab = 10;
      player.ac = scene.attackedYaw;
    }
    if (scene.walkBobAmp != 0.0F || scene.walkBobDist != 0.0F) {
      player.bj = scene.walkBobDist;
      player.bi = scene.walkBobDist;
      player.h = scene.walkBobAmp;
      player.i = scene.walkBobAmp;
    }
    if (scene.playerFire > 0) {
      player.bv = scene.playerFire;
    }
    if (scene.portalTime > 0.0F) {
      player.B = scene.portalTime;
      player.C = scene.portalTime;
    }
    if (scene.sleeping) {
      RenderReflect.setBoolean(player, gs.class, "u", true);
      RenderReflect.setInt(player, gs.class, "a", scene.sleepTimer);
      player.v = new br(scene.sleepX, scene.sleepY, scene.sleepZ);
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
    if (scene.thirdPerson) {
      world.b(player);
    } else if (scene.playerInWorld) {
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
    spawnExtras(world, scene);
    return tracked;
  }

  private static void spawnExtras(fd world, RenderScene scene) {
    for (RenderScene.TntOp op : scene.tnts) {
      qw tnt = new qw(world, op.x(), op.y(), op.z());
      tnt.a = op.fuse();
      freezePose(tnt, 0.0F, 0.0F, false);
      world.b(tnt);
    }
    for (RenderScene.FallingOp op : scene.fallings) {
      ju sand = new ju(world, op.x(), op.y(), op.z(), op.blockId());
      freezePose(sand, 0.0F, 0.0F, false);
      world.b(sand);
    }
    for (RenderScene.ProjectileOp op : scene.projectiles) {
      switch (op.kind()) {
        case "snowball":
          by ball = new by(world, op.x(), op.y(), op.z());
          freezePose(ball, 0.0F, 0.0F, false);
          world.b(ball);
          break;
        case "fireball":
          cf fire = new cf(world, op.x(), op.y(), op.z(), 0.0, 0.0, 0.0);
          freezePose(fire, 0.0F, 0.0F, false);
          world.b(fire);
          break;
        case "lightning":
          c bolt = new c(world, op.x(), op.y(), op.z());
          bolt.a = 12345L;
          world.a(bolt);
          break;
        default:
          throw new IllegalArgumentException("unknown projectile: " + op.kind());
      }
    }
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
      String k = kv[0];
      String v = kv[1];
      if ("color".equals(k) && entity instanceof dl) {
        ((dl) entity).e_(Integer.parseInt(v));
      } else if ("sheared".equals(k) && entity instanceof dl) {
        ((dl) entity).a(Integer.parseInt(v) != 0);
      } else if ("size".equals(k) && entity instanceof uw) {
        ((uw) entity).e(Integer.parseInt(v));
      } else if ("saddle".equals(k) && entity instanceof wh) {
        ((wh) entity).a(Integer.parseInt(v) != 0);
      } else if ("tamed".equals(k) && entity instanceof gi) {
        ((gi) entity).d(Integer.parseInt(v) != 0);
      } else if ("sitting".equals(k) && entity instanceof gi) {
        ((gi) entity).b(Integer.parseInt(v) != 0);
      } else if ("angry".equals(k) && entity instanceof gi) {
        ((gi) entity).c(Integer.parseInt(v) != 0);
      } else if ("hurt".equals(k) && entity instanceof ls) {
        ls living = (ls) entity;
        living.aa = Integer.parseInt(v);
        living.ab = 10;
      } else if ("death".equals(k) && entity instanceof ls) {
        ((ls) entity).ad = Integer.parseInt(v);
      } else if ("powered".equals(k) && entity instanceof gb) {
        ((gb) entity).ad().b(17, Byte.valueOf((byte) Integer.parseInt(v)));
      } else if ("ignited".equals(k) && entity instanceof gb) {
        int t = Integer.parseInt(v);
        RenderReflect.setInt(entity, gb.class, "a", t);
        RenderReflect.setInt(entity, gb.class, "b", t);
      } else if ("flap".equals(k) && entity instanceof ww) {
        ww chicken = (ww) entity;
        float angle = Float.parseFloat(v);
        chicken.b = angle;
        chicken.g = angle;
        chicken.c = 1.0F;
        chicken.f = 1.0F;
      } else if ("swing".equals(k) && entity instanceof ls) {
        ls living = (ls) entity;
        String[] pair = v.split("/");
        living.am = Float.parseFloat(pair[0]);
        float amp = pair.length > 1 ? Float.parseFloat(pair[1]) : 0.8F;
        living.al = amp;
        living.ak = amp;
      } else if ("jump_delay".equals(k) && entity instanceof uw) {
        RenderReflect.setInt(entity, uw.class, "c", Integer.parseInt(v));
      } else if ("owner".equals(k) && entity instanceof gi) {
        ((gi) entity).a(v);
      } else if ("health".equals(k) && entity instanceof ls) {
        ls living = (ls) entity;
        int hp = Integer.parseInt(v);
        living.Y = hp;
        living.Z = hp;
        if (living instanceof gi) {
          ud dw = (ud) RenderReflect.get(living, sn.class, "bD");
          dw.b(18, Integer.valueOf(hp));
        }
      } else if ("airborne".equals(k)) {
        airborne = Integer.parseInt(v) != 0;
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
    if (entity instanceof ls) {
      ls living = (ls) entity;
      living.H = yaw;
      living.I = yaw;
    }
  }
}
