import net.minecraft.server.MinecraftServer;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.IInventory;
import net.minecraft.src.ItemStack;
import net.minecraft.src.MapData;
import net.minecraft.src.NBTTagCompound;
import net.minecraft.src.NBTTagList;
import net.minecraft.src.TileEntity;
import net.minecraft.src.TileEntityBrewingStand;
import net.minecraft.src.TileEntityChest;
import net.minecraft.src.TileEntityDispenser;
import net.minecraft.src.TileEntityEnchantmentTable;
import net.minecraft.src.TileEntityEndPortal;
import net.minecraft.src.TileEntityFurnace;
import net.minecraft.src.TileEntityMobSpawner;
import net.minecraft.src.TileEntityNote;
import net.minecraft.src.TileEntityPiston;
import net.minecraft.src.TileEntityRecordPlayer;
import net.minecraft.src.TileEntitySign;
import net.minecraft.src.WorldServer;

/** Read-only state inspection helpers for the RetroMCP-mapped Minecraft 1.2.5 save twin. */
final class MappedSaves125InspectOps {
  private MappedSaves125InspectOps() {
  }

  static String inspectPlayer(MinecraftServer server, String username) {
    EntityPlayerMP p = server.configManager.getPlayerEntity(username);
    if (p == null) {
      return "missing";
    }
    boolean sleeping = SavesSeeds.readBoolean(p, EntityPlayer.class, "sleeping");
    int sleepTimer = SavesSeeds.readInt(p, EntityPlayer.class, "sleepTimer");
    int fire = SavesSeeds.readInt(p, Entity.class, "fire");
    ChunkCoordinates bed = p.getSpawnChunk();
    String bedStr = bed == null ? "none" : bed.posX + "," + bed.posY + "," + bed.posZ;
    return "dim=" + p.dimension + " health=" + p.getHealth() + " fire=" + fire
        + " air=" + p.getAir() + " sleeping=" + sleeping + " sleepTimer=" + sleepTimer
        + " bed=" + bedStr + " xp=" + p.experienceLevel + ":" + p.experienceTotal
        + " food=" + p.getFoodStats().getFoodLevel()
        + " gt=" + p.itemInWorldManager.getGameType();
  }

  static String inspectMap(WorldServer w, String mapName) {
    MapData data = (MapData) w.loadItemData(MapData.class, mapName);
    if (data == null) {
      return "null";
    }
    return "dim=" + data.dimension + " x=" + data.xCenter + " z=" + data.zCenter
        + " scale=" + data.scale + " fnv=" + SavesSeeds.fnv32(data.colors);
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
      return "RecordPlayer[" + ((TileEntityRecordPlayer) te).record + "]";
    }
    if (te instanceof TileEntityMobSpawner) {
      TileEntityMobSpawner s = (TileEntityMobSpawner) te;
      String mob = (String) SavesSeeds.readObject(s, TileEntityMobSpawner.class, "mobID");
      return "MobSpawner[" + mob + ":" + s.delay + "]";
    }
    if (te instanceof TileEntityPiston) {
      TileEntityPiston p = (TileEntityPiston) te;
      float prog = SavesSeeds.readFloat(p, TileEntityPiston.class, "lastProgress");
      return "Piston[" + p.getStoredBlockID() + ":" + p.getBlockMetadata() + ":"
          + p.getPistonOrientation() + ":" + p.isExtending() + ":" + prog + "]";
    }
    if (te instanceof TileEntityBrewingStand) {
      TileEntityBrewingStand b = (TileEntityBrewingStand) te;
      return "Cauldron[brew=" + b.getBrewTime() + " slots=" + formatInventory(b) + "]";
    }
    if (te instanceof TileEntityEnchantmentTable) {
      return "EnchantTable[" + te.xCoord + "," + te.yCoord + "," + te.zCoord + "]";
    }
    if (te instanceof TileEntityEndPortal) {
      return "Airportal[" + te.xCoord + "," + te.yCoord + "," + te.zCoord + "]";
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
        NBTTagList ench = s.getEnchantmentTagList();
        if (ench != null && ench.tagCount() > 0) {
          sb.append('{');
          for (int j = 0; j < ench.tagCount(); j++) {
            NBTTagCompound tag = (NBTTagCompound) ench.tagAt(j);
            if (j > 0) {
              sb.append(';');
            }
            sb.append(tag.getShort("id")).append(':').append(tag.getShort("lvl"));
          }
          sb.append('}');
        }
      }
    }
    return sb.toString();
  }
}
