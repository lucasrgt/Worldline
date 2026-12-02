import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Drives all entity behavioral census probes and emits signed TSV tables. */
public final class CensusEntityProbe {
  private static final List<String> ARMOR_TIERS = Collections.unmodifiableList(Arrays.asList(
      "none", "leather", "chain", "iron", "gold", "diamond"));
  private static final int[] DIFFICULTIES = {1, 2, 3};
  private static final List<String> KNOCKBACK_SCENARIOS = Collections.unmodifiableList(
      Arrays.asList("cardinal_rest", "diagonal_rest", "cardinal_moving"));
  private static final List<String> SPAWN_CONDITIONS = Collections.unmodifiableList(Arrays.asList(
      "grass_daylight_y65", "grass_dark_y65", "stone_dark_y65", "stone_dim_y65",
      "stone_bright_y65", "sand_daylight_y65", "netherrack_dark_y65", "water_daylight_y65",
      "stone_dark_y10_slimechunk", "stone_dark_y10_nonslime", "stone_dark_y65_peaceful"));
  private static final Set<String> ATTACKERS = Collections.unmodifiableSet(new HashSet<>(
      Arrays.asList("Monster", "Creeper", "Skeleton", "Spider", "Giant", "Zombie", "Slime",
          "Ghast", "PigZombie", "Wolf", "Arrow", "Snowball", "PrimedTnt", "Player")));

  private CensusEntityProbe() {
  }

  public static List<CensusTsv.TableSummary> run(CensusGame game, java.nio.file.Path outputRoot)
      throws Exception {
    List<CensusModels.EntitySpec> specs = game.registeredEntities();
    List<CensusTsv.TableSummary> summaries = new ArrayList<>();
    summaries.add(writeAttributes(game, specs, outputRoot));
    summaries.add(writeDrops(game, specs, outputRoot));
    summaries.add(writeCombat(game, specs, outputRoot));
    summaries.add(writeKnockback(game, specs, outputRoot));
    summaries.add(writeDespawn(game, specs, outputRoot));
    summaries.add(writeSpawnConditions(game, specs, outputRoot));
    summaries.add(writeBiomeSpawns(game, outputRoot));
    return summaries;
  }

  private static CensusTsv.TableSummary writeAttributes(CensusGame game,
      List<CensusModels.EntitySpec> specs, java.nio.file.Path out) throws Exception {
    CensusTsv tsv = new CensusTsv("entities/attributes.tsv", "census-b1.7.3-entities-attributes",
        "subject_id", "entity_id", "entity_name", "variant", "instantiable", "category",
        "width", "height", "eye_height", "max_health", "base_move_speed", "immune_to_fire",
        "ignited_in_daylight", "daylight_fire_damage", "burns_in_daylight",
        "max_spawned_in_chunk", "fall_damage_h3", "fall_damage_h6", "fall_damage_h10");
    for (CensusModels.EntitySpec spec : specs) {
      for (String variant : attrVariants(spec)) {
        CensusModels.EntityAttrs attrs = game.observeEntityAttrs(spec, variant);
        tsv.addRow(spec.subjectId(), Integer.toString(spec.entityId()), spec.entityName(),
            variant, Boolean.toString(spec.instantiable()), spec.category(),
            attrs.width(), attrs.height(), attrs.eyeHeight(), attrs.maxHealth(),
            attrs.baseMoveSpeed(), attrs.immuneToFire(), attrs.ignitedInDaylight(),
            attrs.daylightFireDamage(), attrs.burnsInDaylight(), attrs.maxSpawnedInChunk(),
            attrs.fallDamageH3(), attrs.fallDamageH6(), attrs.fallDamageH10());
      }
    }
    return tsv.write(out);
  }

  private static CensusTsv.TableSummary writeDrops(CensusGame game,
      List<CensusModels.EntitySpec> specs, java.nio.file.Path out) throws Exception {
    CensusTsv tsv = new CensusTsv("entities/drops.tsv", "census-b1.7.3-entities-drops",
        "subject_id", "entity_id", "entity_name", "variant", "trials", "item_id", "item_meta",
        "item_name", "trials_with_drop", "min_count", "max_count", "total_count",
        "count_histogram");
    for (CensusModels.EntitySpec spec : specs) {
      for (String variant : dropVariants(spec)) {
        int trials = spec.instantiable() ? CensusConfig.DROP_TRIALS : 0;
        List<CensusModels.DropRow> rows = game.observeDrops(spec, variant, trials);
        for (CensusModels.DropRow row : rows) {
          tsv.addRow(spec.subjectId(), Integer.toString(spec.entityId()), spec.entityName(),
              variant, Integer.toString(trials), Integer.toString(row.itemId()),
              Integer.toString(row.itemMeta()), row.itemName(),
              Integer.toString(row.trialsWithDrop()), Integer.toString(row.minCount()),
              Integer.toString(row.maxCount()), Integer.toString(row.totalCount()),
              row.histogram());
        }
      }
    }
    return tsv.write(out);
  }

  private static CensusTsv.TableSummary writeCombat(CensusGame game,
      List<CensusModels.EntitySpec> specs, java.nio.file.Path out) throws Exception {
    CensusTsv tsv = new CensusTsv("entities/combat.tsv", "census-b1.7.3-entities-combat",
        "subject_id", "entity_id", "entity_name", "variant", "difficulty", "armor_tier",
        "attack_mode", "hit1_damage", "hit2_damage", "hit5_damage", "hit10_damage",
        "total_10hit_damage", "armor_before", "armor_after_hit1", "armor_after_hit10",
        "armor_pieces_broken_after_10");
    for (CensusModels.EntitySpec spec : specs) {
      if (!spec.instantiable() || !ATTACKERS.contains(spec.entityName())) {
        String mode = spec.instantiable() ? "none" : "not_applicable";
        tsv.addRow(spec.subjectId(), Integer.toString(spec.entityId()), spec.entityName(),
            "default", "normal", "none", mode, "0", "0", "0", "0", "0", "0", "0", "0", "0");
        continue;
      }
      for (String variant : combatVariants(spec)) {
        for (int diff : DIFFICULTIES) {
          String diffName = diff == 1 ? "easy" : (diff == 2 ? "normal" : "hard");
          for (String tier : ARMOR_TIERS) {
            CensusModels.CombatRow row = game.observeCombat(spec, variant, diff, tier);
            tsv.addRow(spec.subjectId(), Integer.toString(spec.entityId()), spec.entityName(),
                variant, diffName, tier, row.attackMode(),
                Integer.toString(row.hit1Damage()), Integer.toString(row.hit2Damage()),
                Integer.toString(row.hit5Damage()), Integer.toString(row.hit10Damage()),
                Integer.toString(row.total10HitDamage()), Integer.toString(row.armorBefore()),
                Integer.toString(row.armorAfterHit1()), Integer.toString(row.armorAfterHit10()),
                Integer.toString(row.piecesBrokenAfter10()));
          }
        }
      }
    }
    return tsv.write(out);
  }

  private static CensusTsv.TableSummary writeKnockback(CensusGame game,
      List<CensusModels.EntitySpec> specs, java.nio.file.Path out) throws Exception {
    CensusTsv tsv = new CensusTsv("entities/knockback.tsv", "census-b1.7.3-entities-knockback",
        "subject_id", "entity_id", "entity_name", "variant", "scenario", "damaged",
        "motion_x", "motion_y", "motion_z", "motion_x_bits", "motion_y_bits", "motion_z_bits");
    for (CensusModels.EntitySpec spec : specs) {
      for (String variant : baseVariants(spec)) {
        for (String scenario : KNOCKBACK_SCENARIOS) {
          if (!spec.instantiable()) {
            tsv.addRow(spec.subjectId(), Integer.toString(spec.entityId()), spec.entityName(),
                variant, scenario, "false", "NA", "NA", "NA", "NA", "NA", "NA");
            continue;
          }
          CensusModels.KnockbackRow row = game.observeKnockback(spec, variant, scenario);
          tsv.addRow(spec.subjectId(), Integer.toString(spec.entityId()), spec.entityName(),
              variant, scenario, Boolean.toString(row.damaged()),
              Double.toString(row.motionX()), Double.toString(row.motionY()),
              Double.toString(row.motionZ()), CensusTsv.doubleBits(row.motionX()),
              CensusTsv.doubleBits(row.motionY()), CensusTsv.doubleBits(row.motionZ()));
        }
      }
    }
    return tsv.write(out);
  }

  private static CensusTsv.TableSummary writeDespawn(CensusGame game,
      List<CensusModels.EntitySpec> specs, java.nio.file.Path out) throws Exception {
    CensusTsv tsv = new CensusTsv("entities/despawn.tsv", "census-b1.7.3-entities-despawn",
        "subject_id", "entity_id", "entity_name", "variant", "policy", "near_16_age601",
        "mid_40_age0", "mid_40_age601", "mid_40_despawn_checks", "far_129_age0",
        "peaceful_tick");
    for (CensusModels.EntitySpec spec : specs) {
      for (String variant : baseVariants(spec)) {
        CensusModels.DespawnRow row = game.observeDespawn(spec, variant);
        tsv.addRow(spec.subjectId(), Integer.toString(spec.entityId()), spec.entityName(),
            variant, row.policy(), row.near16Age601(), row.mid40Age0(), row.mid40Age601(),
            row.mid40DespawnChecks(), row.far129Age0(), row.peacefulTick());
      }
    }
    return tsv.write(out);
  }

  private static CensusTsv.TableSummary writeSpawnConditions(CensusGame game,
      List<CensusModels.EntitySpec> specs, java.nio.file.Path out) throws Exception {
    CensusTsv tsv = new CensusTsv("entities/spawn_conditions.tsv",
        "census-b1.7.3-entities-spawn-conditions", "subject_id", "entity_id", "entity_name",
        "variant", "condition", "sky_light", "block_light", "combined_light",
        "can_spawn_successes", "trials");
    for (CensusModels.EntitySpec spec : specs) {
      if (!spec.instantiable() || !spec.living() || spec.entityId() < 0) {
        continue;
      }
      List<String> variants = "Slime".equals(spec.entityName())
          ? Arrays.asList("size-1", "size-2") : Collections.singletonList("default");
      for (String variant : variants) {
        for (String condition : SPAWN_CONDITIONS) {
          CensusModels.SpawnCellRow row = game.observeSpawnCell(
              spec, variant, condition, CensusConfig.SPAWN_TRIALS);
          tsv.addRow(spec.subjectId(), Integer.toString(spec.entityId()), spec.entityName(),
              variant, condition, Integer.toString(row.skyLight()),
              Integer.toString(row.blockLight()), Integer.toString(row.combinedLight()),
              Integer.toString(row.successes()), Integer.toString(row.trials()));
        }
      }
    }
    return tsv.write(out);
  }

  private static CensusTsv.TableSummary writeBiomeSpawns(CensusGame game, java.nio.file.Path out)
      throws Exception {
    CensusTsv tsv = new CensusTsv("entities/biome_spawns.tsv",
        "census-b1.7.3-entities-biome-spawns", "biome_name", "creature_type", "creature_cap",
        "spawn_material", "subject_id", "entity_id", "entity_name", "weight",
        "max_pack_in_chunk");
    for (CensusModels.BiomeSpawnRow row : game.observeBiomeSpawns()) {
      String subjectId = String.format(java.util.Locale.ROOT, "b1.7.3:entity/%03d",
          row.entityId());
      tsv.addRow(row.biomeName(), row.creatureType(), Integer.toString(row.creatureCap()),
          row.spawnMaterial(), subjectId, Integer.toString(row.entityId()), row.entityName(),
          Integer.toString(row.weight()), Integer.toString(row.maxPackInChunk()));
    }
    return tsv.write(out);
  }

  private static List<String> baseVariants(CensusModels.EntitySpec spec) {
    if ("Slime".equals(spec.entityName())) {
      return Arrays.asList("size-1", "size-2", "size-4");
    }
    if ("Wolf".equals(spec.entityName())) {
      return Arrays.asList("wild", "tamed");
    }
    return Collections.singletonList("default");
  }

  private static List<String> attrVariants(CensusModels.EntitySpec spec) {
    if ("PigZombie".equals(spec.entityName())) {
      return Arrays.asList("default", "angry");
    }
    return baseVariants(spec);
  }

  private static List<String> dropVariants(CensusModels.EntitySpec spec) {
    if ("Pig".equals(spec.entityName())) {
      return Arrays.asList("default", "burning");
    }
    if ("Creeper".equals(spec.entityName())) {
      return Arrays.asList("default", "skeleton-kill");
    }
    if ("Sheep".equals(spec.entityName())) {
      return Arrays.asList("default", "sheared");
    }
    return baseVariants(spec);
  }

  private static List<String> combatVariants(CensusModels.EntitySpec spec) {
    if ("Creeper".equals(spec.entityName())) {
      return Arrays.asList("default", "powered");
    }
    return baseVariants(spec);
  }
}
