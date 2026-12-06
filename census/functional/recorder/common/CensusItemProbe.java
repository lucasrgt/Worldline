import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Drives all item behavioral census probes and emits signed TSV tables. */
public final class CensusItemProbe {
  private CensusItemProbe() {
  }

  public static List<CensusTsv.TableSummary> run(CensusGame game, Path outputRoot)
      throws Exception {
    List<CensusTsv.TableSummary> summaries = new ArrayList<>();
    summaries.add(writeAttributes(game, outputRoot));
    summaries.add(writeToolMining(game, outputRoot));
    summaries.add(writeItemUse(game, outputRoot));
    List<CensusModels.RecipeRow> recipes = game.observeCraftingRecipes();
    summaries.add(writeCrafting(recipes, outputRoot));
    summaries.add(writeCraftingSummary(recipes, outputRoot));
    return summaries;
  }

  private static CensusTsv.TableSummary writeAttributes(CensusGame game, Path out)
      throws Exception {
    CensusTsv tsv = new CensusTsv("items/attributes.tsv", "census-b1.7.3-items-attributes",
        "subject_id", "item_id", "item_name", "is_block_item", "item_kind", "max_stack_size",
        "max_damage", "has_subtypes", "container_item_id", "get_damage_vs_entity",
        "observed_attack_damage", "durability_cost_on_hit", "smelt_result_id",
        "smelt_result_meta", "smelt_result_count", "fuel_burn_time");
    for (CensusModels.ItemAttrs item : game.observeAllItems()) {
      tsv.addRow(item.subjectId(), Integer.toString(item.itemId()), item.itemName(),
          Boolean.toString(item.isBlockItem()), item.itemKind(),
          Integer.toString(item.maxStackSize()), Integer.toString(item.maxDamage()),
          Boolean.toString(item.hasSubtypes()), Integer.toString(item.containerItemId()),
          Integer.toString(item.getDamageVsEntity()),
          Integer.toString(item.observedAttackDamage()),
          Integer.toString(item.durabilityCostOnHit()),
          Integer.toString(item.smeltResultId()), Integer.toString(item.smeltResultMeta()),
          Integer.toString(item.smeltResultCount()), Integer.toString(item.fuelBurnTime()));
    }
    return tsv.write(out);
  }

  private static CensusTsv.TableSummary writeToolMining(CensusGame game, Path out)
      throws Exception {
    CensusTsv tsv = new CensusTsv("items/tool_mining.tsv", "census-b1.7.3-items-tool-mining",
        "subject_id", "item_id", "item_name", "block_id", "block_name", "material_name",
        "block_hardness", "str_vs_block", "item_can_harvest", "player_can_harvest");
    for (CensusModels.MiningRow row : game.observeToolMining()) {
      String subjectId = row.itemId() == 0 ? "b1.7.3:item/hand"
          : String.format(java.util.Locale.ROOT, "b1.7.3:item/%04d", row.itemId());
      tsv.addRow(subjectId, Integer.toString(row.itemId()), row.itemName(),
          Integer.toString(row.blockId()), row.blockName(), row.materialName(),
          Float.toString(row.blockHardness()), Float.toString(row.strVsBlock()),
          Boolean.toString(row.itemCanHarvest()), Boolean.toString(row.playerCanHarvest()));
    }
    return tsv.write(out);
  }

  private static CensusTsv.TableSummary writeItemUse(CensusGame game, Path out) throws Exception {
    CensusTsv tsv = new CensusTsv("items/use_behavior.tsv", "census-b1.7.3-items-use-behavior",
        "subject_id", "item_id", "item_name", "probe_context", "use_succeeded", "consumed_count",
        "durability_delta", "result_item_id", "placed_block_id", "placed_block_meta",
        "heal_delta", "declared_heal_amount", "spawned_entity", "extra_effect");
    for (CensusModels.UseRow row : game.observeItemUse()) {
      String subjectId = String.format(java.util.Locale.ROOT, "b1.7.3:item/%04d", row.itemId());
      tsv.addRow(subjectId, Integer.toString(row.itemId()), row.itemName(), row.probeContext(),
          Boolean.toString(row.useSucceeded()), Integer.toString(row.consumedCount()),
          Integer.toString(row.durabilityDelta()), Integer.toString(row.resultItemId()),
          Integer.toString(row.placedBlockId()), Integer.toString(row.placedBlockMeta()),
          Integer.toString(row.healDelta()), Integer.toString(row.declaredHealAmount()),
          row.spawnedEntity(), row.extraEffect());
    }
    return tsv.write(out);
  }

  private static CensusTsv.TableSummary writeCrafting(List<CensusModels.RecipeRow> recipes,
      Path out) throws Exception {
    CensusTsv tsv = new CensusTsv("items/crafting.tsv", "census-b1.7.3-items-crafting",
        "recipe_index", "recipe_type", "width", "height", "recipe_size", "output_subject_id",
        "output_item_id", "output_meta", "output_count", "ingredients", "matched_live",
        "live_output");
    for (CensusModels.RecipeRow row : recipes) {
      String outSubject = String.format(java.util.Locale.ROOT, "b1.7.3:item/%04d",
          row.outputItemId());
      tsv.addRow(Integer.toString(row.recipeIndex()), row.recipeType(),
          Integer.toString(row.width()), Integer.toString(row.height()),
          Integer.toString(row.recipeSize()), outSubject, Integer.toString(row.outputItemId()),
          Integer.toString(row.outputMeta()), Integer.toString(row.outputCount()),
          row.ingredients(), Boolean.toString(row.matchedLive()), row.liveOutput());
    }
    return tsv.write(out);
  }

  private static CensusTsv.TableSummary writeCraftingSummary(List<CensusModels.RecipeRow> recipes,
      Path out) throws Exception {
    Map<String, SummaryAcc> byOutput = new TreeMap<>();
    for (CensusModels.RecipeRow row : recipes) {
      String key = String.format(java.util.Locale.ROOT, "%04d:%04d",
          row.outputItemId(), Math.max(0, row.outputMeta()));
      byOutput.computeIfAbsent(key, ignored -> new SummaryAcc(row.outputItemId(), row.outputMeta()))
          .add(row);
    }
    CensusTsv tsv = new CensusTsv("items/crafting_summary.tsv",
        "census-b1.7.3-items-crafting-summary", "output_subject_id", "output_item_id",
        "output_meta", "recipe_count", "min_output_count", "max_output_count", "recipe_types",
        "live_matched_count");
    for (SummaryAcc acc : byOutput.values()) {
      String subjectId = String.format(java.util.Locale.ROOT, "b1.7.3:item/%04d", acc.itemId);
      tsv.addRow(subjectId, Integer.toString(acc.itemId), Integer.toString(acc.meta),
          Integer.toString(acc.count), Integer.toString(acc.minOut),
          Integer.toString(acc.maxOut), String.join(",", acc.types),
          Integer.toString(acc.matched));
    }
    return tsv.write(out);
  }

  private static final class SummaryAcc {
    final int itemId;
    final int meta;
    int count;
    int minOut = Integer.MAX_VALUE;
    int maxOut;
    int matched;
    final Set<String> types = new TreeSet<>();

    SummaryAcc(int itemId, int meta) {
      this.itemId = itemId;
      this.meta = meta;
    }

    void add(CensusModels.RecipeRow row) {
      count++;
      minOut = Math.min(minOut, row.outputCount());
      maxOut = Math.max(maxOut, row.outputCount());
      types.add(row.recipeType());
      if (row.matchedLive()) {
        matched++;
      }
    }
  }
}
