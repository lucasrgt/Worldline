import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Official-JAR twin of MappedCensusGame against the untouched Beta 1.7.3 server JAR. */
final class OfficialCensusGame implements CensusGame {
  private final OfficialCensusWorld env = new OfficialCensusWorld();
  private final OfficialEntityOps entityOps = new OfficialEntityOps(env);
  private final OfficialEntityExtras entityExtras = new OfficialEntityExtras(env, entityOps);
  private final OfficialDespawnOps despawnOps = new OfficialDespawnOps(env, entityOps);
  private final OfficialCombatOps combatOps = new OfficialCombatOps(env, entityOps);
  private final OfficialSpawnOps spawnOps = new OfficialSpawnOps(env, entityOps);
  private final OfficialItemOps itemOps = new OfficialItemOps(env);
  private final OfficialItemUseOps itemUseOps = new OfficialItemUseOps(env);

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
    roles.put("dj", "world"); // World
    roles.put("lq", "entity"); // Entity
    roles.put("e", "block"); // BlockChest
    roles.put("lz", "block"); // BlockFurnace
    roles.put("pa", "block"); // BlockDispenser
    roles.put("ej", "item"); // Item
    roles.put("ak", "tile"); // TileEntityDispenser
    roles.put("kh", "explosion"); // Explosion
    return roles;
  }

  @Override
  public int entityId(Object entity) {
    return ((lq) entity).aG;
  }

  @Override
  public int blockId(Object block) {
    return ((na) block).bn;
  }
}
