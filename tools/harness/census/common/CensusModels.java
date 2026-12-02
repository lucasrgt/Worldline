/** Name-independent value models exchanged between census probes and twin implementations. */
public final class CensusModels {
  private CensusModels() {
  }

  public static final class EntitySpec {
    private final int entityId;
    private final String entityName, category;
    private final boolean instantiable, living;
    public EntitySpec(int entityId, String entityName, boolean instantiable, boolean living,
        String category) {
      this.entityId = entityId; this.entityName = entityName; this.instantiable = instantiable;
      this.living = living; this.category = category;
    }
    public int entityId() { return entityId; } public String entityName() { return entityName; }
    public boolean instantiable() { return instantiable; } public boolean living() { return living; }
    public String category() { return category; }
    public String subjectId() {
      return entityId < 0 ? "b1.7.3:entity/player"
          : String.format(java.util.Locale.ROOT, "b1.7.3:entity/%03d", entityId);
    }
  }

  public static final class EntityAttrs {
    private final String width, height, eyeHeight, maxHealth, baseMoveSpeed, immuneToFire;
    private final String ignitedInDaylight, daylightFireDamage, burnsInDaylight;
    private final String maxSpawnedInChunk, fallDamageH3, fallDamageH6, fallDamageH10;
    public EntityAttrs(String width, String height, String eyeHeight, String maxHealth,
        String baseMoveSpeed, String immuneToFire, String ignitedInDaylight,
        String daylightFireDamage, String burnsInDaylight, String maxSpawnedInChunk,
        String fallDamageH3, String fallDamageH6, String fallDamageH10) {
      this.width = width; this.height = height; this.eyeHeight = eyeHeight;
      this.maxHealth = maxHealth; this.baseMoveSpeed = baseMoveSpeed;
      this.immuneToFire = immuneToFire; this.ignitedInDaylight = ignitedInDaylight;
      this.daylightFireDamage = daylightFireDamage; this.burnsInDaylight = burnsInDaylight;
      this.maxSpawnedInChunk = maxSpawnedInChunk; this.fallDamageH3 = fallDamageH3;
      this.fallDamageH6 = fallDamageH6; this.fallDamageH10 = fallDamageH10;
    }
    public String width() { return width; } public String height() { return height; }
    public String eyeHeight() { return eyeHeight; } public String maxHealth() { return maxHealth; }
    public String baseMoveSpeed() { return baseMoveSpeed; }
    public String immuneToFire() { return immuneToFire; }
    public String ignitedInDaylight() { return ignitedInDaylight; }
    public String daylightFireDamage() { return daylightFireDamage; }
    public String burnsInDaylight() { return burnsInDaylight; }
    public String maxSpawnedInChunk() { return maxSpawnedInChunk; }
    public String fallDamageH3() { return fallDamageH3; }
    public String fallDamageH6() { return fallDamageH6; }
    public String fallDamageH10() { return fallDamageH10; }
  }

  public static final class DropRow {
    private final int itemId, itemMeta, trialsWithDrop, minCount, maxCount, totalCount;
    private final String itemName, histogram;
    public DropRow(int itemId, int itemMeta, String itemName, int trialsWithDrop,
        int minCount, int maxCount, int totalCount, String histogram) {
      this.itemId = itemId; this.itemMeta = itemMeta; this.itemName = itemName;
      this.trialsWithDrop = trialsWithDrop; this.minCount = minCount; this.maxCount = maxCount;
      this.totalCount = totalCount; this.histogram = histogram;
    }
    public int itemId() { return itemId; } public int itemMeta() { return itemMeta; }
    public String itemName() { return itemName; } public int trialsWithDrop() { return trialsWithDrop; }
    public int minCount() { return minCount; } public int maxCount() { return maxCount; }
    public int totalCount() { return totalCount; } public String histogram() { return histogram; }
  }

  public static final class CombatRow {
    private final String attackMode;
    private final int hit1Damage, hit2Damage, hit5Damage, hit10Damage, total10HitDamage;
    private final int armorBefore, armorAfterHit1, armorAfterHit10, piecesBrokenAfter10;
    public CombatRow(String attackMode, int hit1Damage, int hit2Damage, int hit5Damage,
        int hit10Damage, int total10HitDamage, int armorBefore, int armorAfterHit1,
        int armorAfterHit10, int piecesBrokenAfter10) {
      this.attackMode = attackMode; this.hit1Damage = hit1Damage; this.hit2Damage = hit2Damage;
      this.hit5Damage = hit5Damage; this.hit10Damage = hit10Damage;
      this.total10HitDamage = total10HitDamage; this.armorBefore = armorBefore;
      this.armorAfterHit1 = armorAfterHit1; this.armorAfterHit10 = armorAfterHit10;
      this.piecesBrokenAfter10 = piecesBrokenAfter10;
    }
    public String attackMode() { return attackMode; } public int hit1Damage() { return hit1Damage; }
    public int hit2Damage() { return hit2Damage; } public int hit5Damage() { return hit5Damage; }
    public int hit10Damage() { return hit10Damage; }
    public int total10HitDamage() { return total10HitDamage; }
    public int armorBefore() { return armorBefore; }
    public int armorAfterHit1() { return armorAfterHit1; }
    public int armorAfterHit10() { return armorAfterHit10; }
    public int piecesBrokenAfter10() { return piecesBrokenAfter10; }
  }

  public static final class KnockbackRow {
    private final boolean damaged;
    private final double motionX, motionY, motionZ;
    public KnockbackRow(boolean damaged, double motionX, double motionY, double motionZ) {
      this.damaged = damaged; this.motionX = motionX; this.motionY = motionY; this.motionZ = motionZ;
    }
    public boolean damaged() { return damaged; } public double motionX() { return motionX; }
    public double motionY() { return motionY; } public double motionZ() { return motionZ; }
  }

  public static final class DespawnRow {
    private final String policy, near16Age601, mid40Age0, mid40Age601;
    private final String mid40DespawnChecks, far129Age0, peacefulTick;
    public DespawnRow(String policy, String near16Age601, String mid40Age0,
        String mid40Age601, String mid40DespawnChecks, String far129Age0, String peacefulTick) {
      this.policy = policy; this.near16Age601 = near16Age601; this.mid40Age0 = mid40Age0;
      this.mid40Age601 = mid40Age601; this.mid40DespawnChecks = mid40DespawnChecks;
      this.far129Age0 = far129Age0; this.peacefulTick = peacefulTick;
    }
    public String policy() { return policy; } public String near16Age601() { return near16Age601; }
    public String mid40Age0() { return mid40Age0; } public String mid40Age601() { return mid40Age601; }
    public String mid40DespawnChecks() { return mid40DespawnChecks; }
    public String far129Age0() { return far129Age0; }
    public String peacefulTick() { return peacefulTick; }
  }

  public static final class SpawnCellRow {
    private final int skyLight, blockLight, combinedLight, successes, trials;
    public SpawnCellRow(int skyLight, int blockLight, int combinedLight, int successes, int trials) {
      this.skyLight = skyLight; this.blockLight = blockLight; this.combinedLight = combinedLight;
      this.successes = successes; this.trials = trials;
    }
    public int skyLight() { return skyLight; } public int blockLight() { return blockLight; }
    public int combinedLight() { return combinedLight; }
    public int successes() { return successes; } public int trials() { return trials; }
  }

  public static final class BiomeSpawnRow {
    private final String biomeName, creatureType, spawnMaterial, entityName;
    private final int creatureCap, entityId, weight, maxPackInChunk;
    public BiomeSpawnRow(String biomeName, String creatureType, int creatureCap,
        String spawnMaterial, int entityId, String entityName, int weight, int maxPackInChunk) {
      this.biomeName = biomeName; this.creatureType = creatureType; this.creatureCap = creatureCap;
      this.spawnMaterial = spawnMaterial; this.entityId = entityId; this.entityName = entityName;
      this.weight = weight; this.maxPackInChunk = maxPackInChunk;
    }
    public String biomeName() { return biomeName; }
    public String creatureType() { return creatureType; }
    public int creatureCap() { return creatureCap; }
    public String spawnMaterial() { return spawnMaterial; }
    public int entityId() { return entityId; } public String entityName() { return entityName; }
    public int weight() { return weight; } public int maxPackInChunk() { return maxPackInChunk; }
  }

  public static final class ItemAttrs {
    private final int itemId, maxStackSize, maxDamage, containerItemId, getDamageVsEntity;
    private final int observedAttackDamage, durabilityCostOnHit, smeltResultId, smeltResultMeta;
    private final int smeltResultCount, fuelBurnTime;
    private final String itemName, itemKind;
    private final boolean isBlockItem, hasSubtypes;
    public ItemAttrs(int itemId, String itemName, boolean isBlockItem, String itemKind,
        int maxStackSize, int maxDamage, boolean hasSubtypes, int containerItemId,
        int getDamageVsEntity, int observedAttackDamage, int durabilityCostOnHit,
        int smeltResultId, int smeltResultMeta, int smeltResultCount, int fuelBurnTime) {
      this.itemId = itemId; this.itemName = itemName; this.isBlockItem = isBlockItem;
      this.itemKind = itemKind; this.maxStackSize = maxStackSize; this.maxDamage = maxDamage;
      this.hasSubtypes = hasSubtypes; this.containerItemId = containerItemId;
      this.getDamageVsEntity = getDamageVsEntity; this.observedAttackDamage = observedAttackDamage;
      this.durabilityCostOnHit = durabilityCostOnHit; this.smeltResultId = smeltResultId;
      this.smeltResultMeta = smeltResultMeta; this.smeltResultCount = smeltResultCount;
      this.fuelBurnTime = fuelBurnTime;
    }
    public int itemId() { return itemId; } public String itemName() { return itemName; }
    public boolean isBlockItem() { return isBlockItem; } public String itemKind() { return itemKind; }
    public int maxStackSize() { return maxStackSize; } public int maxDamage() { return maxDamage; }
    public boolean hasSubtypes() { return hasSubtypes; }
    public int containerItemId() { return containerItemId; }
    public int getDamageVsEntity() { return getDamageVsEntity; }
    public int observedAttackDamage() { return observedAttackDamage; }
    public int durabilityCostOnHit() { return durabilityCostOnHit; }
    public int smeltResultId() { return smeltResultId; }
    public int smeltResultMeta() { return smeltResultMeta; }
    public int smeltResultCount() { return smeltResultCount; }
    public int fuelBurnTime() { return fuelBurnTime; }
    public String subjectId() {
      return String.format(java.util.Locale.ROOT, "b1.7.3:item/%04d", itemId);
    }
  }

  public static final class MiningRow {
    private final int itemId, blockId;
    private final String itemName, blockName, materialName;
    private final float blockHardness, strVsBlock;
    private final boolean itemCanHarvest, playerCanHarvest;
    public MiningRow(int itemId, String itemName, int blockId, String blockName,
        String materialName, float blockHardness, float strVsBlock, boolean itemCanHarvest,
        boolean playerCanHarvest) {
      this.itemId = itemId; this.itemName = itemName; this.blockId = blockId;
      this.blockName = blockName; this.materialName = materialName;
      this.blockHardness = blockHardness; this.strVsBlock = strVsBlock;
      this.itemCanHarvest = itemCanHarvest; this.playerCanHarvest = playerCanHarvest;
    }
    public int itemId() { return itemId; } public String itemName() { return itemName; }
    public int blockId() { return blockId; } public String blockName() { return blockName; }
    public String materialName() { return materialName; }
    public float blockHardness() { return blockHardness; }
    public float strVsBlock() { return strVsBlock; }
    public boolean itemCanHarvest() { return itemCanHarvest; }
    public boolean playerCanHarvest() { return playerCanHarvest; }
  }

  public static final class UseRow {
    private final int itemId, consumedCount, durabilityDelta, resultItemId, placedBlockId;
    private final int placedBlockMeta, healDelta, declaredHealAmount;
    private final String itemName, probeContext, spawnedEntity, extraEffect;
    private final boolean useSucceeded;
    public UseRow(int itemId, String itemName, String probeContext, boolean useSucceeded,
        int consumedCount, int durabilityDelta, int resultItemId, int placedBlockId,
        int placedBlockMeta, int healDelta, int declaredHealAmount, String spawnedEntity,
        String extraEffect) {
      this.itemId = itemId; this.itemName = itemName; this.probeContext = probeContext;
      this.useSucceeded = useSucceeded; this.consumedCount = consumedCount;
      this.durabilityDelta = durabilityDelta; this.resultItemId = resultItemId;
      this.placedBlockId = placedBlockId; this.placedBlockMeta = placedBlockMeta;
      this.healDelta = healDelta; this.declaredHealAmount = declaredHealAmount;
      this.spawnedEntity = spawnedEntity; this.extraEffect = extraEffect;
    }
    public int itemId() { return itemId; } public String itemName() { return itemName; }
    public String probeContext() { return probeContext; }
    public boolean useSucceeded() { return useSucceeded; }
    public int consumedCount() { return consumedCount; }
    public int durabilityDelta() { return durabilityDelta; }
    public int resultItemId() { return resultItemId; }
    public int placedBlockId() { return placedBlockId; }
    public int placedBlockMeta() { return placedBlockMeta; }
    public int healDelta() { return healDelta; }
    public int declaredHealAmount() { return declaredHealAmount; }
    public String spawnedEntity() { return spawnedEntity; }
    public String extraEffect() { return extraEffect; }
  }

  public static final class RecipeRow {
    private final int recipeIndex, width, height, recipeSize, outputItemId, outputMeta, outputCount;
    private final String recipeType, ingredients, liveOutput;
    private final boolean matchedLive;
    public RecipeRow(int recipeIndex, String recipeType, int width, int height,
        int recipeSize, int outputItemId, int outputMeta, int outputCount, String ingredients,
        boolean matchedLive, String liveOutput) {
      this.recipeIndex = recipeIndex; this.recipeType = recipeType; this.width = width;
      this.height = height; this.recipeSize = recipeSize; this.outputItemId = outputItemId;
      this.outputMeta = outputMeta; this.outputCount = outputCount; this.ingredients = ingredients;
      this.matchedLive = matchedLive; this.liveOutput = liveOutput;
    }
    public int recipeIndex() { return recipeIndex; }
    public String recipeType() { return recipeType; }
    public int width() { return width; } public int height() { return height; }
    public int recipeSize() { return recipeSize; }
    public int outputItemId() { return outputItemId; }
    public int outputMeta() { return outputMeta; }
    public int outputCount() { return outputCount; }
    public String ingredients() { return ingredients; }
    public boolean matchedLive() { return matchedLive; }
    public String liveOutput() { return liveOutput; }
  }
}
