import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.src.AchievementList;
import net.minecraft.src.ContainerWorkbench;
import net.minecraft.src.GuiAchievements;
import net.minecraft.src.GuiChat;
import net.minecraft.src.GuiChest;
import net.minecraft.src.GuiConflictWarning;
import net.minecraft.src.GuiConnectFailed;
import net.minecraft.src.GuiConnecting;
import net.minecraft.src.GuiControls;
import net.minecraft.src.GuiCrafting;
import net.minecraft.src.GuiCreateWorld;
import net.minecraft.src.GuiDispenser;
import net.minecraft.src.GuiDownloadTerrain;
import net.minecraft.src.GuiEditSign;
import net.minecraft.src.GuiErrorScreen;
import net.minecraft.src.GuiFurnace;
import net.minecraft.src.GuiGameOver;
import net.minecraft.src.GuiIngameMenu;
import net.minecraft.src.GuiInventory;
import net.minecraft.src.GuiMainMenu;
import net.minecraft.src.GuiMultiplayer;
import net.minecraft.src.GuiOptions;
import net.minecraft.src.GuiRenameWorld;
import net.minecraft.src.GuiScreen;
import net.minecraft.src.GuiSelectWorld;
import net.minecraft.src.GuiSleepMP;
import net.minecraft.src.GuiStats;
import net.minecraft.src.GuiTexturePacks;
import net.minecraft.src.GuiVideoSettings;
import net.minecraft.src.GuiYesNo;
import net.minecraft.src.ItemStack;
import net.minecraft.src.SaveOldDir;
import net.minecraft.src.ScaledResolution;
import net.minecraft.src.StatList;
import net.minecraft.src.TileEntityChest;
import net.minecraft.src.TileEntityDispenser;
import net.minecraft.src.TileEntityFurnace;
import net.minecraft.src.TileEntitySign;
import net.minecraft.src.World;
import net.minecraft.src.WorldInfo;
import org.lwjgl.input.Mouse;

/** Opens every reachable Beta 1.7.3 {@link GuiScreen} subclass deterministically (mapped twin). */
final class MappedRenderScreens {
  private MappedRenderScreens() {
  }

  static void open(Minecraft mc, World world, Path runDir, RenderScene scene) {
    seedSaves(runDir, scene);
    switch (scene.screen) {
      case "none": mc.displayGuiScreen(null); break;
      case "main-menu": mc.displayGuiScreen(new GuiMainMenu()); break;
      case "options": mc.displayGuiScreen(new GuiOptions(new GuiMainMenu(), mc.gameSettings)); break;
      case "video-settings":
        mc.displayGuiScreen(new GuiVideoSettings(new GuiOptions(null, mc.gameSettings),
            mc.gameSettings));
        break;
      case "controls":
        mc.displayGuiScreen(new GuiControls(new GuiOptions(null, mc.gameSettings),
            mc.gameSettings));
        break;
      case "texture-packs": mc.displayGuiScreen(new GuiTexturePacks(new GuiMainMenu())); break;
      case "select-world": mc.displayGuiScreen(new GuiSelectWorld(new GuiMainMenu())); break;
      case "create-world": mc.displayGuiScreen(new GuiCreateWorld(new GuiMainMenu())); break;
      case "rename-world":
        mc.displayGuiScreen(new GuiRenameWorld(
            new GuiSelectWorld(new GuiMainMenu()), scene.renameFolder));
        break;
      case "delete-world":
        mc.displayGuiScreen(new GuiYesNo(
            new GuiSelectWorld(new GuiMainMenu()),
            "Are you sure you want to delete this world?",
            "'Worldline Alpha' will be lost forever! (A long time!)", "Delete", "Cancel", 0));
        break;
      case "multiplayer": mc.displayGuiScreen(new GuiMultiplayer(new GuiMainMenu())); break;
      case "connecting": openConnecting(mc); break;
      case "connect-failed":
        mc.displayGuiScreen(new GuiConnectFailed(
            "connect.failed", "disconnect.genericReason", "Connection refused: no further info"));
        break;
      case "download-terrain": mc.displayGuiScreen(new GuiDownloadTerrain(null)); break;
      case "conflict-warning": mc.displayGuiScreen(new GuiConflictWarning()); break;
      case "error-oom": mc.displayGuiScreen(new GuiErrorScreen()); break;
      case "pause": mc.displayGuiScreen(new GuiIngameMenu()); break;
      case "inventory": mc.displayGuiScreen(new GuiInventory(mc.thePlayer)); break;
      case "crafting": openCrafting(mc, world, scene); break;
      case "furnace": openFurnace(mc, scene); break;
      case "chest": openChest(mc, scene); break;
      case "dispenser": openDispenser(mc, scene); break;
      case "edit-sign": openEditSign(mc, world, scene); break;
      case "chat": openChat(mc, scene, false); break;
      case "sleep": openChat(mc, scene, true); break;
      case "achievements": openAchievements(mc); break;
      case "stats": openStats(mc, scene); break;
      case "death": mc.displayGuiScreen(new GuiGameOver()); break;
      default: throw new IllegalArgumentException("unknown screen: " + scene.screen);
    }
    applyMouse(mc, scene);
  }

  private static void applyMouse(Minecraft mc, RenderScene scene) {
    if (!scene.mouseSet) {
      return;
    }
    ScaledResolution sr = new ScaledResolution(mc.gameSettings, mc.displayWidth, mc.displayHeight);
    int sw = sr.getScaledWidth();
    int sh = sr.getScaledHeight();
    int rawX = (scene.mouseGuiX * mc.displayWidth + sw / 2) / sw;
    int rawY = ((sh - 1 - scene.mouseGuiY) * mc.displayHeight + sh / 2) / sh;
    Mouse.setCursorPosition(rawX, rawY);
  }

  private static void seedSaves(Path runDir, RenderScene scene) {
    if (scene.seedSaves.isEmpty()) {
      return;
    }
    File savesDir = new File(runDir.toFile(), "saves");
    for (RenderScene.SeedSaveOp op : scene.seedSaves) {
      SaveOldDir handler = new SaveOldDir(savesDir, op.folder(), false);
      WorldInfo info = new WorldInfo(scene.seed, op.title());
      info.setSaveVersion(op.version());
      info.setSizeOnDisk(op.size());
      handler.saveWorldInfo(info);
      RenderReflect.setLong(info, WorldInfo.class, "lastTimePlayed", op.lastPlayed());
      handler.saveWorldInfo(info);
    }
  }

  private static void openConnecting(Minecraft mc) {
    GuiConnecting gui = RenderReflect.allocate(GuiConnecting.class);
    RenderReflect.set(gui, GuiScreen.class, "controlList", new ArrayList<Object>());
    mc.displayGuiScreen(gui);
  }

  private static void openCrafting(Minecraft mc, World world, RenderScene scene) {
    GuiCrafting gui = new GuiCrafting(mc.thePlayer.inventory, world, 0, 64, 0);
    mc.displayGuiScreen(gui);
    ContainerWorkbench container = (ContainerWorkbench) gui.inventorySlots;
    for (RenderScene.SlotItem item : scene.craftItems) {
      container.craftMatrix.setInventorySlotContents(
          item.slot(), new ItemStack(item.itemId(), item.count(), item.damage()));
    }
    container.onCraftMatrixChanged(container.craftMatrix);
  }

  private static void openFurnace(Minecraft mc, RenderScene scene) {
    TileEntityFurnace furnace = new TileEntityFurnace();
    furnace.furnaceBurnTime = scene.furnaceBurn;
    furnace.currentItemBurnTime = scene.furnaceCurrentBurn;
    furnace.furnaceCookTime = scene.furnaceCook;
    for (RenderScene.SlotItem item : scene.furnaceItems) {
      furnace.setInventorySlotContents(
          item.slot(), new ItemStack(item.itemId(), item.count(), item.damage()));
    }
    mc.displayGuiScreen(new GuiFurnace(mc.thePlayer.inventory, furnace));
  }

  private static void openChest(Minecraft mc, RenderScene scene) {
    TileEntityChest chest = new TileEntityChest();
    for (RenderScene.SlotItem item : scene.chestItems) {
      chest.setInventorySlotContents(
          item.slot(), new ItemStack(item.itemId(), item.count(), item.damage()));
    }
    mc.displayGuiScreen(new GuiChest(mc.thePlayer.inventory, chest));
  }

  private static void openDispenser(Minecraft mc, RenderScene scene) {
    TileEntityDispenser dispenser = new TileEntityDispenser();
    for (RenderScene.SlotItem item : scene.dispenserItems) {
      dispenser.setInventorySlotContents(
          item.slot(), new ItemStack(item.itemId(), item.count(), item.damage()));
    }
    mc.displayGuiScreen(new GuiDispenser(mc.thePlayer.inventory, dispenser));
  }

  private static void openEditSign(Minecraft mc, World world, RenderScene scene) {
    world.setBlockAndMetadata(0, 64, 0, 63, 0);
    TileEntitySign sign = (TileEntitySign) world.getBlockTileEntity(0, 64, 0);
    System.arraycopy(scene.editSignLines, 0, sign.signText, 0, 4);
    mc.displayGuiScreen(new GuiEditSign(sign));
  }

  private static void openChat(Minecraft mc, RenderScene scene, boolean sleep) {
    GuiChat gui = sleep ? new GuiSleepMP() : new GuiChat();
    if (!scene.chatInput.isEmpty()) {
      RenderReflect.set(gui, GuiChat.class, "message", scene.chatInput);
    }
    mc.displayGuiScreen(gui);
  }

  private static void openAchievements(Minecraft mc) {
    mc.statFileWriter.readStat(AchievementList.openInventory, 1);
    mc.statFileWriter.readStat(AchievementList.mineWood, 1);
    mc.statFileWriter.readStat(AchievementList.buildWorkBench, 1);
    mc.displayGuiScreen(new GuiAchievements(mc.statFileWriter));
  }

  private static void openStats(Minecraft mc, RenderScene scene) {
    mc.statFileWriter.readStat(StatList.startGameStat, 3);
    mc.statFileWriter.readStat(StatList.createWorldStat, 1);
    mc.statFileWriter.readStat(StatList.distanceWalkedStat, 42500);
    mc.statFileWriter.readStat(StatList.jumpStat, 128);
    mc.statFileWriter.readStat(StatList.mobKillsStat, 14);
    mc.statFileWriter.readStat(StatList.mineBlockStatArray[1], 64);
    mc.statFileWriter.readStat(StatList.mineBlockStatArray[17], 24);
    if (StatList.field_25158_z != null && StatList.field_25158_z[278] != null) {
      mc.statFileWriter.readStat(StatList.field_25158_z[278], 2);
    }
    if (StatList.field_25172_A != null && StatList.field_25172_A[50] != null) {
      mc.statFileWriter.readStat(StatList.field_25172_A[50], 19);
    }
    GuiStats gui = new GuiStats(new GuiIngameMenu(), mc.statFileWriter);
    mc.displayGuiScreen(gui);
    if ("blocks".equals(scene.statsTab)) {
      RenderReflect.set(gui, GuiStats.class, "field_27155_p",
          RenderReflect.get(gui, GuiStats.class, "field_27157_n"));
    } else if ("items".equals(scene.statsTab)) {
      RenderReflect.set(gui, GuiStats.class, "field_27155_p",
          RenderReflect.get(gui, GuiStats.class, "field_27150_m"));
    }
  }
}
