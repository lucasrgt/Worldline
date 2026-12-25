---
title: Mods plan
description: The planned steps to evidence loaders and mods as variants.
status: draft
since: 2.0
---

# Mods plan

This is the plan of 2.0 as it stood when the work moved on. [Mods](../../concepts/mods.md) says what holds today.

## Decisions

1. **Mods are variants.** Each loader gets a loader-neutral variant (the loader alone, proving it
   does not change vanilla), and each reference mod gets its own variant. Each variant has its own
   PIN per domain under `evidence/<game>/<variant>/<domain>/`.
2. **Mods run on their real loader inside the official JAR**, and Lazuli runs the same input
   through its bridge (about 489 clean-room shim classes). Only the real-loader trace can validate
   that bridge.
3. **A PIN covers an exact set:** the official JAR hash, loader archive hashes, each mod JAR hash
   and the hash of the mod configuration files (ModLoader ids come from configuration).
4. **No mod or loader binaries in git.** Descriptors in `loaders/artifacts/` and `loaders/mods/`
   verify user-supplied files. First-party probe mods are committed as source and built
   reproducibly.
5. **Cross-era combinations have no ground truth.** Worldline gives native-era evidence per mod and
   a `project(trace, namespace)` tool; Lazuli gives a bridge contract with property tests. A
   variant PIN `claim` accepts only `native-era` or `loader-neutral`.
6. **Crossplay extends the protocol domain** to mod packets in both directions.

## Recorder changes

- A `-javaagent` ClassFileTransformer rewrites every class any loader defines, after Mixins, and
  adds a `mod` Random role seeded `mod-seed + fnv64(className) + ordinal`. Unknown classes fail
  closed.
- The agent detects wall-clock, thread, identity-hash-iteration and ThreadLocalRandom use in mod
  bytecode and refuses to pin unless each case is listed with a reason.
- Babric and StationAPI need an intermediary-named twin generated from
  `games/b1.7.3/mappings/calamus-intermediary-gen2`; jar mods keep obfuscated names.
- Coverage is reported per mod JAR.
- The server anchor records server-to-client packets, giving wire evidence without a network.
- The seeded-Random class rewriter exists three times (lockstep, terrain, saves); it becomes one
  shared helper once the lockstep launcher is stable.

## Formats

Version 2 went to socketless players, so mods use `lockstep-script 3` and `lockstep-trace 3`:
`loader`, `mod`, `mod-config` and `mod-seed` header lines, namespaced ids in inputs, a registry
snapshot, tile entities with a canonical NBT hash, NBT hashes of mod entities, and `k` lines for
mod packets (id, channel, length, hash). Versions 1 and 2 stay valid. The format is specified in
[the server lockstep](../../reference/server-simulation/formats.md#version-3-loaders-and-mods). Crossplay uses a separate
`wire-trace 1`.

A variant PIN adds `loader.N=id@sha256`, `mod.N=id@sha256` (sorted), `mod.config.sha256`,
`build.reproducible`, coverage per mod and `claim=native-era|loader-neutral`.

## Steps

1. The agent; `world-only` and `generated-inputs` hashes must not change with it on. Done: all
   nine vanilla hashes are unchanged.
2. Format version 3 (done) and the Lazuli parser.
3. ModLoaderMP server lockstep (loader-neutral), then a ModLoader probe mod. Done:
   `modloadermp` and `modloadermp+probe`.
4. A first-party StationAPI probe mod under `loaders/probes/stationapi/`; hash-pin Babric, Fabric
   loader and StationAPI in `loaders/artifacts/`; re-freeze `m620-stationapi-testkit-driver` and
   `b173-stationapi-world-controls-cycle`, which wait for it.
5. Babric/StationAPI server lockstep and the intermediary twin. Done: `stationapi` and
   `stationapi+probe` ([the server lockstep](../../reference/server-simulation/variants.md#stationapi-server-knot)). The
   official server JAR runs under Knot (`loader.launch=knot`) with the loader, the intermediary
   mappings and fifteen pinned runtime libraries; `LockstepRemap` generates the intermediary twin
   from the official one and the pinned `babric-intermediary-b1.7.3` mappings (the runtime
   namespace; biny maps intermediary to named names and is used only to build the probe);
   `LockstepLoaderHooks` calls StationAPI's startServer, initWorld and doTick handlers; the
   StationAPI headless agent runs the data reload inline; `k` lines decode `MessagePacket`
   (0xFE) as `stationapi:<identifier>`. Open: StationAPI's hazards are listed, not reviewed site
   by site; Caffeine's common-pool executor is not neutralized; the cause of the crafting
   divergence in `players-actions` is not isolated.
6. Client loaders (ModLoader, Forge 1.0.6) on the client recorder.
7. Variant PIN fields, plus Lazuli `ModEvidence::load` and `MismatchedModSet`; the silent return
   in Lazuli's `real_minecraft_125_mods_when_present_in_local` becomes fail-closed.
8. A wire recorder proxy, then crossplay in both directions.
9. One to three user-supplied third-party reference mods. Done for Minecraft 1.2.5 Forge server
   mods (`ironchests`, `codechickencore` + `enderstorage`, and `railcraft`, with third-party
   traces, PINs, and per-mod coverage kept local under `local/` pending publication approval); see
   [Minecraft 1.2.5 mod variants](../../reference/mods-1.2.5.md).
10. The projection tool and Lazuli's bridge contract with property tests.
11. Minecraft 1.2.5 game version: official JARs, Protocol 29 vanilla lockstep, and loader-neutral
    `forge-1.2.5` variant (`evidence/1.2.5/forge-1.2.5/server-simulation/`). Done.

## Runtime-namespace twins

Fabric-style loaders run the game under intermediary names instead of the official obfuscated
ones, so recording mods on those loaders needs a twin that speaks their namespace.

- **Ornithe twin.** The official JAR remapped with OrnitheMC's Calamus intermediary gen2 (pinned in
  `games/b1.7.3/mappings/calamus-intermediary-gen2.properties`) and launched on the Ornithe loader with no
  mods. Its loader-neutral evidence must equal the vanilla evidence.
- **Babric twin.** The same for Babric, whose runtime intermediary is biny (`b1.7.3+e1fe071`, as
  pinned by the StationAPI probe build), not Calamus. The two loaders therefore need two remapped
  twins, one per namespace.

The pair supports a port comparison: one StationAPI mod set recorded as `babric+stationapi` and as
`ornithe+stationapi` must produce identical traces, and any difference names the tick and field the
port changed.

## Open questions

- Is 1.2.5 in scope as a native target?
- Which third-party reference mods?
- Is there a Forge 1.0.6 server build?
- Which ModLoaderMP server version?
- Lazuli's bridge stubs need a licence audit before distribution.
