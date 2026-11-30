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
  public int renderDistance = 1;
  public int guiScale = 2;
  public long time = 1000L;
  public String weather = "clear";
  public float partialTicks = 0.0F;
  public int warmupTicks = 40;
  public String screen = "none";
  public boolean hideGui = false;
  public int health = 20;
  public int air = 300;
  public int heldSlot = 0;
  public int[] armor = new int[4];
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

  public boolean hasWorld() {
    return !"none".equals(worldMode);
  }

  public boolean isSequence() {
    return seqTicks > 0;
  }
}
