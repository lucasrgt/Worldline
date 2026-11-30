---
title: Mods plan
description: The planned steps to evidence loaders and mods as variants.
status: draft
since: 2.0
---

# Mods plan

## Decisions

1. **Mods are variants.** Each loader gets a loader-neutral variant (the loader alone, proving it
   does not change vanilla), and each reference mod gets its own variant. Each variant has its own
   PIN per domain under `evidence/<game>/<variant>/<domain>/`.
2. **Mods run on their real loader inside the official JAR**, and Lazuli runs the same input
   through its bridge (about 489 clean-room shim classes). Only the real-loader trace can validate
   that bridge.
3. **A PIN covers an exact set:** the official JAR hash, loader archive hashes, each mod JAR hash
   and the hash of the mod configuration files (ModLoader ids come from configuration).
4. **No mod or loader binaries in git.** Descriptors in `artifacts/loaders/` and `artifacts/mods/`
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
  `mappings/b1.7.3/calamus-intermediary-gen2`; jar mods keep obfuscated names.
- Coverage is reported per mod JAR.
- The server anchor records server-to-client packets, giving wire evidence without a network.
- The seeded-Random class rewriter exists three times (lockstep, terrain, saves); it becomes one
  shared helper once the lockstep launcher is stable.

## Formats

Version 2 went to socketless players, so mods use `lockstep-script 3` and `lockstep-trace 3`:
`loader`, `mod`, `mod-config` and `mod-seed` header lines, namespaced ids in inputs, a registry
snapshot, tile entities with a canonical NBT hash, NBT hashes of mod entities, and `k` lines for
mod packets (id, channel, length, hash). Versions 1 and 2 stay valid. The format is specified in
[the server lockstep](../SERVER_LOCKSTEP.md#version-3-loaders-and-mods). Crossplay uses a separate
`wire-trace 1`.

A variant PIN adds `loader.N=id@sha256`, `mod.N=id@sha256` (sorted), `mod.config.sha256`,
`build.reproducible`, coverage per mod and `claim=native-era|loader-neutral`.

## Steps

1. The agent; `world-only` and `generated-inputs` hashes must not change with it on. Done: all
   nine vanilla hashes are unchanged.
2. Format version 3 (done) and the Lazuli parser.
3. ModLoaderMP server lockstep (loader-neutral), then a ModLoader probe mod. Done:
   `modloadermp` and `modloadermp+probe`.
4. A first-party StationAPI probe mod under `mods/probes/stationapi/`; hash-pin Babric, Fabric
   loader and StationAPI in `artifacts/loaders/`; re-freeze `m620-stationapi-testkit-driver` and
   `b173-stationapi-world-controls-cycle`, which wait for it.
5. Babric/StationAPI server lockstep and the intermediary twin. Not started; what it needs:
   - a Knot launch inside `LockstepLauncher` (Fabric loader 0.19.3 with `fabric.side=server`, the
     official server JAR remapped to biny `b1.7.3+e1fe071` as `minecraft`, StationAPI and the probe
     in `mods/`), with `loader.launch=knot` in the PIN; the agent already sees Knot's classes after
     Mixin, and its policy must also pin the remapped game JAR and the bundled libraries
     (fastutil, caffeine, datafixerupper, typetools) by hash;
   - an intermediary-name twin (`IntermediaryLockstep*`) generated from the pinned biny mappings
     by a tool that translates the official twin's member references, not written by hand; its
     Random-role table and the agent's override check must use intermediary names;
   - `LockstepLoaderHooks` entries for StationAPI's server events, the inline-reload agent
     (`tools/harness/stationapi/agent`) on the server for tag and recipe reloads, and a `k`
     channel decoder for `MessagePacket` (0xFE, `worldline:probe_event`);
   - hazards from ModScan's StationAPI report listed in the PIN (executors, reload futures).
6. Client loaders (ModLoader, Forge 1.0.6) on the client recorder.
7. Variant PIN fields, plus Lazuli `ModEvidence::load` and `MismatchedModSet`; the silent return
   in Lazuli's `real_minecraft_125_mods_when_present_in_local` becomes fail-closed.
8. A wire recorder proxy, then crossplay in both directions.
9. One to three user-supplied third-party reference mods. Done for Minecraft 1.2.5 Forge server
   mods (`ironchests`, `codechickencore` + `enderstorage`, and `railcraft`, with third-party
   traces, PINs, and per-mod coverage kept local under `local/` pending publication approval); see
   [Minecraft 1.2.5 mod variants](../MODS_1.2.5.md).
10. The projection tool and Lazuli's bridge contract with property tests.
11. Minecraft 1.2.5 game version: official JARs, Protocol 29 vanilla lockstep, and loader-neutral
    `forge-1.2.5` variant (`evidence/1.2.5/forge-1.2.5/server-simulation/`). Done.

## Runtime-namespace twins

Fabric-style loaders run the game under intermediary names instead of the official obfuscated
ones, so recording mods on those loaders needs a twin that speaks their namespace.

- **Ornithe twin.** The official JAR remapped with OrnitheMC's Calamus intermediary gen2 (pinned in
  `mappings/b1.7.3/calamus-intermediary-gen2.properties`) and launched on the Ornithe loader with no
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
