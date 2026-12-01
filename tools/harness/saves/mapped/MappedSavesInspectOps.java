import net.minecraft.server.MinecraftServer;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.IInventory;
import net.minecraft.src.ItemStack;
import net.minecraft.src.MapData;
import net.minecraft.src.TileEntity;
import net.minecraft.src.TileEntityChest;
import net.minecraft.src.TileEntityDispenser;
import net.minecraft.src.TileEntityFurnace;
import net.minecraft.src.TileEntityMobSpawner;
import net.minecraft.src.TileEntityNote;
import net.minecraft.src.TileEntityPiston;
import net.minecraft.src.TileEntityRecordPlayer;
import net.minecraft.src.TileEntitySign;
import net.minecraft.src.WorldServer;

/** Read-only state inspection helpers for the RetroMCP-mapped Beta 1.7.3 save twin. */
final class MappedSavesInspectOps {
  private MappedSavesInspectOps() {
  }

  static String inspectPlayer(MinecraftServer server, String username) {
    EntityPlayerMP p = server.configManager.getPlayerEntity(username);
    if (p == null) {
      return "missing";
    }
    boolean sleeping = SavesSeeds.readBoolean(p, EntityPlayer.class, "sleeping");
    int sleepTimer = SavesSeeds.readInt(p, EntityPlayer.class, "sleepTimer");
    ChunkCoordinates bed = p.getSpawnChunk();
    String bedStr = bed == null ? "none" : bed.posX + "," + bed.posY + "," + bed.posZ;
    return "dim=" + p.dimension + " health=" + p.health + " fire=" + p.fire + " air=" + p.air
        + " sleeping=" + sleeping + " sleepTimer=" + sleepTimer + " bed=" + bedStr;
  }

  static String inspectMap(WorldServer w, String mapName) {
    MapData data = (MapData) w.func_28103_a(MapData.class, mapName);
    if (data == null) {
      return "null";
    }
    return "dim=" + data.field_28162_d + " x=" + data.field_28164_b + " z=" + data.field_28163_c
        + " scale=" + data.field_28161_e + " fnv=" + SavesSeeds.fnv32(data.field_28160_f);
  }

  static String inspectTileEntity(WorldServer w, int x, int y, int z) {
    TileEntity te = w.getBlockTileEntity(x, y, z);
    if (te == null) {
      return "null";
    }
    if (te instanceof TileEntitySign) {
      String[] t = ((TileEntitySign) te).signText;
      return "Sign[" + t[0] + "|" + t[1] + "|" + t[2] + "|" + t[3] + "]";
    }
    if (te instanceof TileEntityChest) {
      return "Chest[" + formatInventory((IInventory) te) + "]";
    }
    if (te instanceof TileEntityDispenser) {
      return "Trap[" + formatInventory((IInventory) te) + "]";
    }
    if (te instanceof TileEntityFurnace) {
      TileEntityFurnace f = (TileEntityFurnace) te;
      return "Furnace[burn=" + f.furnaceBurnTime + " cur=" + f.currentItemBurnTime
          + " cook=" + f.furnaceCookTime + " slots=" + formatInventory(f) + "]";
    }
    if (te instanceof TileEntityNote) {
      TileEntityNote n = (TileEntityNote) te;
      return "Note[" + n.note + ":" + n.previousRedstoneState + "]";
    }
    if (te instanceof TileEntityRecordPlayer) {
      return "RecordPlayer[" + ((TileEntityRecordPlayer) te).field_28009_a + "]";
    }
    if (te instanceof TileEntityMobSpawner) {
      TileEntityMobSpawner s = (TileEntityMobSpawner) te;
      String mob = (String) SavesSeeds.readObject(s, TileEntityMobSpawner.class, "mobID");
      return "MobSpawner[" + mob + ":" + s.delay + "]";
    }
    if (te instanceof TileEntityPiston) {
      TileEntityPiston p = (TileEntityPiston) te;
      float prog = SavesSeeds.readFloat(p, TileEntityPiston.class, "lastProgress");
      return "Piston[" + p.getStoredBlockID() + ":" + p.func_31005_e() + ":"
          + p.func_31008_d() + ":" + p.func_31010_c() + ":" + prog + "]";
    }
    return te.getClass().getSimpleName();
  }

  private static String formatInventory(IInventory inv) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < inv.getSizeInventory(); i++) {
      ItemStack s = inv.getStackInSlot(i);
      if (s != null) {
        if (sb.length() > 0) {
          sb.append(',');
        }
        sb.append(i).append(':').append(s.itemID).append('x').append(s.stackSize)
            .append('@').append(s.getItemDamage());
      }
    }
    return sb.toString();
  }
}
