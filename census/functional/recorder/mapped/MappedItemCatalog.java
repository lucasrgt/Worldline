import net.minecraft.src.Entity;
import net.minecraft.src.EntityEgg;
import net.minecraft.src.EntityFireball;
import net.minecraft.src.EntityFish;
import net.minecraft.src.EntityList;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.Item;
import net.minecraft.src.ItemArmor;
import net.minecraft.src.ItemAxe;
import net.minecraft.src.ItemBed;
import net.minecraft.src.ItemBlock;
import net.minecraft.src.ItemBoat;
import net.minecraft.src.ItemBow;
import net.minecraft.src.ItemBucket;
import net.minecraft.src.ItemDoor;
import net.minecraft.src.ItemDye;
import net.minecraft.src.ItemEgg;
import net.minecraft.src.ItemFishingRod;
import net.minecraft.src.ItemFlintAndSteel;
import net.minecraft.src.ItemFood;
import net.minecraft.src.ItemHoe;
import net.minecraft.src.ItemMap;
import net.minecraft.src.ItemMinecart;
import net.minecraft.src.ItemPainting;
import net.minecraft.src.ItemPickaxe;
import net.minecraft.src.ItemRecord;
import net.minecraft.src.ItemRedstone;
import net.minecraft.src.ItemReed;
import net.minecraft.src.ItemSaddle;
import net.minecraft.src.ItemSeeds;
import net.minecraft.src.ItemShears;
import net.minecraft.src.ItemSign;
import net.minecraft.src.ItemSnowball;
import net.minecraft.src.ItemSoup;
import net.minecraft.src.ItemSpade;
import net.minecraft.src.ItemSword;
import net.minecraft.src.Material;

/** Canonical semantic classifiers for mapped Beta 1.7.3 items, materials, and spawned entities. */
final class MappedItemCatalog {
  private MappedItemCatalog() {
  }

  static String classifyItem(Item item) {
    if (item instanceof ItemBlock) return "block";
    if (item instanceof ItemPickaxe) return "tool_pickaxe";
    if (item instanceof ItemSpade) return "tool_spade";
    if (item instanceof ItemAxe) return "tool_axe";
    if (item instanceof ItemHoe) return "tool_hoe";
    if (item instanceof ItemSword) return "weapon_sword";
    if (item instanceof ItemShears) return "tool_shears";
    if (item instanceof ItemArmor) return "armor";
    if (item instanceof ItemSoup) return "food_soup";
    if (item instanceof ItemFood) return "food";
    if (item instanceof ItemBow) return "weapon_bow";
    if (item instanceof ItemBucket) return "bucket";
    if (item instanceof ItemFlintAndSteel) return "flint_and_steel";
    if (item instanceof ItemSeeds) return "seeds";
    if (item instanceof ItemReed) return "placeable_reed";
    if (item instanceof ItemRedstone) return "redstone_dust";
    if (item instanceof ItemDoor) return "door";
    if (item instanceof ItemBed) return "bed";
    if (item instanceof ItemSign) return "sign";
    if (item instanceof ItemPainting) return "painting";
    if (item instanceof ItemMinecart) return "minecart";
    if (item instanceof ItemBoat) return "boat";
    if (item instanceof ItemSnowball) return "projectile_snowball";
    if (item instanceof ItemEgg) return "projectile_egg";
    if (item instanceof ItemFishingRod) return "fishing_rod";
    if (item instanceof ItemDye) return "dye";
    if (item instanceof ItemSaddle) return "saddle";
    if (item instanceof ItemMap) return "map";
    if (item instanceof ItemRecord) return "record";
    return "generic";
  }

  static String materialName(Material m) {
    if (m == Material.air) return "air";
    if (m == Material.grass) return "grass";
    if (m == Material.ground) return "ground";
    if (m == Material.wood) return "wood";
    if (m == Material.rock) return "rock";
    if (m == Material.iron) return "iron";
    if (m == Material.water) return "water";
    if (m == Material.lava) return "lava";
    if (m == Material.leaves) return "leaves";
    if (m == Material.plants) return "plants";
    if (m == Material.sponge) return "sponge";
    if (m == Material.cloth) return "cloth";
    if (m == Material.fire) return "fire";
    if (m == Material.sand) return "sand";
    if (m == Material.circuits) return "circuits";
    if (m == Material.glass) return "glass";
    if (m == Material.tnt) return "tnt";
    if (m == Material.wug) return "wug";
    if (m == Material.ice) return "ice";
    if (m == Material.snow) return "snow";
    if (m == Material.builtSnow) return "builtSnow";
    if (m == Material.cactus) return "cactus";
    if (m == Material.clay) return "clay";
    if (m == Material.pumpkin) return "pumpkin";
    if (m == Material.portal) return "portal";
    if (m == Material.cakeMaterial) return "cakeMaterial";
    if (m == Material.web) return "web";
    if (m == Material.piston) return "piston";
    return "unknown";
  }

  static String entityName(Entity entity) {
    String name = EntityList.getEntityString(entity);
    if (name != null) {
      return name;
    }
    if (entity instanceof EntityEgg) return "Egg";
    if (entity instanceof EntityFish) return "Fish";
    if (entity instanceof EntityFireball) return "Fireball";
    if (entity instanceof EntityPlayer) return "Player";
    return "Unknown";
  }
}
