import java.util.HashMap;
import java.util.Map;
import net.minecraft.src.Block;
import net.minecraft.src.Container;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.ItemInWorldManager;
import net.minecraft.src.ItemStack;
import net.minecraft.src.NetHandler;
import net.minecraft.src.NetLoginHandler;
import net.minecraft.src.NetServerHandler;
import net.minecraft.src.NetworkListenThread;
import net.minecraft.src.Slot;

/**
 * Mapped half of the twin's players: the idle anchor, the socketless client logins, the
 * EntityPlayerMP behind each connection and the server-side player state read for the trace.
 */
final class MappedLockstepPlayers {
  private final MappedLockstepWorlds worlds;
  private final Map<LockstepConnection, MappedLockstepConnection> connections = new HashMap<>();
  private EntityPlayerMP actor;
  private LockstepConnection actorConnection;

  MappedLockstepPlayers(MappedLockstepWorlds worlds) {
    this.worlds = worlds;
  }

  int anchor(double x, double y, double z) {
    actor().setLocationAndAngles(x, y, z, 0F, 0F);
    worlds.server.configManager.playerLoggedIn(actor);
    return actor.entityId;
  }

  /** The idle player: logged in as the anchor, or detached when the script has no anchor. */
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

  /** The player the world inputs act through: the anchor, or the actor connection's player. */
  EntityPlayerMP acting() {
    return actorConnection == null ? actor() : playerOf(actorConnection);
  }

  void connect(LockstepConnection connection, boolean op) {
    if (op)
      worlds.server.configManager.opPlayer(connection.name);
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

  LockstepGame.PlayerView player(LockstepConnection connection) {
    EntityPlayerMP player = playerOf(connection);
    if (player == null)
      return null;
    NetServerHandler handler = (NetServerHandler) connections.get(connection).handler();
    LockstepGame.PlayerView view = new LockstepGame.PlayerView();
    view.entityId = player.entityId;
    view.dimension = player.dimension;
    view.health = player.health;
    view.slot = player.inventory.currentItem;
    view.window = player.currentCraftingInventory.windowId;
    view.air = player.air;
    view.fire = player.fire;
    view.x = player.posX;
    view.y = player.posY;
    view.z = player.posZ;
    view.yaw = player.rotationYaw;
    view.pitch = player.rotationPitch;
    view.ground = player.onGround;
    view.sleeping = player.func_22057_E();
    view.dead = player.isDead;
    view.moved = (Boolean) LockstepSeeds.read(handler, NetServerHandler.class, "hasMoved");
    view.closed = handler.connectionClosed;
    view.inventory = new int[40][];
    for (int index = 0; index < 36; index++)
      view.inventory[index] = stack(player.inventory.mainInventory[index]);
    for (int index = 0; index < 4; index++)
      view.inventory[36 + index] = stack(player.inventory.armorInventory[index]);
    Container container = player.currentCraftingInventory;
    view.container = new int[container.inventorySlots.size()][];
    for (int index = 0; index < view.container.length; index++)
      view.container[index] = stack(((Slot) container.inventorySlots.get(index)).getStack());
    view.cursor = stack(player.inventory.getItemStack());
    return view;
  }

  private static int[] stack(ItemStack stack) {
    return stack == null ? null : new int[] {stack.itemID, stack.stackSize, stack.getItemDamage()};
  }

  int[] containerSlot(LockstepConnection connection, int slot) {
    EntityPlayerMP player = playerOf(connection);
    if (player == null || slot < 0 || slot >= player.currentCraftingInventory.inventorySlots.size())
      return null;
    return stack(((Slot) player.currentCraftingInventory.inventorySlots.get(slot)).getStack());
  }

  boolean teleport(LockstepConnection connection, double x, double y, double z) {
    EntityPlayerMP player = playerOf(connection);
    if (player == null)
      return false;
    ((NetServerHandler) connections.get(connection).handler()).teleportTo(x, y, z, player.rotationYaw,
        player.rotationPitch);
    return true;
  }

  int[] heldItem(LockstepConnection connection) {
    EntityPlayerMP player = playerOf(connection);
    return player == null ? null : stack(player.inventory.getCurrentItem());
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
