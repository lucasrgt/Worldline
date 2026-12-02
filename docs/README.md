---
title: Worldline documentation
description: Index of every page.
status: stable
since: 2.0
---

# Worldline documentation

Every page under `docs/` outside `docs/history/` is listed here; the gate fails on an unlisted page.

## Start here

- [Status](STATUS.md): what each domain covers today.
- [Running the oracle](guides/running-the-oracle.md)

## Reference

- [Evidence domains](reference/domains.md)
- [Evidence manifest and PIN format](reference/evidence.md)
- [Minecraft 1.2.5 reference and porting plan](reference/mc-1.2.5.md)
- [Minecraft 1.2.5 to Beta 1.7.3 era-delta census](reference/era-delta.md)
- [Minecraft 1.2.5 mod-surface census](reference/mod-surface-1.2.5.md)
- [Minecraft 1.2.5 mod-scoped Protocol 29 suite](reference/protocol-1.2.5.md)
- [Oracle interface](reference/oracle-interface.md)
- [Gate CLI](reference/gate.md)
- [Harness JVM flags](reference/harness-jvm.md): default game JVM flags, class data sharing and compile reuse
- [TestKit 2.0](reference/testkit.md): scenario API, plain-text format, twin runner, and external diffing
- [External-server conformance](reference/external-conformance.md)
- [Subsystem census](reference/subsystem-census.md)
- [Unreachable code ledger](reference/unreachable-code.md): provably dead bytecode across b1.7.3 and 1.2.5 and raw vs reachable coverage
- [Float and double recompile defects](reference/recompile-fp-arithmetic.md): constant-unfolding and FP reassociation audit across b1.7.3 and 1.2.5
- [Cross-oracle consistency checks](reference/cross-oracle-checks.md): automated cross-domain checks, audited findings and artifact gaps
- [Credits](reference/credits.md): the projects Worldline stands on, their licenses and the fixes sent upstream
- [Entity and item census](CENSUS_ENTITIES_ITEMS.md): observed entity and item behavior TSVs
- [Server lockstep](SERVER_LOCKSTEP.md): `lockstep-script 1` and `lockstep-trace 1`
- [Babric and Ornithe comparison](reference/babric-vs-ornithe.md): Babric/StationAPI versus Ornithe/Calamus gen2 server lockstep twins
- [StationAPI divergence causes](reference/stationapi-divergences.md): bisection of StationAPI lockstep divergences
- [Client lockstep](CLIENT_LOCKSTEP.md): `client-script` and `client-trace`, the client-simulation recorder
- [Terrain oracle](TERRAIN_ORACLE.md): `terrain-trace 1`
- [Saves oracle](SAVES_ORACLE.md): `saves-digest 1` and `saves-schema 1`
- [Mod scan](MOD_SCAN.md): `modscan-report 1`, `mod-inventory 1` and `mod-conflicts 1`
- [Minecraft 1.2.5 mod variants](MODS_1.2.5.md): Forge 3.3.8.152 loader-neutral and 1.2.5 server mod variants
- [Probe mods](PROBE_MODS.md): first-party ModLoader and StationAPI probe mods and loader descriptors
- [Rendering oracle](RENDER_ORACLE.md): `render-scene 1`, frame hashes and tolerance statistics
- [Wire oracle](WIRE_ORACLE.md): `wire-trace 1` and the crossplay modes
- [StationAPI headless client](STATIONAPI_HEADLESS.md): windowless Mesa EGL client boot and inline resource and tag reloads

The last three move into `reference/` once their owners' open branches land.

## Concepts

- [Architecture](concepts/architecture.md)
- [Twins](concepts/twins.md)
- [Recompile defects](concepts/recompile-defects.md)
- [Evidence policy](concepts/evidence-policy.md)
- [Mods](concepts/mods.md)
- [Mods plan](concepts/mods-plan.md)

## Guides

- [Running the oracle](guides/running-the-oracle.md)
- [Verifying changes quickly](guides/verifying-changes-quickly.md): verify-fast, the incremental gate and receipts
- [How Lazuli consumes the evidence](guides/lazuli.md)
- [Testing a mod with TestKit](guides/testing-a-mod.md)
- [Protocol determinism audit](guides/protocol-determinism.md)

## Archive

- [Worldline 1.x](history/1.x/): the previous documentation, kept unchanged.
- [Removed in 2.0](history/1.x/REMOVED.md)
