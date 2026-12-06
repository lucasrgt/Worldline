import java.util.ArrayList;
import java.util.List;

/**
 * Parsed {@code render-scene 1} (still) or {@code render-scene 2} (animation sequence)
 * specification shared identically by both client twins.
 */
public final class RenderScene {
  public static final class FillOp {
    private final int x1, y1, z1, x2, y2, z2, blockId, meta;
    public FillOp(int x1, int y1, int z1, int x2, int y2, int z2, int blockId, int meta) {
      this.x1 = x1; this.y1 = y1; this.z1 = z1; this.x2 = x2; this.y2 = y2; this.z2 = z2;
      this.blockId = blockId; this.meta = meta;
    }
    public int x1() { return x1; } public int y1() { return y1; } public int z1() { return z1; }
    public int x2() { return x2; } public int y2() { return y2; } public int z2() { return z2; }
    public int blockId() { return blockId; } public int meta() { return meta; }
  }

  public static final class BlockOp {
    private final int x, y, z, blockId, meta;
    public BlockOp(int x, int y, int z, int blockId, int meta) {
      this.x = x; this.y = y; this.z = z; this.blockId = blockId; this.meta = meta;
    }
    public int x() { return x; } public int y() { return y; } public int z() { return z; }
    public int blockId() { return blockId; } public int meta() { return meta; }
  }

  public static final class SignOp {
    private final int x, y, z, meta;
    private final boolean wall;
    private final String[] lines;
    public SignOp(int x, int y, int z, boolean wall, int meta, String[] lines) {
      this.x = x; this.y = y; this.z = z; this.wall = wall; this.meta = meta; this.lines = lines;
    }
    public int x() { return x; } public int y() { return y; } public int z() { return z; }
    public boolean wall() { return wall; } public int meta() { return meta; }
    public String[] lines() { return lines; }
  }

  public static final class SpawnerOp {
    private final int x, y, z;
    private final String mobId;
    public SpawnerOp(int x, int y, int z, String mobId) {
      this.x = x; this.y = y; this.z = z; this.mobId = mobId;
    }
    public int x() { return x; } public int y() { return y; } public int z() { return z; }
    public String mobId() { return mobId; }
  }

  public static final class SlotItem {
    private final int slot, itemId, count, damage;
    public SlotItem(int slot, int itemId, int count, int damage) {
      this.slot = slot; this.itemId = itemId; this.count = count; this.damage = damage;
    }
    public int slot() { return slot; } public int itemId() { return itemId; }
    public int count() { return count; } public int damage() { return damage; }
  }

  public static final class MobOp {
    private final String type, extra;
    private final double x, y, z;
    private final float yaw;
    public MobOp(String type, double x, double y, double z, float yaw, String extra) {
      this.type = type; this.x = x; this.y = y; this.z = z; this.yaw = yaw; this.extra = extra;
    }
    public String type() { return type; } public String extra() { return extra; }
    public double x() { return x; } public double y() { return y; } public double z() { return z; }
    public float yaw() { return yaw; }
  }

  public static final class OtherPlayerOp {
    private final String username;
    private final double x, y, z;
    private final float yaw;
    private final int heldId;
    public OtherPlayerOp(String username, double x, double y, double z, float yaw, int heldId) {
      this.username = username; this.x = x; this.y = y; this.z = z; this.yaw = yaw;
      this.heldId = heldId;
    }
    public String username() { return username; }
    public double x() { return x; } public double y() { return y; } public double z() { return z; }
    public float yaw() { return yaw; } public int heldId() { return heldId; }
  }

  public static final class EventOp {
    private final int tick;
    private final String action;
    private final String[] args;
    public EventOp(int tick, String action, String[] args) {
      this.tick = tick; this.action = action; this.args = args;
    }
    public int tick() { return tick; } public String action() { return action; }
    public String[] args() { return args; }
  }

  public static final class DropOp {
    private final int itemId, count, damage;
    private final double x, y, z;
    public DropOp(int itemId, int count, int damage, double x, double y, double z) {
      this.itemId = itemId; this.count = count; this.damage = damage;
      this.x = x; this.y = y; this.z = z;
    }
    public int itemId() { return itemId; } public int count() { return count; }
    public int damage() { return damage; }
    public double x() { return x; } public double y() { return y; } public double z() { return z; }
  }

  public static final class MinecartOp {
    private final int type;
    private final double x, y, z;
    private final float yaw;
    public MinecartOp(int type, double x, double y, double z, float yaw) {
      this.type = type; this.x = x; this.y = y; this.z = z; this.yaw = yaw;
    }
    public int type() { return type; } public float yaw() { return yaw; }
    public double x() { return x; } public double y() { return y; } public double z() { return z; }
  }

  public static final class BoatOp {
    private final double x, y, z;
    private final float yaw;
    public BoatOp(double x, double y, double z, float yaw) {
      this.x = x; this.y = y; this.z = z; this.yaw = yaw;
    }
    public double x() { return x; } public double y() { return y; } public double z() { return z; }
    public float yaw() { return yaw; }
  }

  public static final class ArrowOp {
    private final double x, y, z;
    private final float yaw, pitch;
    public ArrowOp(double x, double y, double z, float yaw, float pitch) {
      this.x = x; this.y = y; this.z = z; this.yaw = yaw; this.pitch = pitch;
    }
    public double x() { return x; } public double y() { return y; } public double z() { return z; }
    public float yaw() { return yaw; } public float pitch() { return pitch; }
  }

  public static final class PaintingOp {
    private final String title;
    private final int x, y, z, direction;
    public PaintingOp(String title, int x, int y, int z, int direction) {
      this.title = title; this.x = x; this.y = y; this.z = z; this.direction = direction;
    }
    public String title() { return title; }
    public int x() { return x; } public int y() { return y; } public int z() { return z; }
    public int direction() { return direction; }
  }

  public static final class TntOp {
    private final double x, y, z;
    private final int fuse;
    public TntOp(double x, double y, double z, int fuse) {
      this.x = x; this.y = y; this.z = z; this.fuse = fuse;
    }
    public double x() { return x; } public double y() { return y; } public double z() { return z; }
    public int fuse() { return fuse; }
  }

  public static final class FallingOp {
    private final int blockId;
    private final double x, y, z;
    public FallingOp(int blockId, double x, double y, double z) {
      this.blockId = blockId; this.x = x; this.y = y; this.z = z;
    }
    public int blockId() { return blockId; }
    public double x() { return x; } public double y() { return y; } public double z() { return z; }
  }

  public static final class ProjectileOp {
    private final String kind;
    private final double x, y, z;
    public ProjectileOp(String kind, double x, double y, double z) {
      this.kind = kind; this.x = x; this.y = y; this.z = z;
    }
    public String kind() { return kind; }
    public double x() { return x; } public double y() { return y; } public double z() { return z; }
  }

  public static final class SeedSaveOp {
    private final String folder, title;
    private final long lastPlayed, size;
    private final int version;
    public SeedSaveOp(String folder, String title, long lastPlayed, long size, int version) {
      this.folder = folder; this.title = title; this.lastPlayed = lastPlayed;
      this.size = size; this.version = version;
    }
    public String folder() { return folder; } public String title() { return title; }
    public long lastPlayed() { return lastPlayed; } public long size() { return size; }
    public int version() { return version; }
  }

  public int formatVersion = 1;
  public String name = "";
  public String worldMode = "overworld";
  public long seed = 17320110707L;
  public int preload = 4;
  public double camX = 0.5, camY = 65.0, camZ = 0.5;
  public boolean camYRelative = false;
  public float yaw = 0.0F, pitch = 0.0F;
  public boolean fancy = true;
  public Boolean ambientOcclusion = null;
  public int renderDistance = 1, guiScale = 2;
  public boolean viewBobbing = false;
  public float walkBobDist = 0.0F, walkBobAmp = 0.0F;
  public boolean anaglyph = false, advancedOpengl = false;
  public int limitFramerate = 0;
  public boolean thirdPerson = false, smoothCamera = false;
  public long time = 1000L;
  public String weather = "clear";
  public float partialTicks = 0.0F;
  public int warmupTicks = 200;
  public String screen = "none";
  public boolean hideGui = false;
  public int health = 20, air = 300, heldSlot = 0;
  public int[] armor = new int[4];
  public int hurtTime = 0;
  public float attackedYaw = 0.0F;
  public int playerFire = 0;
  public float portalTime = 0.0F;
  public boolean sleeping = false;
  public int sleepX = 0, sleepY = 64, sleepZ = 0, sleepTimer = 0;
  public boolean mouseSet = false;
  public int mouseGuiX = 0, mouseGuiY = 0;
  public String texturePack = "none", lastServer = "", chatInput = "", recordMessage = "";
  public String statsTab = "general";
  public int achievementToast = -1, achievementToastMs = 1500;
  public String renameFolder = "";
  public String[] editSignLines = new String[] {"Worldline", "Beta 1.7.3", "Render Oracle", ""};
  public int furnaceBurn = 0, furnaceCurrentBurn = 0, furnaceCook = 0;
  public boolean playerInWorld = false;
  public int seqTicks = 0, seqStep = 1, seqFrom = 0;
  public float[] seqPartials = new float[] {0.0F};

  public final List<SlotItem> hotbar = new ArrayList<>();
  public final List<SlotItem> inventory = new ArrayList<>();
  public final List<SlotItem> chestItems = new ArrayList<>();
  public final List<SlotItem> furnaceItems = new ArrayList<>();
  public final List<SlotItem> craftItems = new ArrayList<>();
  public final List<SlotItem> dispenserItems = new ArrayList<>();
  public final List<String> chatMessages = new ArrayList<>();
  public final List<RenderRoi.Region> rois = new ArrayList<>();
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

  public boolean hasWorld() { return !"none".equals(worldMode); }

  public boolean hasProbe() {
    if (!probesBefore.isEmpty() || !probes.isEmpty() || !probesAfter.isEmpty()) return true;
    for (EventOp event : events) if ("probe".equals(event.action())) return true;
    return false;
  }

  public boolean isSequence() { return seqTicks > 0; }

  public boolean effectiveAmbientOcclusion() {
    return ambientOcclusion != null ? ambientOcclusion.booleanValue() : fancy;
  }
}
