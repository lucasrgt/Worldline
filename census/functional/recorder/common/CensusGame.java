import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * Name-independent contract between the census probes and the RetroMCP mapped / official JAR
 * Beta 1.7.3 server twins.
 */
public interface CensusGame {
  void createWorld(long seed, File workDir);

  List<CensusModels.EntitySpec> registeredEntities();

  CensusModels.EntityAttrs observeEntityAttrs(CensusModels.EntitySpec spec, String variant);

  List<CensusModels.DropRow> observeDrops(CensusModels.EntitySpec spec, String variant, int trials);

  CensusModels.CombatRow observeCombat(CensusModels.EntitySpec spec, String variant, int difficulty,
      String armorTier);

  CensusModels.KnockbackRow observeKnockback(CensusModels.EntitySpec spec, String variant,
      String scenario);

  CensusModels.DespawnRow observeDespawn(CensusModels.EntitySpec spec, String variant);

  CensusModels.SpawnCellRow observeSpawnCell(CensusModels.EntitySpec spec, String variant,
      String condition, int trials);

  List<CensusModels.BiomeSpawnRow> observeBiomeSpawns();

  List<CensusModels.ItemAttrs> observeAllItems();

  List<CensusModels.MiningRow> observeToolMining();

  List<CensusModels.UseRow> observeItemUse();

  List<CensusModels.RecipeRow> observeCraftingRecipes();

  Map<String, String> randomRoles();

  int entityId(Object entity);

  int blockId(Object block);
}
