import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.src.DataWatcher;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityArrow;
import net.minecraft.src.EntityBoat;
import net.minecraft.src.EntityChicken;
import net.minecraft.src.EntityCreeper;
import net.minecraft.src.EntityFallingSand;
import net.minecraft.src.EntityFireball;
import net.minecraft.src.EntityItem;
import net.minecraft.src.EntityLightningBolt;
import net.minecraft.src.EntityList;
import net.minecraft.src.EntityLiving;
import net.minecraft.src.EntityMinecart;
import net.minecraft.src.EntityOtherPlayerMP;
import net.minecraft.src.EntityPainting;
import net.minecraft.src.EntityPig;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.EntityPlayerSP;
import net.minecraft.src.EntitySheep;
import net.minecraft.src.EntitySlime;
import net.minecraft.src.EntitySnowball;
import net.minecraft.src.EntityTNTPrimed;
import net.minecraft.src.EntityWolf;
import net.minecraft.src.ItemStack;
import net.minecraft.src.MovementInputFromOptions;
import net.minecraft.src.World;

/** Mapped-twin player, inventory, and showcase entity setup. */
final class MappedRenderEntities {
  private MappedRenderEntities() {
  }

  static void setupPlayer(Minecraft mc, World world, RenderScene scene) {
    int dim = "nether".equals(scene.worldMode) ? -1 : 0;
    EntityPlayerSP player = new EntityPlayerSP(mc, world, mc.session, dim);
    player.skinUrl = null;
    player.playerCloakUrl = null;
    player.movementInput = new MovementInputFromOptions(mc.gameSettings);
    double y = scene.camY;
    if (scene.camYRelative) {
      int gx = (int) Math.floor(scene.camX);
      int gz = (int) Math.floor(scene.camZ);
      y = world.getHeightValue(gx, gz) + scene.camY;
    }
    player.setLocationAndAngles(scene.camX, y, scene.camZ, scene.yaw, scene.pitch);
    freezePose(player, scene.yaw, scene.pitch, false);
    player.health = scene.health;
    player.prevHealth = scene.health;
    player.air = scene.air;
    if (scene.health <= 0) {
      player.deathTime = 10;
    }
    if (scene.hurtTime > 0) {
      player.hurtTime = scene.hurtTime;
      player.maxHurtTime = 10;
      player.attackedAtYaw = scene.attackedYaw;
    }
    if (scene.walkBobAmp != 0.0F || scene.walkBobDist != 0.0F) {
      player.distanceWalkedModified = scene.walkBobDist;
      player.prevDistanceWalkedModified = scene.walkBobDist;
      player.field_775_e = scene.walkBobAmp;
      player.field_774_f = scene.walkBobAmp;
    }
    if (scene.playerFire > 0) {
      player.fire = scene.playerFire;
    }
    if (scene.portalTime > 0.0F) {
      player.timeInPortal = scene.portalTime;
      player.prevTimeInPortal = scene.portalTime;
    }
    if (scene.sleeping) {
      RenderReflect.setBoolean(player, EntityPlayer.class, "sleeping", true);
      RenderReflect.setInt(player, EntityPlayer.class, "sleepTimer", scene.sleepTimer);
      player.bedChunkCoordinates = new ChunkCoordinates(scene.sleepX, scene.sleepY, scene.sleepZ);
    }
    for (int i = 0; i < 4; i++) {
      int itemId = scene.armor[i];
      if (itemId > 0) {
        player.inventory.armorInventory[3 - i] = new ItemStack(itemId, 1, 0);
      }
    }
    for (RenderScene.SlotItem item : scene.hotbar) {
      player.inventory.mainInventory[item.slot()] =
          new ItemStack(item.itemId(), item.count(), item.damage());
    }
    for (RenderScene.SlotItem item : scene.inventory) {
      player.inventory.mainInventory[item.slot()] =
          new ItemStack(item.itemId(), item.count(), item.damage());
    }
    player.inventory.currentItem = scene.heldSlot;
    mc.thePlayer = player;
    mc.renderViewEntity = player;
    if (scene.thirdPerson) {
      world.entityJoinedWorld(player);
    } else if (scene.playerInWorld) {
      RenderReflect.addToList(world.playerEntities, player);
    }
  }

  static List<Entity> spawnAll(World world, RenderScene scene) {
    List<Entity> tracked = new ArrayList<>();
    for (RenderScene.MobOp op : scene.mobs) {
      Entity entity = EntityList.createEntityInWorld(op.type(), world);
      if (entity == null) {
        throw new IllegalArgumentException("unknown mob type: " + op.type());
      }
      boolean airborne = applyMobExtra(entity, op.extra());
      entity.setLocationAndAngles(op.x(), op.y(), op.z(), op.yaw(), 0.0F);
      freezePose(entity, op.yaw(), 0.0F, airborne);
      world.entityJoinedWorld(entity);
      tracked.add(entity);
    }
    for (RenderScene.OtherPlayerOp op : scene.otherPlayers) {
      EntityOtherPlayerMP other = new EntityOtherPlayerMP(world, op.username());
      other.skinUrl = null;
      other.playerCloakUrl = null;
      other.cloakUrl = null;
      if (op.heldId() > 0) {
        other.outfitWithItem(0, op.heldId(), 0);
      }
      other.setLocationAndAngles(op.x(), op.y(), op.z(), op.yaw(), 0.0F);
      freezePose(other, op.yaw(), 0.0F, false);
      world.entityJoinedWorld(other);
      tracked.add(other);
    }
    for (RenderScene.DropOp op : scene.drops) {
      ItemStack stack = new ItemStack(op.itemId(), op.count(), op.damage());
      EntityItem drop = new EntityItem(world, op.x(), op.y(), op.z(), stack);
      drop.age = 0;
      drop.delayBeforeCanPickup = 10;
      drop.field_804_d = 0.0F;
      freezePose(drop, 0.0F, 0.0F, false);
      world.entityJoinedWorld(drop);
    }
    for (RenderScene.MinecartOp op : scene.minecarts) {
      EntityMinecart cart = new EntityMinecart(world, op.x(), op.y(), op.z(), op.type());
      freezePose(cart, op.yaw(), 0.0F, false);
      world.entityJoinedWorld(cart);
    }
    for (RenderScene.BoatOp op : scene.boats) {
      EntityBoat boat = new EntityBoat(world, op.x(), op.y(), op.z());
      freezePose(boat, op.yaw(), 0.0F, false);
      world.entityJoinedWorld(boat);
    }
    for (RenderScene.ArrowOp op : scene.arrows) {
      EntityArrow arrow = new EntityArrow(world, op.x(), op.y(), op.z());
      freezePose(arrow, op.yaw(), op.pitch(), false);
      world.entityJoinedWorld(arrow);
    }
    for (RenderScene.PaintingOp op : scene.paintings) {
      EntityPainting painting =
          new EntityPainting(world, op.x(), op.y(), op.z(), op.direction(), op.title());
      freezePose(painting, painting.rotationYaw, 0.0F, false);
      world.entityJoinedWorld(painting);
    }
    spawnExtras(world, scene);
    return tracked;
  }

  private static void spawnExtras(World world, RenderScene scene) {
    for (RenderScene.TntOp op : scene.tnts) {
      EntityTNTPrimed tnt = new EntityTNTPrimed(world, op.x(), op.y(), op.z());
      tnt.fuse = op.fuse();
      freezePose(tnt, 0.0F, 0.0F, false);
      world.entityJoinedWorld(tnt);
    }
    for (RenderScene.FallingOp op : scene.fallings) {
      EntityFallingSand sand = new EntityFallingSand(world, op.x(), op.y(), op.z(), op.blockId());
      freezePose(sand, 0.0F, 0.0F, false);
      world.entityJoinedWorld(sand);
    }
    for (RenderScene.ProjectileOp op : scene.projectiles) {
      switch (op.kind()) {
        case "snowball":
          EntitySnowball ball = new EntitySnowball(world, op.x(), op.y(), op.z());
          freezePose(ball, 0.0F, 0.0F, false);
          world.entityJoinedWorld(ball);
          break;
        case "fireball":
          EntityFireball fire = new EntityFireball(world, op.x(), op.y(), op.z(), 0.0, 0.0, 0.0);
          freezePose(fire, 0.0F, 0.0F, false);
          world.entityJoinedWorld(fire);
          break;
        case "lightning":
          EntityLightningBolt bolt = new EntityLightningBolt(world, op.x(), op.y(), op.z());
          bolt.field_27029_a = 12345L;
          world.addWeatherEffect(bolt);
          break;
        default:
          throw new IllegalArgumentException("unknown projectile: " + op.kind());
      }
    }
  }

  private static boolean applyMobExtra(Entity entity, String extra) {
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
      if ("color".equals(k) && entity instanceof EntitySheep) {
        ((EntitySheep) entity).setFleeceColor(Integer.parseInt(v));
      } else if ("sheared".equals(k) && entity instanceof EntitySheep) {
        ((EntitySheep) entity).setSheared(Integer.parseInt(v) != 0);
      } else if ("size".equals(k) && entity instanceof EntitySlime) {
        ((EntitySlime) entity).setSlimeSize(Integer.parseInt(v));
      } else if ("saddle".equals(k) && entity instanceof EntityPig) {
        ((EntityPig) entity).setSaddled(Integer.parseInt(v) != 0);
      } else if ("tamed".equals(k) && entity instanceof EntityWolf) {
        ((EntityWolf) entity).setWolfTamed(Integer.parseInt(v) != 0);
      } else if ("sitting".equals(k) && entity instanceof EntityWolf) {
        ((EntityWolf) entity).setWolfSitting(Integer.parseInt(v) != 0);
      } else if ("angry".equals(k) && entity instanceof EntityWolf) {
        ((EntityWolf) entity).setWolfAngry(Integer.parseInt(v) != 0);
      } else if ("hurt".equals(k) && entity instanceof EntityLiving) {
        EntityLiving living = (EntityLiving) entity;
        living.hurtTime = Integer.parseInt(v);
        living.maxHurtTime = 10;
      } else if ("death".equals(k) && entity instanceof EntityLiving) {
        ((EntityLiving) entity).deathTime = Integer.parseInt(v);
      } else if ("powered".equals(k) && entity instanceof EntityCreeper) {
        ((EntityCreeper) entity).getDataWatcher()
            .updateObject(17, Byte.valueOf((byte) Integer.parseInt(v)));
      } else if ("ignited".equals(k) && entity instanceof EntityCreeper) {
        int t = Integer.parseInt(v);
        RenderReflect.setInt(entity, EntityCreeper.class, "timeSinceIgnited", t);
        RenderReflect.setInt(entity, EntityCreeper.class, "lastActiveTime", t);
      } else if ("flap".equals(k) && entity instanceof EntityChicken) {
        EntityChicken chicken = (EntityChicken) entity;
        float angle = Float.parseFloat(v);
        chicken.field_752_b = angle;
        chicken.field_756_e = angle;
        chicken.destPos = 1.0F;
        chicken.field_757_d = 1.0F;
      } else if ("swing".equals(k) && entity instanceof EntityLiving) {
        EntityLiving living = (EntityLiving) entity;
        String[] pair = v.split("/");
        living.field_703_S = Float.parseFloat(pair[0]);
        float amp = pair.length > 1 ? Float.parseFloat(pair[1]) : 0.8F;
        living.field_704_R = amp;
        living.field_705_Q = amp;
      } else if ("jump_delay".equals(k) && entity instanceof EntitySlime) {
        RenderReflect.setInt(entity, EntitySlime.class, "slimeJumpDelay", Integer.parseInt(v));
      } else if ("owner".equals(k) && entity instanceof EntityWolf) {
        ((EntityWolf) entity).setWolfOwner(v);
      } else if ("health".equals(k) && entity instanceof EntityLiving) {
        EntityLiving living = (EntityLiving) entity;
        int hp = Integer.parseInt(v);
        living.health = hp;
        living.prevHealth = hp;
        if (living instanceof EntityWolf) {
          DataWatcher dw = (DataWatcher) RenderReflect.get(living, Entity.class, "dataWatcher");
          dw.updateObject(18, Integer.valueOf(hp));
        }
      } else if ("airborne".equals(k)) {
        airborne = Integer.parseInt(v) != 0;
      }
    }
    return airborne;
  }

  private static void freezePose(Entity entity, float yaw, float pitch, boolean airborne) {
    entity.motionX = 0.0D;
    entity.motionY = 0.0D;
    entity.motionZ = 0.0D;
    entity.prevPosX = entity.posX;
    entity.prevPosY = entity.posY;
    entity.prevPosZ = entity.posZ;
    entity.lastTickPosX = entity.posX;
    entity.lastTickPosY = entity.posY;
    entity.lastTickPosZ = entity.posZ;
    entity.rotationYaw = yaw;
    entity.prevRotationYaw = yaw;
    entity.rotationPitch = pitch;
    entity.prevRotationPitch = pitch;
    entity.onGround = !airborne;
    entity.ticksExisted = 0;
    if (entity instanceof EntityLiving) {
      EntityLiving living = (EntityLiving) entity;
      living.renderYawOffset = yaw;
      living.prevRenderYawOffset = yaw;
    }
  }
}
