---
title: Minecraft 1.2.5 bridge backport surface
description: Classification of vanilla Minecraft 1.2.5 members called by 1.2.5 mods against Beta 1.7.3 correspondence and era-delta semantic shift rules, plus feature buckets for 1.2.5-only translation scope.
status: stable
since: 2.0
---

# Minecraft 1.2.5 bridge backport surface

Worldline builds its 1.2.5-to-Beta-1.7.3 bridge against the called vanilla 1.2.5 member set from
[the 1.2.5 mod-surface census](mod-surface-1.2.5.md). The canonical vanilla-only ledger lives at
[`census/subsystems/backport-surface-1.2.5.tsv`](../../census/subsystems/backport-surface-1.2.5.tsv)
and contains strictly vanilla member names, classifications, semantic shifts, feature buckets, and
aggregate calling-mod counts (never third-party mod identifiers or filenames).

## Inputs and deduplication

`ModScan backport-surface` merges member calls from the local, community, and union 1.2.5 corpora
against the Calamus [`era-correspondence 1`](../../contracts/formats/era-correspondence.format) table and the official 1.2.5
and Beta 1.7.3 JAR bytecode graphs (`EraJarIndex` and `EraDeltaClassifier`).

```sh
java -Xmx1g census/mod-surface/modscan/ModScan.java backport-surface \
  --out census/subsystems/backport-surface-1.2.5.tsv \
  --local-report-dir local/reports/backport-surface-1.2.5
```

From the <!-- worldline:value modsurface.125.union.total -->4,307<!-- /worldline:value --> raw rows in
[`mod-surface-1.2.5-union.tsv`](../../census/mod-surface/mod-surface-1.2.5-union.tsv):

1. <!-- worldline:value modsurface.125.union.kind.class -->501<!-- /worldline:value --> `class` entries are excluded because classification operates at member granularity.
2. `6` bundled JSON parser members under `argo/jdom/*` (across `6` raw rows) are excluded via
   `EraJarIndex.isBundledLibrary`: those library classes live in `minecraft-1.2.5-client.jar`
   under obfuscated names (`fw`, `pu`, `fd`, `kq`) and exist in Beta 1.7.3 as `net/minecraft/src/J_*`.
3. <!-- worldline:value backport.merged_overlaps -->519<!-- /worldline:value --> overlapping `(method, override)` rows sharing the same `mc125_member` signature are merged
   into one row (`member_kind = method+override`), while calling-mod counts are deduplicated over
   per-corpus `mod_groups` sets so `local_mods`, `community_mods`, and `union_mods` never
   double-count a mod that both calls and overrides a method.

This yields **<!-- worldline:value backport.total -->3,281<!-- /worldline:value --> unique Mojang vanilla 1.2.5 members** across `69` distinct union mod groups.

## Classification counts

Each of the <!-- worldline:value backport.total -->3,281<!-- /worldline:value --> members is assigned to one primary category in priority order
(`1.2.5-only` -> `signature-changed` -> `behaviour-changed` -> `same-in-b1.7.3` / `renamed`):

| Classification | Members | Bridge action |
| --- | ---: | --- |
| `same-in-b1.7.3` | <!-- worldline:value backport.cls.same-in-b1.7.3 -->1,979<!-- /worldline:value --> | Direct match in Beta 1.7.3 (identical name, descriptor, and semantics) |
| `renamed` | <!-- worldline:value backport.cls.renamed -->266<!-- /worldline:value --> | Remapped owner or member name; compatible descriptor and semantics |
| `signature-changed` | <!-- worldline:value backport.cls.signature-changed -->80<!-- /worldline:value --> | Matching counterpart with altered descriptor, parameters, or return type |
| `behaviour-changed` | <!-- worldline:value backport.cls.behaviour-changed -->75<!-- /worldline:value --> | Matching signature whose runtime semantics or data layout shifted between eras |
| `1.2.5-only` | <!-- worldline:value backport.cls.1.2.5-only -->881<!-- /worldline:value --> | Absent in Beta 1.7.3 (or RetroMCP screen collision); requires translated 1.2.5 logic |
| **Total** | **<!-- worldline:value backport.total -->3,281<!-- /worldline:value -->** | |

By raw `era-correspondence 1` check status: `agree` (<!-- worldline:value backport.corr.agree -->2,198<!-- /worldline:value -->), `agree-override` (<!-- worldline:value backport.corr.agree-override -->4<!-- /worldline:value -->),
`calamus-only` (<!-- worldline:value backport.corr.calamus-only -->164<!-- /worldline:value -->), `disagree` (<!-- worldline:value backport.corr.disagree -->5<!-- /worldline:value -->), `retromcp-only` (<!-- worldline:value backport.corr.retromcp-only -->32<!-- /worldline:value -->), and `absent` (<!-- worldline:value backport.corr.absent -->878<!-- /worldline:value -->).

### Boundary cases handled explicitly

- **Non-virtual constructor targets (`2` members):** `BlockFence#<init>:(IILnet/minecraft/src/Material;)V`
  and `BlockFlower#<init>:(IILnet/minecraft/src/Material;)V` matched `Block#<init>` via supertype
  fallback in the generic table because `<init>` is not inherited in JVM bytecode. The classifier
  resolves them directly to `BlockFence#<init>:(II)V` and `BlockFlower#<init>:(II)V` under
  `signature-changed`.
- **RetroMCP `GuiMultiplayer` screen collision (<!-- worldline:value backport.shift.retromcp-screen-collision -->3<!-- /worldline:value --> members):** RetroMCP reused
  `net/minecraft/src/GuiMultiplayer` for the 1.2.5 server list (`acp`), whereas Beta 1.7.3 uses
  that RetroMCP name for direct-connect (`GuiScreenServerList` in 1.2.5). Those <!-- worldline:value backport.shift.retromcp-screen-collision -->3<!-- /worldline:value --> `retromcp-only`
  members (`<init>`, `actionPerformed`, `onGuiClosed`) are classified as `1.2.5-only` with
  `shift_kinds = retromcp-screen-collision` in bucket `networking-1.2.5`.
- **Subclass-inherited Beta 1.7.3 methods (<!-- worldline:value backport.shift.inherited-in-b1.7.3 -->14<!-- /worldline:value --> members):** Entries whose 1.2.5 owner keeps its
  Beta 1.7.3 class name while Calamus points to the defining superclass (`BlockFence#setBlockBoundsBasedOnState`,
  `EntityAnimal#canDespawn`, etc.) carry `inherited-in-b1.7.3` in `shift_kinds` and are classified
  by member name/behaviour equivalence (`same-in-b1.7.3`, `renamed`, or `behaviour-changed`) rather
  than treated as renamed classes.
- **Combined signature + semantic shifts (<!-- worldline:value backport.combined_sig_shifts -->7<!-- /worldline:value --> members):** <!-- worldline:value backport.combined_sig_shifts -->7<!-- /worldline:value --> `signature-changed` entries also
  exhibit `anvil-vs-mcregion-semantics` (`2` `Chunk` methods) or `1.2.5-subsystem-semantics` (`7`
  `DamageSource` / `EntityLiving` / `ItemStack` / `Tessellator` methods); both facts are recorded
  in `shift_kinds` while `classification` stays `signature-changed`.

## Semantic shift breakdown

Semantic shift detection combines `EraDeltaClassifier` checks with bytecode field/class reference
analysis (`ItemStack#stackTagCompound`, `ExtendedBlockStorage`, `Chunk#storageArrays`,
`Chunk#blockBiomeArray`, Protocol 29 changed packets, and 1.2.5 subsystem classes) across both
`behaviour-changed` (<!-- worldline:value backport.cls.behaviour-changed -->75<!-- /worldline:value -->) and `signature-changed` (<!-- worldline:value backport.combined_sig_shifts -->7<!-- /worldline:value -->) rows:

| `shift_kinds` token | Occurrence count | Meaning |
| --- | ---: | --- |
| `1.2.5-subsystem-semantics` | <!-- worldline:value backport.shift.1.2.5-subsystem-semantics -->49<!-- /worldline:value --> | Touches 1.2.5-era subsystems (`DamageSource`, potions, food, AI, `OpenGlHelper`) |
| `height-256-vs-128` | <!-- worldline:value backport.shift.height-256-vs-128 -->16<!-- /worldline:value --> | Height constants or coordinates shifted from 128 to 256 |
| `anvil-vs-mcregion-semantics` | <!-- worldline:value backport.shift.anvil-vs-mcregion-semantics -->7<!-- /worldline:value --> | Anvil 16x16x16 section storage, biome arrays, or `Packet51` layout |
| `block-ids-4096-vs-256` | <!-- worldline:value backport.shift.block-ids-4096-vs-256 -->5<!-- /worldline:value --> | Extended block ID array/range semantics vs 8-bit Beta 1.7.3 block IDs |
| `item-nbt-semantics` | <!-- worldline:value backport.shift.item-nbt-semantics -->4<!-- /worldline:value --> | Reads/writes `ItemStack.stackTagCompound` (absent on Beta 1.7.3 stacks) |
| `protocol-29-vs-14` | <!-- worldline:value backport.shift.protocol-29-vs-14 -->1<!-- /worldline:value --> | Protocol 29 wire payload changes (`Packet51MapChunk#chunkData`, `Packet52MultiBlockChange#metadataArray`) |
| `inherited-in-b1.7.3` | <!-- worldline:value backport.shift.inherited-in-b1.7.3 -->14<!-- /worldline:value --> | Target resolves via superclass inheritance in Beta 1.7.3 (structural note) |
| `retromcp-screen-collision` | <!-- worldline:value backport.shift.retromcp-screen-collision -->3<!-- /worldline:value --> | RetroMCP `GuiMultiplayer` collision; forces `1.2.5-only` (structural note) |

## Feature buckets for `1.2.5-only` members

Every `1.2.5-only` member (<!-- worldline:value backport.cls.1.2.5-only -->881<!-- /worldline:value --> total) is partitioned deterministically across <!-- worldline:value backport.buckets -->20<!-- /worldline:value --> feature buckets.
Calling-mod counts below are distinct set unions per bucket (`local` max `5`, `community` max `65`,
`union` max `69` mods across `61` union mod groups):

| Feature bucket | Members | Local mods | Community mods | Union mods |
| --- | ---: | ---: | ---: | ---: |
| `enchanting` | <!-- worldline:value backport.bucket.enchanting.members -->82<!-- /worldline:value --> | 1 | 14 | 15 |
| `potions` | <!-- worldline:value backport.bucket.potions.members -->66<!-- /worldline:value --> | 3 | 20 | 22 |
| `xp` | <!-- worldline:value backport.bucket.xp.members -->19<!-- /worldline:value --> | 1 | 7 | 8 |
| `the-end` | <!-- worldline:value backport.bucket.the-end.members -->12<!-- /worldline:value --> | 3 | 17 | 19 |
| `hunger` | <!-- worldline:value backport.bucket.hunger.members -->31<!-- /worldline:value --> | 2 | 20 | 22 |
| `anvil-chunks` | <!-- worldline:value backport.bucket.anvil-chunks.members -->18<!-- /worldline:value --> | 2 | 13 | 15 |
| `height-256` | <!-- worldline:value backport.bucket.height-256.members -->4<!-- /worldline:value --> | 2 | 9 | 11 |
| `ids-4096` | <!-- worldline:value backport.bucket.ids-4096.members -->2<!-- /worldline:value --> | 0 | 1 | 1 |
| `biomes-worldgen` | <!-- worldline:value backport.bucket.biomes-worldgen.members -->88<!-- /worldline:value --> | 2 | 13 | 15 |
| `entity-ai` | <!-- worldline:value backport.bucket.entity-ai.members -->125<!-- /worldline:value --> | 2 | 10 | 12 |
| `villages-npcs` | <!-- worldline:value backport.bucket.villages-npcs.members -->10<!-- /worldline:value --> | 1 | 4 | 5 |
| `creative-mode` | <!-- worldline:value backport.bucket.creative-mode.members -->15<!-- /worldline:value --> | 2 | 14 | 16 |
| `damage-sources` | <!-- worldline:value backport.bucket.damage-sources.members -->21<!-- /worldline:value --> | 2 | 10 | 12 |
| `rendering-lightmap-models` | <!-- worldline:value backport.bucket.rendering-lightmap-models.members -->84<!-- /worldline:value --> | 5 | 29 | 33 |
| `networking-1.2.5` | <!-- worldline:value backport.bucket.networking-1.2.5.members -->33<!-- /worldline:value --> | 3 | 13 | 16 |
| `item-nbt-and-actions` | <!-- worldline:value backport.bucket.item-nbt-and-actions.members -->47<!-- /worldline:value --> | 5 | 28 | 32 |
| `blocks-items-1.2.5` | <!-- worldline:value backport.bucket.blocks-items-1.2.5.members -->66<!-- /worldline:value --> | 4 | 23 | 26 |
| `mobs-entities-1.2.5` | <!-- worldline:value backport.bucket.mobs-entities-1.2.5.members -->66<!-- /worldline:value --> | 3 | 20 | 22 |
| `gui-inventory-1.2.5` | <!-- worldline:value backport.bucket.gui-inventory-1.2.5.members -->36<!-- /worldline:value --> | 4 | 35 | 38 |
| `core-world-math-1.2.5` | <!-- worldline:value backport.bucket.core-world-math-1.2.5.members -->56<!-- /worldline:value --> | 2 | 16 | 18 |
| **Distinct `1.2.5-only` union** | **<!-- worldline:value backport.cls.1.2.5-only -->881<!-- /worldline:value -->** | **5** | **52** | **56** |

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
