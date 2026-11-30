import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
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
import net.minecraft.src.EntityTNTPrimed;
import net.minecraft.src.NextTickListEntry;
import net.minecraft.src.World;

/**
 * Mapped half of the twin's observation: feeds the observer the selected world's scheduled ticks,
 * loaded chunks and entities, and names the seeded Random sites and the ids it reports.
 */
final class MappedLockstepSinks {
  private final MappedLockstepWorlds worlds;

  MappedLockstepSinks(MappedLockstepWorlds worlds) {
    this.worlds = worlds;
  }

  void pending(LockstepGame.PendingSink sink) {
    for (Object value : (TreeSet<?>) LockstepSeeds.read(worlds.world, World.class, "scheduledTickTreeSet")) {
      NextTickListEntry entry = (NextTickListEntry) value;
      sink.tick(entry.xCoord, entry.yCoord, entry.zCoord, entry.blockID, entry.scheduledTime);
    }
  }

  void chunks(LockstepGame.ChunkSink sink) {
    for (Object value : (List<?>) LockstepSeeds.read(worlds.world.chunkProviderServer,
        ChunkProviderServer.class, "field_727_f")) {
      Chunk chunk = (Chunk) value;
      sink.chunk(chunk.xPosition, chunk.zPosition, chunk.blocks, chunk.data.data,
          chunk.skylightMap.data, chunk.blocklightMap.data);
    }
  }

  void entities(LockstepGame.EntitySink sink) {
    for (Object value : worlds.world.loadedEntityList) {
      Entity entity = (Entity) value;
      double[] position = {entity.posX, entity.posY, entity.posZ, entity.motionX, entity.motionY,
          entity.motionZ};
      sink.entity(entity.entityId, name(entity), position,
          entity.rotationYaw, entity.rotationPitch, entity.onGround, entity.isDead,
          ((Float) LockstepSeeds.read(entity, Entity.class, "fallDistance")).floatValue(),
          entity.fire, extra(entity), (Random) LockstepSeeds.read(entity, Entity.class, "rand"), entity);
    }
  }

  static String name(Entity entity) {
    String name = EntityList.getEntityString(entity);
    return name != null ? name : entity instanceof EntityPlayer ? "Player" : "?";
  }

  private static String extra(Entity entity) {
    if (entity instanceof EntityItem) {
      EntityItem item = (EntityItem) entity;
      return "item=" + item.item.itemID + ":" + item.item.stackSize + ":" + item.item.getItemDamage()
          + ",age=" + item.age + ",pickup=" + item.delayBeforeCanPickup;
    }
    if (entity instanceof EntityFallingSand)
      return "block=" + ((EntityFallingSand) entity).blockID + ",fall=" + ((EntityFallingSand) entity).fallTime;
    if (entity instanceof EntityTNTPrimed)
      return "fuse=" + ((EntityTNTPrimed) entity).fuse;
    if (entity instanceof EntityLiving)
      return "hp=" + ((EntityLiving) entity).health;
    return "-";
  }

  Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<>();
    roles.put("net/minecraft/src/World", "world");
    roles.put("net/minecraft/src/Entity", "entity");
    roles.put("net/minecraft/src/BlockChest", "block");
    roles.put("net/minecraft/src/BlockFurnace", "block");
    roles.put("net/minecraft/src/BlockDispenser", "block");
    roles.put("net/minecraft/src/Item", "item");
    roles.put("net/minecraft/src/TileEntityDispenser", "tile");
    roles.put("net/minecraft/src/Explosion", "explosion");
    return roles;
  }

  int entityId(Object entity) {
    return ((Entity) entity).entityId;
  }

  int blockId(Object block) {
    return ((Block) block).blockID;
  }
}
