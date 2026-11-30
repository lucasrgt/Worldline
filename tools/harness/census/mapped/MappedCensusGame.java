import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.src.Block;
import net.minecraft.src.Entity;

/** RetroMCP mapped implementation of CensusGame delegating to focused probe helpers. */
final class MappedCensusGame implements CensusGame {
  private final MappedCensusWorld env = new MappedCensusWorld();
  private final MappedEntityOps entityOps = new MappedEntityOps(env);
  private final MappedEntityExtras entityExtras = new MappedEntityExtras(env, entityOps);
  private final MappedDespawnOps despawnOps = new MappedDespawnOps(env, entityOps);
  private final MappedCombatOps combatOps = new MappedCombatOps(env, entityOps);
  private final MappedSpawnOps spawnOps = new MappedSpawnOps(env, entityOps);
  private final MappedItemOps itemOps = new MappedItemOps(env);
  private final MappedItemUseOps itemUseOps = new MappedItemUseOps(env);

  @Override
  public void createWorld(long seed, File workDir) {
    env.create(seed, workDir);
  }

  @Override
  public List<CensusModels.EntitySpec> registeredEntities() {
    return entityOps.registeredEntities();
  }

  @Override
  public CensusModels.EntityAttrs observeEntityAttrs(CensusModels.EntitySpec spec,
      String variant) {
    return entityOps.observeAttrs(spec, variant);
  }

  @Override
  public List<CensusModels.DropRow> observeDrops(CensusModels.EntitySpec spec, String variant,
      int trials) {
    return entityExtras.observeDrops(spec, variant, trials);
  }

  @Override
  public CensusModels.CombatRow observeCombat(CensusModels.EntitySpec spec, String variant,
      int difficulty, String armorTier) {
    return combatOps.observeCombat(spec, variant, difficulty, armorTier);
  }

  @Override
  public CensusModels.KnockbackRow observeKnockback(CensusModels.EntitySpec spec, String variant,
      String scenario) {
    return entityExtras.observeKnockback(spec, variant, scenario);
  }

  @Override
  public CensusModels.DespawnRow observeDespawn(CensusModels.EntitySpec spec, String variant) {
    return despawnOps.observeDespawn(spec, variant);
  }

  @Override
  public CensusModels.SpawnCellRow observeSpawnCell(CensusModels.EntitySpec spec, String variant,
      String condition, int trials) {
    return spawnOps.observeSpawnCell(spec, variant, condition, trials);
  }

  @Override
  public List<CensusModels.BiomeSpawnRow> observeBiomeSpawns() {
    return spawnOps.observeBiomeSpawns();
  }

  @Override
  public List<CensusModels.ItemAttrs> observeAllItems() {
    return itemOps.observeAllItems();
  }

  @Override
  public List<CensusModels.MiningRow> observeToolMining() {
    return itemOps.observeToolMining();
  }

  @Override
  public List<CensusModels.UseRow> observeItemUse() {
    return itemUseOps.observeItemUse();
  }

  @Override
  public List<CensusModels.RecipeRow> observeCraftingRecipes() {
    return itemOps.observeCraftingRecipes();
  }

  @Override
  public Map<String, String> randomRoles() {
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

  @Override
  public int entityId(Object entity) {
    return ((Entity) entity).entityId;
  }

  @Override
  public int blockId(Object block) {
    return ((Block) block).blockID;
  }
}
