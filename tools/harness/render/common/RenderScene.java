import java.util.ArrayList;
import java.util.List;

/**
 * Parsed {@code render-scene 1} (still) or {@code render-scene 2} (animation sequence)
 * specification shared identically by both client twins.
 */
public final class RenderScene {
  public record FillOp(int x1, int y1, int z1, int x2, int y2, int z2, int blockId, int meta) {}
  public record BlockOp(int x, int y, int z, int blockId, int meta) {}
  public record SignOp(int x, int y, int z, boolean wall, int meta, String[] lines) {}
  public record SpawnerOp(int x, int y, int z, String mobId) {}
  public record SlotItem(int slot, int itemId, int count, int damage) {}
  public record MobOp(String type, double x, double y, double z, float yaw, String extra) {}
  public record OtherPlayerOp(
      String username, double x, double y, double z, float yaw, int heldId) {}
  public record EventOp(int tick, String action, String[] args) {}
  public record DropOp(int itemId, int count, int damage, double x, double y, double z) {}
  public record MinecartOp(int type, double x, double y, double z, float yaw) {}
  public record BoatOp(double x, double y, double z, float yaw) {}
  public record ArrowOp(double x, double y, double z, float yaw, float pitch) {}
  public record PaintingOp(String title, int x, int y, int z, int direction) {}
  public record TntOp(double x, double y, double z, int fuse) {}
  public record FallingOp(int blockId, double x, double y, double z) {}
  public record ProjectileOp(String kind, double x, double y, double z) {}
  public record SeedSaveOp(String folder, String title, long lastPlayed, long size, int version) {}

  public int formatVersion = 1;
  public String name = "";
  public String worldMode = "overworld";
  public long seed = 17320110707L;
  public int preload = 4;
  public double camX = 0.5;
  public double camY = 65.0;
  public boolean camYRelative = false;
  public double camZ = 0.5;
  public float yaw = 0.0F;
  public float pitch = 0.0F;
  public boolean fancy = true;
  public Boolean ambientOcclusion = null;
  public int renderDistance = 1;
  public int guiScale = 2;
  public boolean viewBobbing = false;
  public float walkBobDist = 0.0F;
  public float walkBobAmp = 0.0F;
  public boolean anaglyph = false;
  public boolean advancedOpengl = false;
  public int limitFramerate = 0;
  public boolean thirdPerson = false;
  public boolean smoothCamera = false;
  public long time = 1000L;
  public String weather = "clear";
  public float partialTicks = 0.0F;
  public int warmupTicks = 200;
  public String screen = "none";
  public boolean hideGui = false;
  public int health = 20;
  public int air = 300;
  public int heldSlot = 0;
  public int[] armor = new int[4];
  public int hurtTime = 0;
  public float attackedYaw = 0.0F;
  public int playerFire = 0;
  public float portalTime = 0.0F;
  public boolean sleeping = false;
  public int sleepX = 0;
  public int sleepY = 64;
  public int sleepZ = 0;
  public int sleepTimer = 0;
  public boolean mouseSet = false;
  public int mouseGuiX = 0;
  public int mouseGuiY = 0;
  public String texturePack = "none";
  public String lastServer = "";
  public String chatInput = "";
  public String recordMessage = "";
  public String statsTab = "general";
  public int achievementToast = -1;
  public int achievementToastMs = 1500;
  public String renameFolder = "";
  public String[] editSignLines = new String[] {"Worldline", "Beta 1.7.3", "Render Oracle", ""};
  public int furnaceBurn = 0;
  public int furnaceCurrentBurn = 0;
  public int furnaceCook = 0;
  public boolean playerInWorld = false;
  public int seqTicks = 0;
  public int seqStep = 1;
  public float[] seqPartials = new float[] {0.0F};

  public final List<SlotItem> hotbar = new ArrayList<>();
  public final List<SlotItem> inventory = new ArrayList<>();
  public final List<SlotItem> chestItems = new ArrayList<>();
  public final List<SlotItem> furnaceItems = new ArrayList<>();
  public final List<SlotItem> craftItems = new ArrayList<>();
  public final List<SlotItem> dispenserItems = new ArrayList<>();
  public final List<String> chatMessages = new ArrayList<>();
  public final List<String> probesBefore = new ArrayList<>();
  public final List<String> probes = new ArrayList<>();
  public final List<String> probesAfter = new ArrayList<>();
  public final List<SeedSaveOp> seedSaves = new ArrayList<>();
  public final List<FillOp> fills = new ArrayList<>();
  public final List<BlockOp> blocks = new ArrayList<>();
  public final List<SignOp> signs = new ArrayList<>();
  public final List<SpawnerOp> spawners = new ArrayList<>();
  public final List<MobOp> mobs = new ArrayList<>();
  public final List<OtherPlayerOp> otherPlayers = new ArrayList<>();
  public final List<EventOp> events = new ArrayList<>();
  public final List<DropOp> drops = new ArrayList<>();
  public final List<MinecartOp> minecarts = new ArrayList<>();
  public final List<BoatOp> boats = new ArrayList<>();
  public final List<ArrowOp> arrows = new ArrayList<>();
  public final List<PaintingOp> paintings = new ArrayList<>();
  public final List<TntOp> tnts = new ArrayList<>();
  public final List<FallingOp> fallings = new ArrayList<>();
  public final List<ProjectileOp> projectiles = new ArrayList<>();

  public boolean hasWorld() {
    return !"none".equals(worldMode);
  }

  public boolean hasProbe() {
    if (!probesBefore.isEmpty() || !probes.isEmpty() || !probesAfter.isEmpty()) {
      return true;
    }
    return events.stream().anyMatch(event -> "probe".equals(event.action()));
  }

  public boolean isSequence() {
    return seqTicks > 0;
  }

  public boolean effectiveAmbientOcclusion() {
    return ambientOcclusion != null ? ambientOcclusion.booleanValue() : fancy;
  }
}
