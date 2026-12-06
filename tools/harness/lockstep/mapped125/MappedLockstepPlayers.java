import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.src.Block;
import net.minecraft.src.CompressedStreamTools;
import net.minecraft.src.Container;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.FoodStats;
import net.minecraft.src.ItemInWorldManager;
import net.minecraft.src.ItemStack;
import net.minecraft.src.NetHandler;
import net.minecraft.src.NetLoginHandler;
import net.minecraft.src.NetServerHandler;
import net.minecraft.src.NetworkListenThread;
import net.minecraft.src.Slot;

/** Mapped 1.2.5 players: logins, views (food, XP, potions, stack NBT) and container queries. */
final class MappedLockstepPlayers {
  private final MappedLockstepWorlds worlds;
  private final MappedLockstepRegistry registry;
  private final Map<LockstepConnection, MappedLockstepConnection> connections = new HashMap<>();
  private EntityPlayerMP actor;
  private LockstepConnection actorConnection;

  MappedLockstepPlayers(MappedLockstepWorlds worlds, MappedLockstepRegistry registry) {
    this.worlds = worlds;
    this.registry = registry;
  }

  int anchor(double x, double y, double z) {
    actor().setLocationAndAngles(x, y, z, 0F, 0F);
    worlds.server.configManager.playerLoggedIn(actor);
    return actor.entityId;
  }

  private EntityPlayerMP actor() {
    if (actor == null) {
      actor = new EntityPlayerMP(worlds.server, worlds.world, "anchor", new ItemInWorldManager(worlds.world));
      actor.playerNetServerHandler = MappedLockstepNet.create();
    }
    return actor;
  }

  void actor(LockstepConnection connection) {
    actorConnection = connection;
  }

  EntityPlayerMP acting() {
    return actorConnection == null ? actor() : playerOf(actorConnection);
  }

  void connect(LockstepConnection connection, boolean op) {
    if (op)
      worlds.server.configManager.addOp(connection.name);
    MappedLockstepConnection manager = MappedLockstepConnection.create(connection);
    NetLoginHandler login = LockstepSeeds.allocate(NetLoginHandler.class);
    LockstepSeeds.write(login, NetLoginHandler.class, "mcServer", worlds.server);
    LockstepSeeds.write(login, NetLoginHandler.class, "serverId", "");
    login.netManager = manager;
    manager.setNetHandler(login);
    manager.chunkDataSendCounter = 0;
    connections.put(connection, manager);
    LockstepSeeds.append(worlds.server.networkServer, NetworkListenThread.class, "pendingConnections", login);
  }

  EntityPlayerMP playerOf(LockstepConnection connection) {
    NetHandler handler = connections.get(connection).handler();
    if (!(handler instanceof NetServerHandler))
      return null;
    return (EntityPlayerMP) LockstepSeeds.read(handler, NetServerHandler.class, "playerEntity");
  }

  boolean teleport(LockstepConnection connection, double x, double y, double z) {
    EntityPlayerMP player = playerOf(connection);
    if (player == null)
      return false;
    ((NetServerHandler) connections.get(connection).handler()).teleportTo(x, y, z,
        player.rotationYaw, player.rotationPitch);
    return true;
  }

  LockstepGame.PlayerView player(LockstepConnection connection) {
    EntityPlayerMP player = playerOf(connection);
    if (player == null)
      return null;
    NetServerHandler handler = (NetServerHandler) connections.get(connection).handler();
    LockstepGame.PlayerView view = new LockstepGame.PlayerView();
    view.entityId = player.entityId;
    view.dimension = player.dimension;
    view.health = player.getHealth();
    view.slot = player.inventory.currentItem;
    view.window = player.craftingInventory.windowId;
    view.air = player.getAir();
    view.fire = LockstepSeeds.readInt(player, Entity.class, "fire");
    view.x = player.posX;
    view.y = player.posY;
    view.z = player.posZ;
    view.yaw = player.rotationYaw;
    view.pitch = player.rotationPitch;
    view.ground = player.onGround;
    view.sleeping = player.isPlayerSleeping();
    view.dead = player.isDead;
    view.moved = (Boolean) LockstepSeeds.read(handler, NetServerHandler.class, "hasMoved");
    view.closed = handler.connectionClosed;
    FoodStats food = (FoodStats) LockstepSeeds.read(player, EntityPlayer.class, "foodStats");
    view.food = food.getFoodLevel();
    view.saturation = food.getSaturationLevel();
    view.exhaustion = ((Float) LockstepSeeds.read(food, FoodStats.class, "foodExhaustionLevel")).floatValue();
    view.foodTimer = LockstepSeeds.readInt(food, FoodStats.class, "foodTimer");
    view.xpLevel = player.experienceLevel;
    view.xpTotal = player.experienceTotal;
    view.xp = player.experience;
    view.gamemode = player.itemInWorldManager.getGameType();
    view.sprinting = player.isSprinting();
    view.effects = MappedLockstepSinks.potions(player);
    view.inventory = new int[40][];
    view.inventoryNbt = new String[40];
    for (int index = 0; index < 36; index++) {
      ItemStack item = player.inventory.mainInventory[index];
      view.inventory[index] = stack(item);
      view.inventoryNbt[index] = nbtHash(item);
    }
    for (int index = 0; index < 4; index++) {
      ItemStack item = player.inventory.armorInventory[index];
      view.inventory[36 + index] = stack(item);
      view.inventoryNbt[36 + index] = nbtHash(item);
    }
    Container container = player.craftingInventory;
    view.container = new int[container.inventorySlots.size()][];
    view.containerNbt = new String[view.container.length];
    for (int index = 0; index < view.container.length; index++) {
      ItemStack item = ((Slot) container.inventorySlots.get(index)).getStack();
      view.container[index] = stack(item);
      view.containerNbt[index] = nbtHash(item);
    }
    ItemStack cursor = player.inventory.getItemStack();
    view.cursor = stack(cursor);
    view.cursorNbt = nbtHash(cursor);
    return view;
  }

  private String nbtHash(ItemStack stack) {
    return stack == null || stack.stackTagCompound == null ? null
        : LockstepNbt.hash(stack.stackTagCompound, registry);
  }

  private static int[] stack(ItemStack stack) {
    return stack == null ? null : new int[] {stack.itemID, stack.stackSize, stack.getItemDamage()};
  }

  int[] containerSlot(LockstepConnection connection, int slot) {
    ItemStack item = containerItem(connection, slot);
    return stack(item);
  }

  int[] heldItem(LockstepConnection connection) {
    EntityPlayerMP player = playerOf(connection);
    return player == null ? null : stack(player.inventory.getCurrentItem());
  }

  byte[] itemNbtWire(LockstepConnection connection, boolean held, int slot) {
    EntityPlayerMP player = playerOf(connection);
    if (player == null)
      return null;
    ItemStack item = held ? player.inventory.getCurrentItem() : containerItem(connection, slot);
    if (item == null || item.stackTagCompound == null)
      return null;
    try {
      return CompressedStreamTools.compress(item.stackTagCompound);
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  private ItemStack containerItem(LockstepConnection connection, int slot) {
    EntityPlayerMP player = playerOf(connection);
    if (player == null || slot < 0 || slot >= player.craftingInventory.inventorySlots.size())
      return null;
    return ((Slot) player.craftingInventory.inventorySlots.get(slot)).getStack();
  }

  float digStrength(LockstepConnection connection, int x, int y, int z) {
    EntityPlayerMP player = playerOf(connection);
    if (player == null)
      return 0F;
    int id = player.worldObj.getBlockId(x, y, z);
    return id == 0 ? 0F : Block.blocksList[id].blockStrength(player);
  }

  int nearestEntity(LockstepConnection connection, String type) {
    EntityPlayerMP player = playerOf(connection);
    if (player == null)
      return -1;
    Entity best = null;
    double distance = Double.MAX_VALUE;
    for (Object value : player.worldObj.loadedEntityList) {
      Entity entity = (Entity) value;
      if (entity == player || !type.equals("any") && !type.equals(MappedLockstepSinks.name(entity)))
        continue;
      double candidate = player.getDistanceSqToEntity(entity);
      if (candidate < distance) {
        distance = candidate;
        best = entity;
      }
    }
    return best == null ? -1 : best.entityId;
  }
}
