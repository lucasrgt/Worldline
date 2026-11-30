import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.src.DataWatcher;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityArrow;
import net.minecraft.src.EntityBoat;
import net.minecraft.src.EntityItem;
import net.minecraft.src.EntityList;
import net.minecraft.src.EntityLiving;
import net.minecraft.src.EntityMinecart;
import net.minecraft.src.EntityOtherPlayerMP;
import net.minecraft.src.EntityPainting;
import net.minecraft.src.EntityPig;
import net.minecraft.src.EntityPlayerSP;
import net.minecraft.src.EntitySheep;
import net.minecraft.src.EntitySlime;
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
    if (scene.playerInWorld) {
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
    return tracked;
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
      if ("color".equals(kv[0]) && entity instanceof EntitySheep sheep) {
        sheep.setFleeceColor(Integer.parseInt(kv[1]));
      } else if ("sheared".equals(kv[0]) && entity instanceof EntitySheep sheep) {
        sheep.setSheared(Integer.parseInt(kv[1]) != 0);
      } else if ("size".equals(kv[0]) && entity instanceof EntitySlime slime) {
        slime.setSlimeSize(Integer.parseInt(kv[1]));
      } else if ("jump_delay".equals(kv[0]) && entity instanceof EntitySlime slime) {
        RenderReflect.setInt(slime, EntitySlime.class, "slimeJumpDelay", Integer.parseInt(kv[1]));
      } else if ("saddle".equals(kv[0]) && entity instanceof EntityPig pig) {
        pig.setSaddled(Integer.parseInt(kv[1]) != 0);
      } else if ("tamed".equals(kv[0]) && entity instanceof EntityWolf wolf) {
        wolf.setWolfTamed(Integer.parseInt(kv[1]) != 0);
      } else if ("sitting".equals(kv[0]) && entity instanceof EntityWolf wolf) {
        wolf.setWolfSitting(Integer.parseInt(kv[1]) != 0);
      } else if ("angry".equals(kv[0]) && entity instanceof EntityWolf wolf) {
        wolf.setWolfAngry(Integer.parseInt(kv[1]) != 0);
      } else if ("owner".equals(kv[0]) && entity instanceof EntityWolf wolf) {
        wolf.setWolfOwner(kv[1]);
      } else if ("health".equals(kv[0]) && entity instanceof EntityLiving living) {
        int hp = Integer.parseInt(kv[1]);
        living.health = hp;
        living.prevHealth = hp;
        if (living instanceof EntityWolf wolf) {
          DataWatcher dw = (DataWatcher) RenderReflect.get(wolf, Entity.class, "dataWatcher");
          dw.updateObject(18, Integer.valueOf(hp));
        }
      } else if ("airborne".equals(kv[0])) {
        airborne = Integer.parseInt(kv[1]) != 0;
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
    if (entity instanceof EntityLiving living) {
      living.renderYawOffset = yaw;
      living.prevRenderYawOffset = yaw;
    }
  }
}
