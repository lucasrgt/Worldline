---
title: Worldline documentation
description: Index of every page.
status: stable
since: 2.0
---

# Worldline documentation

Every page under `docs/` outside `docs/history/` is listed here; the gate fails on an unlisted page.

## Start here

- [Getting started](guides/getting-started.md): fresh clone to passing `verify-fast`, and every `local/` input.
- [Using Worldline for your mod](guides/use-it-for-your-mod.md): Doctor checkups, loader setup, and scenario scripts.
- [Status](STATUS.md): what each domain covers today.
- [Running the oracle](guides/running-the-oracle.md)

## Reference

- [Evidence domains](reference/domains.md)
- [Evidence manifest and PIN format](reference/evidence.md)
- [Cross-project contracts](reference/contracts.md): format schemas, the hook-surface IDL, the generator and the drift check
- [Minecraft 1.2.5 reference and porting plan](reference/mc-1.2.5.md)
- [Minecraft 1.2.5 to Beta 1.7.3 era-delta census](reference/era-delta.md)
- [Minecraft Beta 1.7.3 mod-surface census](reference/mod-surface-b1.7.3.md)
- [Minecraft 1.2.5 mod-surface census](reference/mod-surface-1.2.5.md)
- [Minecraft 1.2.5 bridge backport surface](reference/backport-surface-1.2.5.md)
- [Minecraft 1.2.5 mod-scoped Protocol 29 suite](reference/protocol-1.2.5.md)
- [Oracle interface](reference/oracle-interface.md)
- [Gate CLI](reference/gate.md)
- [Harness JVM flags](reference/harness-jvm.md): default game JVM flags, class data sharing and compile reuse
- [Game JDK](reference/game-jdk.md): the canonical Temurin 8 twin JDK, where PINs and receipts record it, and the reseal
- [Cross-JDK verification matrix](reference/cross-jdk-matrix.md): Temurin 8 versus JDK 21 full-mode hash comparison and root-cause ledger
- [TestKit 2.0](reference/testkit.md): scenario API, plain-text format, twin runner, and external diffing
- [External-server conformance](reference/external-conformance.md)
- [Subsystem census](reference/subsystem-census.md)
- [Unreachable code ledger](reference/unreachable-code.md): provably dead bytecode across b1.7.3 and 1.2.5 and raw vs reachable coverage
- [Float and double recompile defects](reference/recompile-fp-arithmetic.md): constant-unfolding and FP reassociation audit across b1.7.3 and 1.2.5
- [Cross-oracle consistency checks](reference/cross-oracle-checks.md): automated cross-domain checks, audited findings and artifact gaps
- [Sensitivity Atlas](reference/sensitivity-atlas.md): 15-domain fault-injection sensitivity campaign, blind-spot closures and survivor reasons
- [Sensitivity sweep](reference/sensitivity-sweep.md): the Atlas over every frozen case with optimizer-model defects, the blind-spot map, and what Lazuli can rely on
- [Credits](reference/credits.md): the projects Worldline stands on, their licenses and the fixes sent upstream
- [Entity and item census](reference/census-entities-items.md): observed entity and item behavior TSVs
- [Server simulation](reference/server-simulation.md): the server lockstep recorder, `lockstep-script 1` and `lockstep-trace 1`
- [Babric and Ornithe comparison](reference/babric-vs-ornithe.md): Babric/StationAPI versus Ornithe/Calamus gen2 server lockstep twins
- [StationAPI divergence causes](reference/stationapi-divergences.md): bisection of StationAPI lockstep divergences
- [Client simulation](reference/client-simulation.md): the client lockstep recorder, `client-script` and `client-trace`
- [Worldgen](reference/worldgen.md): the terrain recorder, `terrain-trace 1`
- [Saves](reference/saves.md): the save-format recorder, `saves-digest 1` and `saves-schema 1`
- [Mod scan](reference/mod-scan.md): `modscan-report 1`, `mod-inventory 1` and `mod-conflicts 1`
- [Doctor](reference/pack-doctor.md): `worldline doctor` commands, checks, the optimization lab, and the report, manifest and heal formats
- [Minecraft 1.2.5 mod variants](reference/mods-1.2.5.md): Forge 3.3.8.152 loader-neutral and 1.2.5 server mod variants
- [Probe mods](reference/probe-mods.md): first-party ModLoader and StationAPI probe mods and loader descriptors
- [Rendering](reference/rendering.md): the render recorder, `render-scene 1`, frame hashes and tolerance statistics
- [Wire](reference/wire.md): the wire-transcript recorder, `wire-trace` and the crossplay modes
- [StationAPI headless client](reference/stationapi-headless.md): windowless Mesa EGL client boot and inline resource and tag reloads

## Concepts

- [Architecture](concepts/architecture.md)
- [Twins](concepts/twins.md)
- [Recompile defects](concepts/recompile-defects.md)
- [Evidence policy](concepts/evidence-policy.md)
- [Mods](concepts/mods.md)
- [Mods plan](concepts/mods-plan.md)

## Guides

- [Getting started](guides/getting-started.md): fresh clone to passing `verify-fast`, and every `local/` input
- [Running the oracle](guides/running-the-oracle.md)
- [Verifying changes quickly](guides/verifying-changes-quickly.md): verify-fast, the incremental gate and receipts
- [Using Worldline for your mod](guides/use-it-for-your-mod.md): the Doctor and scenario scripts across ModLoader, Forge, StationAPI, and Ornithe
- [How Lazuli consumes the evidence](guides/lazuli.md)
- [Testing a mod with TestKit](guides/testing-a-mod.md)
- [Checking a mod or pack](guides/pack-doctor.md): Doctor checkups, private author reports, world healing and the optimization lab
- [Protocol determinism audit](guides/protocol-determinism.md)
- [Driving a mod's own UI](guides/foreign-ui.md): the foreign UI contract, with Butter as the reference consumer

## Archive

- Worldline 1.x: the previous documentation is kept unchanged in the git tag `docs-history-1.x`
  (`git show docs-history-1.x:docs/history/1.x/<page>`).
- [Removed in 2.0](history/1.x/REMOVED.md): stays in the tree because frozen evidence cites it.
