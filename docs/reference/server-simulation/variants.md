---
title: Server simulation loader variants
description: The loaders and probe mods that run on the server lockstep, and how each is checked.
status: stable
since: 2.0
---

# Server simulation loader variants

Part of [Server simulation](../server-simulation.md).

## Mod variants

Mods are variants of the `server-simulation` domain, never domains of their own. Each variant has a
schema-3 PIN at `evidence/b1.7.3/<variant>/server-simulation/PIN` that is both the binding and the
input of the run: `loader.N`, `library.N` and `mod.N` (`id@sha256` of a descriptor; the file
must sit in `local/mods/<sha256>/`), `loader.launch` (`jar-mod` or `knot`), `loader.hooks`, `mod.config.dir` (a
first-party directory copied into the run's `config/`, or `-`) or `mod.config.pins` (a first-party
`key=value` file the `.cfg` files are generated from, see [1.2.5 mod variants](../mods-1.2.5.md)) and
`mod.config.sha256`, `claim`, and every hazard the agent may meet (`hazard.N`, with
`hazard.N.reason`). The frozen hashes are `traces.sha256` next to the PIN, one `case sha256` line
each.

```text
java gate/Gate.java --server-lockstep verify-modloadermp        # loader-neutral
java gate/Gate.java --server-lockstep verify-modloadermp+probe  # the probe mod
java gate/Gate.java --server-lockstep verify-stationapi         # Knot, loader-neutral
java gate/Gate.java --server-lockstep verify-stationapi+probe   # the StationAPI probe
java gate/Gate.java --server-lockstep verify-ornithe            # Knot (Calamus gen2), loader-neutral
java gate/Gate.java --server-lockstep verify-ornithe+probe      # the Ornithe probe
java gate/Gate.java --server-lockstep verify-ornithe --game 1.2.5 # Knot (Calamus gen2 1.2.5), loader-neutral
java gate/Gate.java --server-lockstep freeze-VARIANT            # rewrite traces.sha256
java gate/Gate.java --server-lockstep baseline-VARIANT          # diff against loader-neutral
java gate/Gate.java --server-lockstep modgen-VARIANT-SEED-TICKS # generate v3 mod script
WORLDLINE_LOCKSTEP_CASE=NAME ... verify-VARIANT                           # one case, unchecked
```

### Local-only third-party mod variants

Third-party mod archives, descriptors, scripts, PINs, traces and coverage reports stay strictly
under gitignored `local/` and are never committed:

- Copy [loaders/mods/TEMPLATE.properties.example](../../../loaders/mods/TEMPLATE.properties.example)
  to `local/artifacts/mods/<id>.properties` (or a directory named by `mod.descriptors.dir` in the
  local PIN or `WORLDLINE_LOCKSTEP_DESCRIPTORS`), and place the archive in
  `local/mods/<expected.sha256>/<filename>`.
- Place the schema-3 PIN at `local/evidence/<game>/<variant>/server-simulation/PIN` (or under
  `WORLDLINE_LOCKSTEP_EVIDENCE_ROOT`). Committed `evidence/` takes precedence when both exist.
- Optional PIN keys for local variants: `mod.descriptors.dir` (extra descriptor directory),
  `mod.scripts.dir` (where `*.script` files live if not next to the PIN) and `baseline.variant`
  (loader-neutral variant to diff against; defaults to the prefix before `+`).
- `freeze-VARIANT` on a local PIN rewrites its `traces.sha256` and seals its `evidence.sha256`.
- `baseline-VARIANT` runs the loader-neutral baseline's frozen vanilla cases on `VARIANT` and
  reports byte-for-byte matches, `pk`-only differences or the first divergent tick and line.
- `modgen-VARIANT-SEED[-TICKS]` reads registered namespaced block, item and entity ids owned by
  the variant's mods from `r` snapshot lines in `WORLDLINE_LOCKSTEP_MOD_REGISTRY` (or explicit
  lists in `WORLDLINE_LOCKSTEP_MOD_IDS`) and writes a deterministic `lockstep-script 3` file (to
  `WORLDLINE_LOCKSTEP_SCRIPT_OUT` or `.worldline/lockstep/`).
- With `WORLDLINE_LOCKSTEP_COVERAGE=1`, run 1 of a jar-mod or knot variant runs under JaCoCo
  0.8.12 after `LockstepAgent` (matching run 2 byte-for-byte), and `ServerLockstepModCoverage`
  reports each pinned `mod.N` archive's own classes, per run and merged over the variant's cases,
  as TSVs under gitignored `local/reports/mods-<game>/`.

Each run directory is laid out as the loader expects: the loader archives are copied into it (on
the classpath ahead of the official JAR, the jar-mod install order), mod archives into `mods/` and
the configuration into `config/`; the agent hashes every archive again. Jar-mod loader and mod
classes carry official obfuscated names, so such a variant runs the official twin only, twice, and
the two traces must be byte-identical; the mapped twin is not run. A `knot` variant runs the
intermediary twin twice the same way (see [StationAPI server](#stationapi-server-knot)).

| Claim | Cases | Check |
| --- | --- | --- |
| `loader-neutral` | the vanilla cases the manifest's `VARIANT/server-simulation.cases` lists (every vanilla case without it), unchanged | each trace equals the frozen vanilla trace, or the PIN explains the difference (below) |
| `native-era` | the version-3 scripts next to the PIN | each trace equals its frozen hash; a script with `# lockstep: publish-trace` also publishes its trace |

A loader-neutral PIN may list `neutral.difference.CASE` (the traces are equal once the fields in
`neutral.mask` are masked; `pk` masks the packet summary of `p` lines) or `neutral.divergence.CASE`
with `neutral.divergence.CASE.tick` (the masked traces first differ inside that tick). The check
compares against the vanilla trace in `.worldline/lockstep`, or runs vanilla again.

### JDK decision

Risugami's ModLoader reflects on `Field.modifiers` to clear `final`, which JDK 12+ hides. `HashMap`
and `HashSet` iteration order is part of the evidence, so a loader-neutral comparison is only
meaningful on the same JVM. The Beta 1.7.3 evidence of vanilla and of these loaders is recorded on
Temurin 8 ([game JDK](../game-jdk.md)). The oracle can also run ModLoader on JDK 21: in loader and mod classes only, `LockstepAgent` routes `Class.getPackage`
(null for the unnamed package, as on Java 8; JDK 9+ returns a package named `""`, and ModLoader
would then load mods as `.mod_Name`), `Class.getDeclaredField`, `Field.getInt`, `Field.setInt` and `Field.set` to `LockstepReflection`,
which answers `getDeclaredField(Field.class, "modifiers")` with a sentinel, keeps the modifiers a
loader writes through it, and writes a static final field whose `final` the loader cleared through
`sun.misc.Unsafe`, as the Java 8 hack allowed. Every other call is the plain reflective call. Game
classes are not touched. On JDK 21, `ModLoader` also needs `--add-opens java.base/java.net=ALL-UNNAMED` for
`URLClassLoader.addURL`, which mod variants pass.

### ModLoaderMP server

Variant `modloadermp`: the ModLoaderMP server 1.7.3 unofficial v2 overlay
(`modloadermp-server-b1.7.3`) with no mods. It replaces `MinecraftServer`, `EntityTracker`,
`EntityTrackerEntry`, `ChunkProviderServer`, `NetLoginHandler`, `ConsoleCommandHandler`,
`BlockDispenser`, `TileEntityFurnace`, `SlotFurnace` and `SlotCrafting` with recompiled copies
that call into `ModLoader` and `ModLoaderMp`. The driver calls `ModLoader.Init(server)` where the
patched `startServer` does (after the console handler) and `ModLoader.OnTick(server)` once before
each tick (`LockstepLoaderHooks`). The real run loop calls `OnTick` once per loop pass, a
wall-clock rate; hooks registered with `useClock` true fire once per world-time change either way,
and the oracle fixes the others at one call per tick.

Differences the loader introduces, as listed in its PIN:

- At login `ModLoaderMp.HandleAllLogins` sends its mod-check `Packet230ModLoader` (0xE6) to the
  player. Ten cases differ only in the `pk` summaries of `p` lines (`nether`, four
  `generated-*` cases and the six `mp-*` cases other than `mp-boats-fishing-sleep`).
- The recompiled `ConsoleCommandHandler` runs `/time set` through `World.setWorldTime` (`dp.a(J)`)
  where the official class calls the variant that also shifts scheduled ticks (`dp.b(J)`). Cases
  whose scripts set the time (`generated-17320110801` in tick 382, `generated-17320110803` in 197,
  `players-actions` in 149, `mp-boats-fishing-sleep` in 438) diverge in that tick: the pending
  tick times stay where they were, so scheduled ticks fire at other times.

Hazards the overlay carries are listed with reasons in its PIN: hash iteration the official classes
already do over value-hashed keys, clock reads in `MinecraftServer` methods the driver replaces,
StatList registration, and two identity-keyed maps (`inGameHooks` keyed by `BaseMod`, tracker
registrations keyed by `Class`) that are deterministic only with at most one entry. A mod set with
two hooked mods would need those maps neutralized first. ModLoader also lists `mods/` with
`File.listFiles`, whose order is the file system's; every variant here has at most one mod.

### ModLoaderMP probe

Variant `modloadermp+probe` adds the first-party probe `worldline-probe-modloader-server`
(`loaders/probes/modloader`, see [probe mods](../probe-mods.md)) and its fixed configuration
(`loaders/probes/modloader/config`). Its case `probe-surfaces` (version 3, 200 ticks) covers:

| Surface | What the trace shows |
| --- | --- |
| registration | `r block 210 worldline-probe-modloader-server:worldlineProbeBlock`, item 12010, entity 110 `WorldlineProbeWalker`, tile `WorldlineProbeTE` |
| worldgen hook | `GenerateSurface` puts one probe block into stone in each of the 625 preloaded chunks (`h` lines, `te` lines at setup) |
| block | probe blocks placed by `set` and `pset` with namespaced ids; scheduled and random ticks advance metadata (`b` lines) |
| tile entity | every probe tile entity's NBT hash changes as it ticks (`te` lines) |
| entity | two walkers spawned by name and by namespaced id; their seeded walk (`e` lines with `nbt=`) |
| item | two right-clicks while standing on a probe block: damage 1 then 2, a scheduled tick, an 0xE6 packet each |
| recipe | the shaped recipe crafted in a workbench by window clicks; the result lands in the hotbar (`p` line) |
| packets | `k` lines: ModLoaderMP's mod check (`modloadermp:289477112/0`), the probe's login and item packets (`modloadermp:1700460544/1`) |

The trace is about 9 MB (the worldgen tile entities tick every tick), so it is frozen by hash only.
The probe creates no unseeded generator, so the `mod` Random role is not exercised by this case.
Case `probe-c2s` (version 3, 20 ticks) exercises C2S `0xE6` delivery to
`mod_WorldlineProbe.HandlePacket` via `mpkt` (both populated and empty payload arrays).

### StationAPI server (Knot)

Variant `stationapi`: the official server JAR under Fabric loader 0.19.3 (Babric's runtime) with
StationAPI 2.0.0-alpha.6.5 and no other mod (`loader.launch=knot`). The JVM runs
`net.fabricmc.loader.impl.launch.knot.KnotServer` with the loader, the Babric intermediary
mappings, the fifteen pinned runtime libraries (`library.N` in the PIN: ASM, sponge-mixin, log4j
with the slf4j bridge, guava, failureaccess, gson, commons-lang3, commons-io) and the official JAR on
the classpath, and StationAPI in `mods/`. Fabric remaps the game to the intermediary namespace in
`.fabric/remappedJars/`, extracts StationAPI's nested archives into `.fabric/processedMods/` and
applies the mixins; then `LockstepAgent` replaces the body of `MinecraftServer.main` with a call to
`IntermediaryLockstepMain.main`, so the twin runs where the server would.

The intermediary twin is not written by hand. `LockstepRemap` reads the compiled official twin and
renames every official class, field and method it references to its intermediary name from the
pinned `babric-intermediary-b1.7.3` mappings (namespace `serverOfficial` to `intermediary`),
looking members up through the official class hierarchy; `OfficialLockstepX` becomes
`IntermediaryLockstepX`. The twin names a few private fields by string for reflection; a string
right after a class constant is renamed as a field of that class, and the tool fails when there is
no single such field. The Random-role table uses class literals, so it is renamed too.

Policy and agent under Knot:

| Source | Treatment |
| --- | --- |
| the remapped game JAR | pinned by `loader.remapped.sha256`, a content hash (HexDigest SHA-256 of the sorted `name<TAB>sha256` lines of its entries; Fabric writes the file with fresh timestamps), checked when its first class is defined |
| `.fabric/processedMods/*.jar` | must hash like an archive nested (`META-INF/jars`, recursively) in a pinned archive; its id is `PARENT!NAME` |
| game classes | the seeded-Random rewrite; hazards are scanned after Mixin and only those the untouched class does not have count; a method Mixin merged in gets the `mod` Random role |
| loader, library and mod classes | hazard scan and the rewrite; the Java 8 reflection shims are not applied |

A vanilla script has no `mod-seed`, so a loader-neutral variant gives one in `loader.mod-seed`
(StationAPI's world decorator creates a generator it reseeds before every use). A PIN may list
`hazard.archive.N` (an archive id, or a nested archive's file name) with a reason: every hazard of
that archive's classes. The `stationapi` PIN does so for the logging libraries and for guava, gson,
fastutil, mixinextras and datafixerupper; it lists StationAPI's own hazards, Caffeine's and those
its mixins add to game classes one by one. `WORLDLINE_LOCKSTEP_COLLECT=1` with
`WORLDLINE_LOCKSTEP_CASE` prints every unlisted hazard instead of stopping; such a run is never
checked or frozen. The agent's scan sees `java.util` hash containers only; fastutil's own hash
maps, which StationAPI's registries use, are not scanned, so two processes per case and the
vanilla comparison are the check there.

The StationAPI headless agent (see [StationAPI headless](../stationapi-headless.md)) runs first, so
`Util.createWorker` returns its inline executor and the data and tag reload runs on `main`; every
log line of a run comes from `main`.

Fabric's own hook runs the mod entrypoints inside the `MinecraftServer` constructor. StationAPI's
mixins into the bodies the driver replaces are private handler methods of `MinecraftServer`, which
`LockstepLoaderHooks` (`stationapi`) calls by name suffix where the patched body would:
`stationapi_registerServerEntityTrackers` after the two trackers; `stationapi_loadData`,
`stationapi_endInit` and `stationapi_freeze` after the seed is read; in initWorld
`stationapi_modifyDimensionsSize` (the world count), `stationapi_flatten` (the save handler),
`stationapi_captureDimensionIndex`, `stationapi_modifyOverworldId` and
`stationapi_instantiateOtherServerWorld`; `stationapi_endTick` at the end of doTick. Twin code
that differs only under a loader:

- StationAPI registers dimension 1 (the sky), so initWorld builds three worlds. With `nether 1` the
  driver preloads and ticks every world past the nether too (`LockstepGame.extraDimensions`), as
  initWorld and doTick do; it is not observed. World instance n from 2 seeds its generators with
  `nether-dist-seed + n - 1` and `nether-rand-seed + n - 1`.
- StationAPI's flattened chunks leave the vanilla block, metadata and light arrays null; the twin
  then builds the same arrays through the chunk's getters (`Chunk.getBlockID`,
  `getBlockMetadata`, `getSavedLightValue`) and fails on a block id above 255.

Differences the loader introduces, as listed in its PIN:

- `world-only`, `generated-inputs`, `arrow-explosion`, `mushroom-spread` and `block-physics` equal
  the vanilla traces.
- At login StationAPI sends each player one more server-to-client packet (a 0xFE managed packet;
  the `stationapi+probe` `k` lines show the login set). On the Beta 1.7.3 writer schedule it pushes
  the drain of the login tick past the 5120-byte socket buffer, which flushes `Packet1Login` and
  the packets before the overflow a tick early: the client plays from tick 3 instead of tick 4,
  and what it sends from then on differs. Every case with a client that does not already differ
  at setup first diverges in tick 3: `generated-17320110800`, `generated-17320110801`,
  `generated-17320110804`, `generated-17320110900`, `players-actions`,
  `mp-blocks-containers-world`, `mp-boats-fishing-sleep`, `mp-minecarts-rails`,
  `mp-nether-edges`, `mp-pvp-wolves-handoff` and `mp-redstone-pistons`. With the old immediate
  send six of them differed only in `pk`.
- StationAPI registers dimension 1 (the sky), so its initWorld builds a third world; with
  allow-nether on it is preloaded after the nether and ticked, and its generation and mobs draw
  from the shared `Math.random()` generator and entity ids. `nether`, `generated-17320110802` and
  `generated-17320110803` diverge in the setup state (the `Math.random()` state after the sky
  world's preload). In `generated-17320110804` and `mp-nether-edges` the sky world showed in
  ticks 4 and 7 before the writer schedule; the login divergence now comes first.
- StationAPI binds its block and item tags in `MinecraftServerMixin#stationapi_loadData`, inside
  `startServer`, and only registries that exist then get tags. The official `main` runs
  `StatList.func_27092_a` first (offset 0, see [Main prefix](determinism.md#main-prefix)), so `Block` and `Item`
  have registered `stationapi:blocks` and `stationapi:items` by then. Before the twins made that
  call, every tag stayed empty, which caused four divergences: fire on netherrack in
  `block-physics` (tick 202, `BlockTags.INFINIBURN`), the stick that never lit the furnace in
  `mp-blocks-containers-world` (`ItemTags.WOODEN_STICKS`) and the plank recipes in
  `players-actions` and `generated-17320110900` (`ItemTags.PLANKS`). With the call,
  `block-physics` equals vanilla and the furnace and the recipes behave as in vanilla.
- One real StationAPI difference remains in `mp-blocks-containers-world`, after its tick-3 login
  shift: bone meal on grass in tick 290. `station-items-v0` `DyeItemMixin#stationapi_onBonemealUse`
  cancels `ItemDye.onItemUse` and runs `BonemealAPI#generate`, which uses 10:1:1 weights instead of
  vanilla's 27:2:1, draws from `World.rand` instead of `Item.itemRand`, samples a uniform 7x5x7 box
  and starts at the clicked face, so tall grass (`31:1`) grows where vanilla grows a dandelion
  (`37:0`).
  See [StationAPI divergence root causes](../stationapi-divergences.md) for bytecode and
  runtime proof.

Neutralized rather than listed: StationAPI's reload executors (the headless agent), its world
decorator's generator (`loader.mod-seed`; it is reseeded before each use), and identity hash
codes. StationAPI's registry sync iterates fastutil `Reference2IntOpenHashMap`s, whose order
follows `System.identityHashCode`, so its login packet differed between two processes; knot
processes run with `-XX:+UnlockExperimentalVMOptions -XX:hashCode=2` (every identity hash is 1,
so identity-keyed containers iterate in insertion order). Vanilla runs never pass the flag.

### StationAPI probe

Variant `stationapi+probe` adds the first-party probe `worldline-probe-stationapi`
(`loaders/probes/stationapi`, see [probe mods](../probe-mods.md)), which has no configuration. Its case
`probe-surfaces` (version 3, 200 ticks, about 10 MB, frozen by hash only) covers:

| Surface | What the trace shows |
| --- | --- |
| registration | `r block 256 worldline-probe-stationapi:worldline.probe_block`, item 2258, the unnumbered entity `worldline:probe_walker`, tile `worldline:probe_block_entity` |
| worldgen hook | `WorldGenEvent.ChunkDecoration` puts one probe block (id 256, so those chunks carry 65536-byte id arrays) into stone in each preloaded chunk |
| block | probe blocks placed by `set` and `pset` with namespaced ids; scheduled and random ticks advance metadata (`b` lines with id 256) |
| block entity | every probe block entity's NBT hash changes as it ticks (`te` lines) |
| entity | two walkers spawned by namespaced id; their seeded walk (`e` lines with `nbt=`) |
| item | two right-clicks while standing on a probe block: damage 1 then 2 (`hot=` of the `p` line), a scheduled tick, a message each |
| packets | `k` lines: the login set (`stationapi:0`, `:12`, `:15`), the probe's login and item messages (`stationapi:16/worldline:probe_event`), StationAPI's entity spawn messages and its chunk and block packets (`stationapi:6` to `:9`) |

The scripted vanilla client's workbench placement places no block under StationAPI, so no
workbench window opens and the recipe clicks act on the player inventory: the probe recipe is
not crafted (open item, separate from the empty-`ItemTags` crafting divergence above). Case
`probe-c2s` (version 3, 20 ticks) exercises C2S `0xFE` `MessagePacket` delivery to
`WorldlineProbeMod.handleProbeMessage` via `mpkt` (both populated and all-null array payloads).

### Ornithe server (Knot, Calamus gen2)

Variant `ornithe`: the official Beta 1.7.3 server JAR under Fabric loader 0.19.3 with OrnitheMC's
Calamus intermediary gen2 (`calamus-intermediary-gen2-b1.7.3`, Tiny v2) and no mods
(`loader.launch=knot`, `loader.hooks=none`). Its PIN declares only the six libraries from
Ornithe's meta server profile (`asm-9.10.1` x5 and `sponge-mixin-0.17.3`) and the two official
generation-2 JVM properties (`-Dfabric.fixPackageAccess=true` and `-Dfabric.gameVersion=b1.7.3`
via `loader.jvm.1..2`), with no StationAPI headless agent and no `-XX:hashCode=2`. `LockstepRemap`
generates the intermediary twin directly from `calamus-intermediary-gen2-b1.7.3-v2.jar`
(`serverOfficial` to `intermediary`).

All nineteen current vanilla `server-simulation` cases run two matching intermediary processes and
equal the frozen vanilla traces byte-for-byte with zero neutral differences or divergences. Only
six bootstrap hazards from `mixinextras-fabric-0.5.4.jar` (nested in `fabric-loader-0.19.3`) are
met and listed in the PIN. For the full comparison with `stationapi` (Babric/Knot), see
[Babric and Ornithe server lockstep comparison](../babric-vs-ornithe.md).

### Ornithe probe

Variant `ornithe+probe` adds the first-party Ornithe probe `worldline-probe-ornithe`
(`loaders/probes/ornithe`, see [probe mods](../probe-mods.md)) plus Sponge Mixin's runtime libraries
(`guava-33.2.1`, `failureaccess-1.0.2`, `gson-2.10.1`). Its case `probe-surfaces` (version 3, 200
ticks, about 8.8 MB, frozen by hash only) exercises Fabric `main` and `server` entrypoints and
eight Sponge Mixins directly targeting Calamus gen2:

| Surface | What the trace shows |
| --- | --- |
| registration | `r block 210 worldline-probe-ornithe:worldlineProbeBlock`, item 12010, entity 110 `WorldlineProbeWalker`, tile `WorldlineProbeTE` |
| worldgen hook | `ChunkGeneratorMixin` places one probe block into stone in each preloaded chunk (`h` lines, `te` lines at setup) |
| block | probe blocks placed by `set` and `pset` with namespaced ids; scheduled and random ticks advance metadata (`b` lines with id 210) |
| block entity | every probe block entity's NBT hash changes as it ticks (`te` lines) |
| entity | two walkers spawned by name and by namespaced id, tracked via `EntityMapMixin` and `EntityTrackEntryMixin`; their seeded walk (`e` lines with `nbt=`) |
| item | two right-clicks while standing on a probe block: damage 1 then 2 (`hot=` of the `p` line), a scheduled tick, an `0xE7` packet each |
| recipe | the shaped recipe crafted in a workbench by window clicks; the result (`12010:1:0`) lands in the hotbar (`p` line on tick 110) |
| packets | `k` lines: the probe's `0xE7` login packet (`PlayerManagerMixin`, 73 bytes) and item-use packets (79 bytes each) |

### lazuli-loader (Knot, Ornithe host)

The lazuli-loader is the Java loader that runs the mods Lazuli runs (ModLoader and ModLoaderMP mods,
jar-mods) on the official JAR. It is a Fabric mod for the Ornithe host: its archive goes into
`mods/` beside the game under Knot (Calamus gen2), and the loader runs everything else through its
adapters. Its variants use `loader.launch=knot` and `loader.hooks=lazuli-loader`:

- The loader patches its own hook sites into game classes, through one Mixin config whose plugin
  runs the loader's transform pipeline, and only the sites some adapter listens to. Two sites sit in
  bodies the driver replaces: `server.started` (in `startServer`, where ModLoaderMP's `Init` is) and
  `server.tick` (at the top of each run-loop pass, where `OnTick` is). `LockstepLoaderHooks` fires
  each through `lazuli.loader.core.Hooks` at the same points it calls ModLoaderMP's, when the loader
  injected it.
- The loader remaps a ModLoader mod from official names and puts the copy on Knot's class path from
  `.lazuli/classpath/`. The agent accepts classes from such an archive only when the PIN pins its
  content hash (`loader.derived.N=ID SHA256 PATH`); `ID` owns its classes, so `r` lines keep the
  mod's namespace.
- A mod whose descriptor says `overlay=true` is a jar-mod: under the lazuli-loader it goes into
  `jarmods/` and `jarmods.list` in PIN order, the order the loader's jar-mod adapter installs it in.

| Variant | Claim | Cases | Reference |
| --- | --- | --- | --- |
| `lazuli-loader` | `loader-neutral` | the nineteen vanilla cases | vanilla |
| `lazuli-loader+probe` | `native-era` | `probe-surfaces`: the Ornithe probe beside the loader | `ornithe+probe` |
| `lazuli-loader+modloadermp` | `loader-neutral` | the nineteen vanilla cases, the ModLoaderMP adapter on with no mod (`loaders/probes/lazuli-loader/modloadermp-config`) | `modloadermp`, byte for byte |
| `lazuli-loader+modloadermp+probe` | `native-era` | `probe-surfaces`, `probe-c2s` | `modloadermp+probe` |
| `lazuli-loader+modloadermp+packdoctor` | `native-era` | `outcomes`: the seven Pack Doctor ModLoaderMP probes together | `modloadermp+packdoctor` |
| `modloadermp+jarmod` | `native-era` | `jarmod-surfaces`: the first-party jar-mod pair (`loaders/probes/jarmod`) merged by hand, on the ModLoaderMP jar-mod | none: the reference |
| `lazuli-loader+modloadermp+jarmod` | `native-era` | `jarmod-surfaces`: the same pair, installed A then B by the jar-mod adapter | `modloadermp+jarmod` |

The ModLoaderMP adapter reproduces the ModLoaderMP jar-mod's behaviour, including what its
recompiled classes change: the login mod check, and `/time` through `World.setTime`
(`modloader.quirk.time-set`, on by default). So `lazuli-loader+modloadermp` lists the same
`neutral.difference` and `neutral.divergence` cases and ticks as `modloadermp`, and each of its
traces hashes like `modloadermp`'s.

Local-only PINs run the same way for third-party ModLoaderMP mods: each
`local/evidence/b1.7.3/lazuli-loader+modloadermp+<mod>` names `equivalent.variant=modloadermp+<mod>`
and runs copies of its scripts (`mod.scripts.dir`).

### Cross-loader equivalence

`equivalent.variant` names the variant that runs the same cases under another loader
(`ServerLockstepEquivalence`). A `loader-neutral` variant's trace must hash like that variant's
frozen trace of the case. A `native-era` variant runs copies of its scripts that may differ only in
`loader`, `mod`, `mod-config` and comment lines; the trace repeats those lines, its `script` hash and
`end` line count follow from them, and `r` lines name a game class by its runtime name (obfuscated
under a jar-mod, intermediary under Knot). The mask drops those lines and the class name of
`minecraft`-owned `r` lines; every other line must be the same. `equivalent.<case>.sha256` pins the
SHA-256 of the reference's masked trace: a freeze runs the reference case, checks it against the
reference's frozen hash and prints the key, and a verify checks the run's masked hash against it.
