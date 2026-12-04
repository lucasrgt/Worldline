---
title: Minecraft 1.2.5 bridge backport surface
description: Classification of vanilla Minecraft 1.2.5 members called by 1.2.5 mods against Beta 1.7.3 correspondence and era-delta semantic shift rules, plus feature buckets for 1.2.5-only translation scope.
status: stable
since: 2.0
---

# Minecraft 1.2.5 bridge backport surface

Worldline builds its 1.2.5-to-Beta-1.7.3 bridge against the called vanilla 1.2.5 member set from
[the 1.2.5 mod-surface census](mod-surface-1.2.5.md). The canonical vanilla-only ledger lives at
[`tools/harness/subsystems/backport-surface-1.2.5.tsv`](../../tools/harness/subsystems/backport-surface-1.2.5.tsv)
and contains strictly vanilla member names, classifications, semantic shifts, feature buckets, and
aggregate calling-mod counts (never third-party mod identifiers or filenames).

## Inputs and deduplication

`ModScan backport-surface` merges member calls from the local, community, and union 1.2.5 corpora
against the Calamus [`era-correspondence 1`](era-correspondence.md) table and the official 1.2.5
and Beta 1.7.3 JAR bytecode graphs (`EraJarIndex` and `EraDeltaClassifier`).

```sh
java -Xmx1g tools/harness/modscan/ModScan.java backport-surface \
  --out tools/harness/subsystems/backport-surface-1.2.5.tsv \
  --local-report-dir local/reports/backport-surface-1.2.5
```

From the `4,557` raw rows in
[`mod-surface-1.2.5-union.tsv`](../../tools/harness/subsystems/mod-surface-1.2.5-union.tsv):

1. `579` `class` entries are excluded because classification operates at member granularity.
2. `6` bundled JSON parser members under `argo/jdom/*` (across `6` raw rows) are excluded via
   `EraJarIndex.isBundledLibrary`: those library classes live in `minecraft-1.2.5-client.jar`
   under obfuscated names (`fw`, `pu`, `fd`, `kq`) and exist in Beta 1.7.3 as `net/minecraft/src/J_*`.
3. `459` overlapping `(method, override)` rows sharing the same `mc125_member` signature are merged
   into one row (`member_kind = method+override`), while calling-mod counts are deduplicated over
   per-corpus `mod_groups` sets so `local_mods`, `community_mods`, and `union_mods` never
   double-count a mod that both calls and overrides a method.

This yields **`3,513` unique Mojang vanilla 1.2.5 members** across `61` distinct union mod groups.

## Classification counts

Each of the `3,513` members is assigned to one primary category in priority order
(`1.2.5-only` -> `signature-changed` -> `behaviour-changed` -> `same-in-b1.7.3` / `renamed`):

| Classification | Members | Bridge action |
| --- | ---: | --- |
| `same-in-b1.7.3` | 2,083 | Direct match in Beta 1.7.3 (identical name, descriptor, and semantics) |
| `renamed` | 314 | Remapped owner or member name; compatible descriptor and semantics |
| `signature-changed` | 84 | Matching counterpart with altered descriptor, parameters, or return type |
| `behaviour-changed` | 73 | Matching signature whose runtime semantics or data layout shifted between eras |
| `1.2.5-only` | 959 | Absent in Beta 1.7.3 (or RetroMCP screen collision); requires translated 1.2.5 logic |
| **Total** | **3,513** | |

By raw `era-correspondence 1` check status: `agree` (`2,318`), `agree-override` (`2`),
`calamus-only` (`194`), `disagree` (`6`), `retromcp-only` (`37`), and `absent` (`956`).

### Boundary cases handled explicitly

- **Non-virtual constructor targets (`2` members):** `BlockFence#<init>:(IILnet/minecraft/src/Material;)V`
  and `BlockFlower#<init>:(IILnet/minecraft/src/Material;)V` matched `Block#<init>` via supertype
  fallback in the generic table because `<init>` is not inherited in JVM bytecode. The classifier
  resolves them directly to `BlockFence#<init>:(II)V` and `BlockFlower#<init>:(II)V` under
  `signature-changed`.
- **RetroMCP `GuiMultiplayer` screen collision (`3` members):** RetroMCP reused
  `net/minecraft/src/GuiMultiplayer` for the 1.2.5 server list (`acp`), whereas Beta 1.7.3 uses
  that RetroMCP name for direct-connect (`GuiScreenServerList` in 1.2.5). Those `3` `retromcp-only`
  members (`<init>`, `actionPerformed`, `onGuiClosed`) are classified as `1.2.5-only` with
  `shift_kinds = retromcp-screen-collision` in bucket `networking-1.2.5`.
- **Subclass-inherited Beta 1.7.3 methods (`11` members):** Entries whose 1.2.5 owner keeps its
  Beta 1.7.3 class name while Calamus points to the defining superclass (`BlockFence#setBlockBoundsBasedOnState`,
  `EntityAnimal#canDespawn`, etc.) carry `inherited-in-b1.7.3` in `shift_kinds` and are classified
  by member name/behaviour equivalence (`same-in-b1.7.3`, `renamed`, or `behaviour-changed`) rather
  than treated as renamed classes.
- **Combined signature + semantic shifts (`9` members):** Nine `signature-changed` entries also
  exhibit `anvil-vs-mcregion-semantics` (`2` `Chunk` methods) or `1.2.5-subsystem-semantics` (`7`
  `DamageSource` / `EntityLiving` / `ItemStack` / `Tessellator` methods); both facts are recorded
  in `shift_kinds` while `classification` stays `signature-changed`.

## Semantic shift breakdown

Semantic shift detection combines `EraDeltaClassifier` checks with bytecode field/class reference
analysis (`ItemStack#stackTagCompound`, `ExtendedBlockStorage`, `Chunk#storageArrays`,
`Chunk#blockBiomeArray`, Protocol 29 changed packets, and 1.2.5 subsystem classes) across both
`behaviour-changed` (`73`) and `signature-changed` (`9`) rows:

| `shift_kinds` token | Occurrence count | Meaning |
| --- | ---: | --- |
| `1.2.5-subsystem-semantics` | 46 | Touches 1.2.5-era subsystems (`DamageSource`, potions, food, AI, `OpenGlHelper`) |
| `height-256-vs-128` | 14 | Height constants or coordinates shifted from 128 to 256 |
| `anvil-vs-mcregion-semantics` | 11 | Anvil 16x16x16 section storage, biome arrays, or `Packet51` layout |
| `block-ids-4096-vs-256` | 7 | Extended block ID array/range semantics vs 8-bit Beta 1.7.3 block IDs |
| `item-nbt-semantics` | 4 | Reads/writes `ItemStack.stackTagCompound` (absent on Beta 1.7.3 stacks) |
| `protocol-29-vs-14` | 2 | Protocol 29 wire payload changes (`Packet51MapChunk#chunkData`, `Packet52MultiBlockChange#metadataArray`) |
| `inherited-in-b1.7.3` | 11 | Target resolves via superclass inheritance in Beta 1.7.3 (structural note) |
| `retromcp-screen-collision` | 3 | RetroMCP `GuiMultiplayer` collision; forces `1.2.5-only` (structural note) |

## Feature buckets for `1.2.5-only` members

Every `1.2.5-only` member (`959` total) is partitioned deterministically across `20` feature buckets.
Calling-mod counts below are distinct set unions per bucket (`local` max `5`, `community` max `65`,
`union` max `69` mods across `61` union mod groups):

| Feature bucket | Members | Local mods | Community mods | Union mods |
| --- | ---: | ---: | ---: | ---: |
| `enchanting` | 94 | 1 | 15 | 16 |
| `potions` | 87 | 3 | 21 | 23 |
| `xp` | 25 | 1 | 7 | 8 |
| `the-end` | 17 | 3 | 16 | 18 |
| `hunger` | 33 | 2 | 20 | 22 |
| `anvil-chunks` | 31 | 2 | 13 | 15 |
| `height-256` | 5 | 2 | 10 | 12 |
| `ids-4096` | 3 | 0 | 3 | 3 |
| `biomes-worldgen` | 103 | 2 | 14 | 16 |
| `entity-ai` | 138 | 2 | 12 | 14 |
| `villages-npcs` | 13 | 1 | 4 | 5 |
| `creative-mode` | 24 | 2 | 14 | 16 |
| `damage-sources` | 24 | 2 | 9 | 11 |
| `rendering-lightmap-models` | 76 | 5 | 27 | 31 |
| `networking-1.2.5` | 46 | 3 | 13 | 16 |
| `item-nbt-and-actions` | 47 | 5 | 28 | 32 |
| `blocks-items-1.2.5` | 69 | 4 | 23 | 26 |
| `mobs-entities-1.2.5` | 66 | 3 | 20 | 22 |
| `gui-inventory-1.2.5` | 31 | 4 | 31 | 34 |
| `core-world-math-1.2.5` | 27 | 2 | 11 | 13 |
| **Distinct `1.2.5-only` union** | **959** | **5** | **47** | **51** |

Detailed per-mod and per-archive breakdowns are emitted only to gitignored paths via
`--local-report-dir` (for example `local/reports/backport-surface-1.2.5/`).

## Format (`backport-surface 1`)

Contract schema: [`contracts/formats/backport-surface.format`](../../contracts/formats/backport-surface.format).

- Line 1: `backport-surface 1`
- Line 2: `mc125_member\tmember_kind\tclassification\tb173_target\tcorrespondence_check\tshift_kinds\tfeature_bucket\tevidence_status\tlocal_mods\tcommunity_mods\tunion_mods`
- Rows (canonically sorted by `mc125_member`):
  - `mc125_member`: RetroMCP 1.2.5 owner#member:descriptor under `net/minecraft/...`
  - `member_kind`: `field`, `method`, `override`, `reflect`, `method+override`, or `field+reflect`
  - `classification`: `same-in-b1.7.3`, `renamed`, `signature-changed`, `behaviour-changed`, or `1.2.5-only`
  - `b173_target`: `-` for `1.2.5-only`, otherwise mapped Beta 1.7.3 member (`net/minecraft/...#...`)
  - `correspondence_check`: raw `era-correspondence 1` check token (`agree`, `agree-override`, `calamus-only`, `retromcp-only`, `disagree`, or `absent`)
  - `shift_kinds`: `-` or `;`-separated `era-delta` semantic shift kinds and structural notes
  - `feature_bucket`: `-` for mapped members, or one of the `20` `1.2.5-only` bucket names
  - `evidence_status`: corpus evidence status from `mod-surface-1.2.5-union.tsv`
  - `local_mods`, `community_mods`, `union_mods`: deduplicated calling-mod counts per corpus
