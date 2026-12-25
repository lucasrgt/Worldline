---
title: Server simulation
description: The server lockstep recorder: how the official Beta 1.7.3 and 1.2.5 dedicated servers are run tick by tick, the lockstep-script and lockstep-trace formats, the cases and the loader variants.
status: stable
since: 2.0
---

# Server simulation

This page was `docs/SERVER_LOCKSTEP.md`; frozen evidence and PIN comments still cite that path.

The lockstep oracle runs the official Beta 1.7.3 dedicated-server simulation tick by tick with no
socket, no wall clock in simulation state and no worker threads, and writes the observable world
and player state after every tick. A reimplementation replays the same script and diffs its own
state against the trace, so the first divergent tick and field are found directly.

```text
java gate/Gate.java --server-lockstep verify [--game b1.7.3|1.2.5]  # frozen evidence, 4 processes each
java gate/Gate.java --server-lockstep freeze [--game b1.7.3|1.2.5]  # rewrite the frozen evidence
java gate/Gate.java --server-lockstep NAME [--game b1.7.3|1.2.5]    # one evidence script, unchecked
java gate/Gate.java --server-lockstep generate-SEED[-TICKS]         # version-1 inputs (200 ticks)
java gate/Gate.java --server-lockstep world-SEED[-TICKS] [--game G] # generator (v2 b1.7.3 / v4 1.2.5)
java gate/Gate.java --server-lockstep suite-SEED-N-TICKS [--game G] # write generated-SEED.. evidence
WORLDLINE_LOCKSTEP_SCRIPT=path java gate/Gate.java --server-lockstep run [--game b1.7.3|1.2.5]
```

| Variable | Default | Effect |
| --- | --- | --- |
| `WORLDLINE_LOCKSTEP_GAME` | `b1.7.3` | target game version (`b1.7.3` or `1.2.5`); overridden by `--game` |
| `WORLDLINE_LOCKSTEP_PROCESSES` | 2 | twin JVMs running at once (1..4); each runs with `-Xmx1g` |
| `WORLDLINE_LOCKSTEP_PARALLEL` | half the slots, at most 4 | evidence scripts run at once (1..4), also with coverage |
| `WORLDLINE_LOCKSTEP_COVERAGE` | unset | `1` runs the first process of `WORLDLINE_LOCKSTEP_COVERAGE_TWIN` under JaCoCo |
| `WORLDLINE_LOCKSTEP_COVERAGE_TWIN` | `official` | `official` (b1.7.3 JAR) or `mapped` (debug line + branch coverage) |

Every run executes the script in two mapped processes (`MappedLockstepMain`, compiled against the
RetroMCP-recompiled server in `local/workspaces/b1.7.3/minecraft_server/bin`) and two official
processes (`OfficialLockstepMain`, compiled against the untouched server JAR named by
`games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties`, whose SHA-256 is checked). All four traces must be
byte-identical. Two runs per twin prove run-to-run determinism; mapped against official proves the
driver does not depend on decompiler artifacts. After agreement one copy is kept at
`.worldline/lockstep/<name>.trace`; the other runs and their world directories are deleted.
`verify` of the <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->118<!-- /worldline:value --> vanilla evidence scripts runs four processes per case under the shared 8-slot
host pool (`WORLDLINE_LOCKSTEP_PROCESSES=2`, four cases at once). A `freeze` runs four processes only for a
case without a valid 4/4 proof; it confirms every other case with one official process, which also gives its
coverage. See [freezing only what is new](../guides/verifying-changes-quickly.md#freezing-only-what-is-new).

## Pages

- [Server simulation formats](server-simulation/formats.md): The simulation boundary and versions 1 to 3 of lockstep-script and lockstep-trace.
- [Server simulation loader variants](server-simulation/variants.md): The loaders and probe mods that run on the server lockstep, and how each is checked.
- [Server simulation determinism](server-simulation/determinism.md): How the stepped server matches a real one, and which sources of chance are fixed.
- [Server simulation evidence](server-simulation/evidence.md): The frozen Beta 1.7.3 server cases and the searches that chose their seeds.
- [Server simulation coverage](server-simulation/coverage.md): Which branches of the Beta 1.7.3 server the cases run, and why the others do not run.
- [Server simulation for Minecraft 1.2.5](server-simulation/minecraft-1.2.5.md): Version 4 of the server lockstep: formats, evidence, coverage and Forge variants.

## Layout

| Path | Role |
| --- | --- |
| `oracles/server-simulation/ServerLockstep.java`, `ServerLockstepGame.java` | Builds both twins for `--game` (`b1.7.3` or `1.2.5`), runs four processes, compares, checks evidence |
| `oracles/server-simulation/ServerLockstepScripts.java` | Seeded version-1 script generator and `world-`/`generate-` selector router |
| `oracles/server-simulation/generator/` | Seeded generator: `LockstepGenerator` picks activities (v2 b1.7.3, v4 with `Generated125` for 1.2.5), `GeneratorPlan` holds the seeded stream and agenda, one `Generated*` class per input category |
| `oracles/server-simulation/ServerLockstepCoverage.java`, `ServerLockstepModCoverage.java`, `ServerLockstepSubsystems.java` | Optional JaCoCo coverage (official, mapped or per-mod archive on variants) and shared subsystem classification |
| `oracles/server-simulation/common/` | Name-independent driver (`LockstepDriver`, `LockstepWorldInputs`, `LockstepPlayerInputs`, `LockstepDigging`, `LockstepPlayerLine`, `LockstepAnvil`), scripted client (`LockstepClient`, `LockstepWire` Protocol 14 and 29), script parser, observer, trace writer, seeding |
| `oracles/server-simulation/ServerLockstepAgent.java` | Packages the agent JAR and writes each process's class-source policy |
| `oracles/server-simulation/launcher/` | Class loader of the twin (parent: the platform loader) |
| `oracles/server-simulation/agent/` | `-javaagent` that seeds every game `new Random()`, applies policy `noop`/`comparable` bridges and the `tickset` tree-bin probe (1.2.5), scans loader and mod classes for hazards and refuses unpinned classes (JDK-internal ASM) |
| `oracles/server-simulation/mapped/`, `official/` | Beta 1.7.3 name-dependent bindings: `LockstepGame` routes to `*LockstepWorlds`, `*LockstepPlayers`, `*LockstepInputs`, `*LockstepSinks`, `*LockstepRegistry` and the socketless `NetworkManager` |
| `oracles/server-simulation/mapped125/`, `official125/` | Minecraft 1.2.5 name-dependent bindings: Anvil 256-height chunks, three dimensions, Protocol 29 framing, foodStats, XP, active potions, enchantments and stack NBT |
| `evidence/b1.7.3/vanilla/server-simulation/` | Frozen Beta 1.7.3 scripts, SHA-256 files, coverage TSV and published `m1-world` trace |
| `evidence/1.2.5/vanilla/server-simulation/` | Frozen Minecraft 1.2.5 scripts, SHA-256 files, official-JAR JaCoCo `coverage.tsv` and schema-2 `PIN` |
| `oracles/server-simulation/ServerLockstepVariant.java`, `ServerLockstepVariants.java` | Mod variants: the PIN's loader and mod set, run directories, `verify-`/`freeze-VARIANT` |
| `oracles/server-simulation/common/LockstepLoaderHooks.java` | Loader entry points the driver calls, and which archive owns a class |
| `oracles/server-simulation/common/LockstepFlattened.java` | The vanilla arrays of a StationAPI chunk, read through its getters again only for a section whose raw storage changed |
| `oracles/server-simulation/common/LockstepLoginService.java`, `LockstepOwnStart.java` | The stand-in for the login check of `online-mode 1`; the log lines of the game's own start (`start server`) |
| `oracles/server-simulation/common/LockstepRegistry.java`, `LockstepTiles.java`, `LockstepNbt.java`, `LockstepModPackets.java` | Registry snapshot and namespaced ids (modded scripts), `te` lines (versions 3 and 4), canonical NBT hashes, `k` lines |
| `oracles/server-simulation/common/LockstepFaults.java`, `LockstepNbtTree.java` | Beta 1.7.3 fault inputs on the save and list files (`nbt`, `fault-file`, `fault-chunk`) and the first-party NBT codec they edit with |
| `oracles/server-simulation/{mapped,official}/*LockstepRegistry.java` | Name-dependent registry, tile-entity and NBT access |
| `oracles/server-simulation/remap/LockstepRemap.java` | Generates the intermediary twin from the compiled official twin and the pinned intermediary mappings (Babric or Ornithe Calamus gen2) |
| `oracles/server-simulation/ServerLockstepKnot.java` | The `knot` launch of a variant: generates the intermediary twin, builds the StationAPI headless agent when needed, starts `KnotServer` |

Only `LockstepGame` implementations, the network sink and the Random-role table differ between
twins; every decision about order, seeding and output lives in the shared code.

## Limits

- Version-1 scripts keep their idle anchor logged in without the network path.
- Clients have no physics beyond gravity and do not predict block changes; a move into a wall is
  corrected by the server's teleport, which the client echoes.
- `interact`/`attack` pick their target from server state (the nearest entity of a type), as an
  aiming client would see it; the client does not track entity spawn packets.
- Block changes are per-tick differences: a cell changed and restored inside one tick is invisible
  except through its consequences. Light is covered only by the periodic digests.
- Online mode, the `NetworkMasterThread` timeout, the send-queue overflow and the 1200-tick read
  timeout (every playing client sends a packet each tick) are not exercised.
- The writer schedule is one schedule the real server can have, not the only one: a 1.2.5
  writer's loops of a tick all run after the tick, so the tick's packets leave in `sendPacket`'s
  data and chunk alternation rather than interleaved with the tick, and the timer wakes of a Beta
  1.7.3 writer fall at the end of a tick.

## Open problems

- Beta 1.7.3: the earlier mapped-vs-official divergence on a bare `EntityArrow` hit by an
  explosion (`AxisAlignedBB.intersectsWith` / `cz.a` floating-point NaN-bias inversion) is resolved
  by Worldline's hash-pinned patched Fernflower build (`toolchains/artifacts/fernflower.properties`;
  see [recompile defects](../concepts/recompile-defects.md)). Bare `Arrow` spawns are re-enabled in
  `GeneratedWorldInputs`, and `arrow-explosion` freezes the regression in the lockstep suite.
- Minecraft 1.2.5: the bare-arrow explosion divergence (`fp.a`, the same NaN-bias inversion) is
  gone since the 1.2.5 workspace is recompiled with the patched Fernflower. A version-4 script
  with `@ 1 spawn 2 ~0 0 Arrow 0` and `@ 2 spawn 1 ~0 0 PrimedTnt 0` (the `world-only` header with
  `anchor none`) now matches in all 4 processes, the arrow taking `motionX=3fe8bc5631d6cd01` in
  both twins (trace `2669eced58903774441fe7aac7d8093fd04b743b3f0e654f1d8fd36bb29d0b7b`). Bare arrows,
  End boss fights (`EntityDragon` crystal destruction, death animation, egg, and exit portal), and
  1.2.5 weather/village/enchanting/brewing mechanics are exercised in the 24 tail scripts. See the
  [Minecraft 1.2.5 reference](mc-1.2.5.md).

### Intermediate light values

On a vanilla Beta version 1 or 2 script, `observe-light-updates 1` samples the first world-tick
light queue with at least two pending regions. The recorder copies the bounds of those two entries
before either is removed. Immediately after the first update returns, it reads sky and block light
in their union from already loaded cells, in coordinate order. The `midlight` lines appear under
the corresponding tick. Setup lighting, queue positions and Java object identities are outside
this observation. Scripts that omit the key keep their original trace bytes.

The `vanilla/lighting` entry runs through `--server-lockstep verify-lighting`. Its full freeze
uses `--server-lockstep freeze-lighting`. The sensitivity view for a single frozen case is
`python3 -B oracles/harness/sensitivity/run.py light-order --case light-pair`. To measure the
existing vanilla corpus, run `python3 -B oracles/harness/sensitivity/light_campaign.py`. This
runs each opt-in script on the official server, on its unmodified recompile, and on the recompile
with the light-order intervention. It authenticates the official trace's legacy projection against
the original frozen case. An optional `--before ATLAS.json` validates the earlier controls, and
`--extra-script PATH` includes a separately frozen case with an adjacent SHA-256 file.

The queue-order mutation ran in every one of the 45 legacy cases. Their original observations
matched the official server in all 45. With intermediate light enabled, ten cases exposed the
inversion. The first difference occurred at tick 1 in `bigtree-ceiling`, `block-physics`,
`m2-inputs`, `mushroom-spread` and `repeater-piston-race`. It occurred at tick 3 in
`generated-17320110803`, `generated-17320110804`, `mp-minecart-collisions`,
`mp-piston-moving-window` and `mp-pvp-wolves-handoff`. The other 35 cases matched even with the
mutation active. Across the 45 cases, 20 of the 214 intermediate readings differed in block light.
Every unmodified recompile reproduced the complete official observation. Removing the intermediate
readings and restoring the legacy headers reproduced the original frozen hash for every case.

The separate two-tick `light-pair` case places one glowstone block. Of its 342 intermediate
readings, 36 differ in sky light and one differs in block light. The first difference is sky light
at (6, 64, -58), which changes from 0 to 14.

Five additional `vanilla/lighting` cases (`light-chunk-edges`, `light-population-nether`,
`light-reload-cascade`, `light-sky-decay`, `light-world-edges`) freeze 4/4 official and mapped
coverage over chunk borders (`x=0/15`, `z=0/15`), chunk population and Nether skylight suppression
(`hasNoSky`), chunk unload/reload cascades and `MetadataChunkBlock` overlap coalescing, sky decay,
and `Y=0`/`Y=127` plus safe near-world-edge light updates without modifying `light-pair`. A seventh,
`light-night-mobs`, runs from late night to full day around one player: light decides where monsters
spawn, torches keep them away, and sunrise sets them on fire. Across all
<!-- worldline:value manifest.b173.vanilla.lighting.cases -->7<!-- /worldline:value --> `vanilla/lighting` cases (`census/subsystems/lighting-coverage.tsv`), official-JAR JaCoCo coverage across the <!-- worldline:value cov.b173.lighting.methods -->43<!-- /worldline:value --> pure lighting methods (`World`, `Chunk`, `MetadataChunkBlock`, `NibbleArray`, `WorldProvider`, `WorldProviderHell`) is <!-- worldline:value cov.b173.lighting.raw_methods_pct -->41 / 43 (95.3%)<!-- /worldline:value --> methods, <!-- worldline:value cov.b173.lighting.raw_instr_pct -->2,170 / 2,247 (96.6%)<!-- /worldline:value --> instructions, and <!-- worldline:value cov.b173.lighting.raw_branches.compact -->275/330<!-- /worldline:value --> raw (<!-- worldline:value cov.b173.lighting.reach_branches.compact -->275/308<!-- /worldline:value --> = <!-- worldline:value cov.b173.lighting.reach_branches.pct -->89.3%<!-- /worldline:value --> ledger-reachable) branches. The `var8` flag of `MetadataChunkBlock.func_4107_a`, written `false` once and never again, is in
the ledger (`local-const-only`, 5 branches). The branches still unhit, by method:

- `±32,000,000` guards of `getBlockLightValue_do` (4), `getHeightValue` (1), `getSavedLightValue`
  (4) and `setLightValue` (4): they need loaded chunks past the border. On the server a chunk past
  the border loads only around a player; an Overworld player there never finishes the light drain
  (sky light past the border reads 15, the period-1 loop of `canExistingBlockSeeTheSky`, whose 4
  guards are `nonterm-branch` rows), and the lighting scripts have no player in the Nether.
- `y < 0`, `y >= 128` and missing-chunk guards of `setLightValue` (3), `getSavedLightValue` (1)
  and `canExistingBlockSeeTheSky` (3): their only callers in the drain, `func_4107_a` and
  `neighborLightPropagationChanged`, clamp the box to `0..127` and skip cells near a missing
  chunk first.
- `EnumSkyBlock` has two values: the third outcome of `Chunk.getSavedLightValue`,
  `Chunk.setLightValue`, `neighborLightPropagationChanged` and `func_4107_a` (4).
- Sky updates in a world without sky (`hasNoSky` with `EnumSkyBlock.Sky`) in
  `neighborLightPropagationChanged` and `func_484_a` (6): the Nether cases queue no sky update.
- Caps: a box over 32,768 cells in `func_4107_a` (the largest box queued is 3 x 128 x 3), more than
  1,000,000 queued boxes in `func_484_a`, recursion 50 deep in `func_6156_d` and `func_484_a`, and
  a box reaching below y 0 (5).
- The boolean parameter of `func_484_a` (1): its only caller, `scheduleLightingUpdate`, passes
  `true`.
- Empty chunks (`func_21101_g`) in `func_4107_a` and `func_484_a` (2): the server never lights an
  `EmptyChunk`.
- `Chunk.func_353_b` (3): a generated column transparent down to y 1, or Nether skylight
  generation; generation always places bedrock at y 0 and stone above it.
- `Chunk.func_339_g` (1), a block change that leaves the column height unchanged in that branch,
  and `WorldProvider.calculateCelestialAngle` `> 1.0F` (1), which the angle formula cannot exceed.
