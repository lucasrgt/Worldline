import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;
import net.minecraft.src.Block;
import net.minecraft.src.Chunk;
import net.minecraft.src.ChunkProviderServer;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityFallingSand;
import net.minecraft.src.EntityItem;
import net.minecraft.src.EntityList;
import net.minecraft.src.EntityLiving;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.EntityPotion;
import net.minecraft.src.EntityTNTPrimed;
import net.minecraft.src.EntityXPOrb;
import net.minecraft.src.ExtendedBlockStorage;
import net.minecraft.src.NextTickListEntry;
import net.minecraft.src.PotionEffect;
import net.minecraft.src.World;

/** Mapped 1.2.5 observation sinks: pending ticks, Anvil chunks, entities and Random roles. */
final class MappedLockstepSinks {
  private final MappedLockstepWorlds worlds;
  private final MappedLockstepRegistry registry;

  MappedLockstepSinks(MappedLockstepWorlds worlds, MappedLockstepRegistry registry) {
    this.worlds = worlds;
    this.registry = registry;
  }

  void pending(LockstepGame.PendingSink sink) {
    for (Object value : (TreeSet<?>) LockstepSeeds.read(worlds.world, World.class, "scheduledTickTreeSet")) {
      NextTickListEntry entry = (NextTickListEntry) value;
      sink.tick(entry.xCoord, entry.yCoord, entry.zCoord, entry.blockID, entry.scheduledTime);
    }
  }

  void anvilChunks(LockstepGame.AnvilChunkSink sink) {
    boolean hasNoSky = worlds.world.worldProvider.hasNoSky;
    for (Object value : (List<?>) LockstepSeeds.read(worlds.world.chunkProviderServer,
        ChunkProviderServer.class, "field_727_f")) {
      Chunk chunk = (Chunk) value;
      ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
      byte[][] blocks = new byte[16][], meta = new byte[16][], sky = new byte[16][], light = new byte[16][];
      for (int sy = 0; sy < 16; sy++) {
        ExtendedBlockStorage section = sections[sy];
        if (section == null)
          continue;
        blocks[sy] = section.func_48590_g();
        meta[sy] = section.func_48594_i().data;
        sky[sy] = section.getSkylightArray().data;
        light[sy] = section.getBlocklightArray().data;
      }
      sink.chunk(chunk.xPosition, chunk.zPosition, blocks, meta, sky, light, chunk.getBiomeArray(), hasNoSky);
    }
  }

  void entities(LockstepGame.EntitySink sink) {
    for (Object value : worlds.world.loadedEntityList) {
      Entity entity = (Entity) value;
      double[] position = {entity.posX, entity.posY, entity.posZ, entity.motionX, entity.motionY,
          entity.motionZ};
      sink.entity(entity.entityId, name(entity), position, entity.rotationYaw, entity.rotationPitch,
          entity.onGround, entity.isDead,
          ((Float) LockstepSeeds.read(entity, Entity.class, "fallDistance")).floatValue(),
          LockstepSeeds.readInt(entity, Entity.class, "fire"), extra(entity),
          (Random) LockstepSeeds.read(entity, Entity.class, "rand"), entity);
    }
  }

  static String name(Entity entity) {
    String name = EntityList.getEntityString(entity);
    return name != null ? name : entity instanceof EntityPlayer ? "Player" : "?";
  }

  private String extra(Entity entity) {
    if (entity instanceof EntityItem) {
      EntityItem item = (EntityItem) entity;
      String nbt = item.item.stackTagCompound == null ? ""
          : "#" + LockstepNbt.hash(item.item.stackTagCompound, registry);
      return "item=" + item.item.itemID + ":" + item.item.stackSize + ":" + item.item.getItemDamage()
          + nbt + ",age=" + item.age + ",pickup=" + item.delayBeforeCanPickup;
    }
    if (entity instanceof EntityXPOrb) {
      EntityXPOrb orb = (EntityXPOrb) entity;
      return "xp=" + orb.getXpValue() + ",age=" + orb.xpOrbAge;
    }
    if (entity instanceof EntityPotion)
      return "potion=" + ((EntityPotion) entity).getPotionDamage();
    if (entity instanceof EntityFallingSand)
      return "block=" + ((EntityFallingSand) entity).blockID + ",fall="
          + ((EntityFallingSand) entity).fallTime;
    if (entity instanceof EntityTNTPrimed)
      return "fuse=" + ((EntityTNTPrimed) entity).fuse;
    if (entity instanceof EntityLiving) {
      EntityLiving living = (EntityLiving) entity;
      String fx = potions(living);
      return "hp=" + living.getHealth() + (fx.equals("-") ? "" : ",fx=" + fx);
    }
    return "-";
  }

  static String potions(EntityLiving living) {
    Map<?, ?> map = (Map<?, ?>) LockstepSeeds.read(living, EntityLiving.class, "activePotionsMap");
    if (map == null || map.isEmpty())
      return "-";
    TreeMap<Integer, PotionEffect> sorted = new TreeMap<>();
    for (Object value : map.values()) {
      PotionEffect effect = (PotionEffect) value;
      sorted.put(effect.getPotionID(), effect);
    }
    StringBuilder text = new StringBuilder();
    for (PotionEffect effect : sorted.values()) {
      if (text.length() > 0)
        text.append(',');
      text.append(effect.getPotionID()).append(':').append(effect.getAmplifier()).append(':')
          .append(effect.getDuration());
    }
    return text.toString();
  }

  Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<>();
    roles.put("net/minecraft/src/World", "world");
    roles.put("net/minecraft/src/Entity", "entity");
    roles.put("net/minecraft/src/BlockChest", "block");
    roles.put("net/minecraft/src/BlockFurnace", "block");
    roles.put("net/minecraft/src/BlockDispenser", "block");
    roles.put("net/minecraft/src/BlockBrewingStand", "block");
    roles.put("net/minecraft/src/Item", "item");
    roles.put("net/minecraft/src/TileEntityDispenser", "tile");
    roles.put("net/minecraft/src/Explosion", "explosion");
    roles.put("net/minecraft/src/ContainerEnchantment", "enchant-table");
    roles.put("net/minecraft/src/EnchantmentHelper", "enchant-helper");
    roles.put("net/minecraft/src/NetServerHandler", "keepalive");
    return roles;
  }

  int entityId(Object entity) {
    return ((Entity) entity).entityId;
  }

  int blockId(Object block) {
    return ((Block) block).blockID;
  }
}
