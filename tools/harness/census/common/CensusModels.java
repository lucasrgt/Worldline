/** Name-independent value models exchanged between census probes and twin implementations. */
public final class CensusModels {
  private CensusModels() {
  }

  public record EntitySpec(int entityId, String entityName, boolean instantiable, boolean living,
      String category) {
    public String subjectId() {
      if (entityId < 0) {
        return "b1.7.3:entity/player";
      }
      return String.format(java.util.Locale.ROOT, "b1.7.3:entity/%03d", entityId);
    }
  }

  public record EntityAttrs(String width, String height, String eyeHeight, String maxHealth,
      String baseMoveSpeed, String immuneToFire, String ignitedInDaylight,
      String daylightFireDamage, String burnsInDaylight, String maxSpawnedInChunk,
      String fallDamageH3, String fallDamageH6, String fallDamageH10) {
  }

  public record DropRow(int itemId, int itemMeta, String itemName, int trialsWithDrop,
      int minCount, int maxCount, int totalCount, String histogram) {
  }

  public record CombatRow(String attackMode, int hit1Damage, int hit2Damage, int hit5Damage,
      int hit10Damage, int total10HitDamage, int armorBefore, int armorAfterHit1,
      int armorAfterHit10, int piecesBrokenAfter10) {
  }

  public record KnockbackRow(boolean damaged, double motionX, double motionY, double motionZ) {
  }

  public record DespawnRow(String policy, String near16Age601, String mid40Age0,
      String mid40Age601, String mid40DespawnChecks, String far129Age0, String peacefulTick) {
  }

  public record SpawnCellRow(int skyLight, int blockLight, int combinedLight, int successes,
      int trials) {
  }

  public record BiomeSpawnRow(String biomeName, String creatureType, int creatureCap,
      String spawnMaterial, int entityId, String entityName, int weight, int maxPackInChunk) {
  }

  public record ItemAttrs(int itemId, String itemName, boolean isBlockItem, String itemKind,
      int maxStackSize, int maxDamage, boolean hasSubtypes, int containerItemId,
      int getDamageVsEntity, int observedAttackDamage, int durabilityCostOnHit,
      int smeltResultId, int smeltResultMeta, int smeltResultCount, int fuelBurnTime) {
    public String subjectId() {
      return String.format(java.util.Locale.ROOT, "b1.7.3:item/%04d", itemId);
    }
  }

  public record MiningRow(int itemId, String itemName, int blockId, String blockName,
      String materialName, float blockHardness, float strVsBlock, boolean itemCanHarvest,
      boolean playerCanHarvest) {
  }

  public record UseRow(int itemId, String itemName, String probeContext, boolean useSucceeded,
      int consumedCount, int durabilityDelta, int resultItemId, int placedBlockId,
      int placedBlockMeta, int healDelta, int declaredHealAmount, String spawnedEntity,
      String extraEffect) {
  }

  public record RecipeRow(int recipeIndex, String recipeType, int width, int height,
      int recipeSize, int outputItemId, int outputMeta, int outputCount, String ingredients,
      boolean matchedLive, String liveOutput) {
  }
}
