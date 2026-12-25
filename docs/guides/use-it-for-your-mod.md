---
title: Using Worldline for your mod
description: Scan mods, run the Doctor on ModLoader, Forge, StationAPI, and Ornithe packs, and author scenario scripts.
status: stable
since: 2.0
---

# Using Worldline for your mod

This guide covers verifying a mod or modpack with the Doctor and writing deterministic scenarios
across ModLoader/ModLoaderMP, Forge, StationAPI, and Ornithe.

Prerequisites: complete [Getting started](getting-started.md) so `Gate.java --runtime` passes and
your official game JARs and loader archives sit under `local/`.

## Local boundary for third-party mods

Never commit third-party mod archives (`.jar`, `.zip`, `.litemod`), mod descriptors, mod configs,
per-mod scripts, traces, or reports into tracked directories (`Gate.java` fails on tracked binary
archives). Keep all third-party inputs and outputs inside `local/`:

- `local/artifacts/mods/<id>.properties` (copied from `loaders/mods/TEMPLATE.properties.example`)
- `local/mods/<expected.sha256>/<archive>`
- `local/evidence/<game>/<variant>/server-simulation/` (local server-simulation PINs and scripts)
- `local/pack-doctor/` (pack manifests, caches, run directories, HTML/JSON reports, healed saves)

Commit only first-party scripts (`oracles/server-simulation/mod-scripts/...`) or first-party probes
(`loaders/probes/`).

## 1. Register and scan your mod locally

Create a descriptor from `loaders/mods/TEMPLATE.properties.example` under
`local/artifacts/mods/example-mod-1.0.0.properties` with its exact `expected.bytes` and
`expected.sha256`, place the archive under `local/mods/<sha256>/`, and verify it:

```bash
java loaders/probes/VerifyArtifacts.java --only loaders
java loaders/probes/VerifyArtifacts.java --descriptor local/artifacts/mods/example-mod-1.0.0.properties
```

Scan bytecode for `BLOCKING` hazards (threads, sockets, native calls, processes) and
`NEUTRALIZABLE` RNG/clock calls before running on the twin harness:

```bash
java -Xmx1g census/mod-surface/modscan/ModScan.java scan \
  --out local/reports/example-scan.tsv \
  local/mods/<sha256>/example-mod-1.0.0.jar
```

Look up loader/game coverage for each era in [b1.7.3 mod surface](../reference/mod-surface-b1.7.3.md)
and [1.2.5 mod surface](../reference/mod-surface-1.2.5.md).

## 2. Check a mod or pack with the Doctor

The Doctor (`worldline doctor`, or the `loaders/packdoctor/pack-doctor` alias) runs Python 3.11+ static analysis across both Beta 1.7.3
and Minecraft 1.2.5 packs, and runs official-server runtime checks on Beta 1.7.3 base variants. Read
[Doctor reference](../reference/pack-doctor.md) for JSON schemas and [Checking a mod or pack](pack-doctor.md)
for maintainer workflow.

### Choose the loader base

| Loader | Beta 1.7.3 `--base` / setup | Minecraft 1.2.5 setup | Notes |
| --- | --- | --- | --- |
| **ModLoader / ModLoaderMP** | `--base modloadermp` (or `modloadermp+probe`) | Not applicable | Jar-mod overlay on client (`modloader` + `modloadermp`) or server (`modloadermp`). |
| **Minecraft Forge** | Static pack folder/manifest + `forge-1.0.6` client variant (`legacy` Playtest provider `forge-b1.7.3`) | Static pack folder/manifest; server lockstep variant `forge-1.2.5` (`--game 1.2.5`) | Dedicated 1.2.5 server uses Forge `3.3.8.152` (`mods-1.2.5.md`); 1.0.6 client PIN covers client simulation. |
| **StationAPI / Babric** | `--base stationapi` (or `stationapi+probe`) | Not applicable | Launches under Knot (`fabric-loader-0.19.3` + `babric-intermediary-b1.7.3` + `stationapi-2.0.0-alpha.6.5`). Requires JDK 17+. |
| **Ornithe** | `--base ornithe` (or `ornithe+probe`) | Static pack analysis; server lockstep `ornithe` / `ornithe+probe` (`--game 1.2.5`) | Launches under Knot (`fabric-loader-0.19.3` + `calamus-intermediary-gen2-{b1.7.3,1.2.5}`). |

### Static checks across loaders (`check`)

Run static checks over a folder of archives (`mods/` + optional `config/`) or a manifest under
`local/pack-doctor/my-pack/pack.json`:

```json
{
  "name": "my-pack",
  "base": "stationapi",
  "mods": [
    {"id": "example-mod", "archive": "mods/example-mod.jar", "author": "Author Name", "requires": []}
  ],
  "config": {
    "example.cfg": {"file": "config/example.cfg"}
  }
}
```

```bash
# Static checkup (writes HTML/JSON under local/pack-doctor/reports/my-pack/)
worldline doctor check local/pack-doctor/my-pack/pack.json

# Or pass a raw mod directory directly with a loader base and client pack comparison
worldline doctor check local/pack-doctor/my-pack-dir --base modloadermp
worldline doctor check local/pack-doctor/server.json --client local/pack-doctor/client.json
```

Static checks diagnose block/item/entity/TileEntity ID collisions, Packet/ModLoaderMP ID collisions,
smelting conflicts, overlapping base-class replacements, overlapping Mixin injections/overwrites,
missing dependencies/load-order violations, class Java version limits, server/client ID agreement,
and mod-surface tiers. Exits `1` when any finding has severity `broken`.

### Official-server runtime checks and author reports (`--runtime`, `report`)

Run `java gate/Gate.java` once so `.worldline/gate/classes` exists, then add `--runtime`
on any Beta 1.7.3 base variant (`modloadermp`, `stationapi`, `ornithe`, or `+probe` forms):

```bash
WORLDLINE_LOCKSTEP_PARALLEL=2 \
  worldline doctor check local/pack-doctor/my-pack/pack.json --runtime

# Compare against an earlier release's report.json (classifies new, still open, and fixed)
worldline doctor check local/pack-doctor/my-pack/pack.json \
  --baseline local/pack-doctor/reports/my-pack-1.0/report.json

# Export one author's private HTML + JSON report under authors/
worldline doctor report local/pack-doctor/reports/my-pack/report.json \
  --author "Author Name"
```

### Diff, minimize, and heal worlds (`diff`, `heal`, `integrity`)

Before updating a pack across versions, diff registries/configs/classes, prove world upgrade
integrity on a generated corpus, and heal existing saves:

```bash
# Registry, class and config diff (writes idmap.json under local/pack-doctor/)
worldline doctor diff local/pack-doctor/old/pack.json local/pack-doctor/new/pack.json

# Optional: find minimum mod/config delta causing an observed shift on WORLD
worldline doctor diff local/pack-doctor/old/pack.json local/pack-doctor/new/pack.json \
  --minimize local/pack-doctor/MyWorld

# Build corpus world on OLD, load on NEW, heal and prove NBT equality against a world built on NEW
worldline doctor integrity local/pack-doctor/old/pack.json local/pack-doctor/new/pack.json \
  --base modloadermp

# Rewrite a copy of a player or server world (McRegion or Anvil) from OLD IDs to NEW IDs
worldline doctor heal local/pack-doctor/MyWorld \
  --from local/pack-doctor/old/pack.json \
  --to local/pack-doctor/new/pack.json \
  --out local/pack-doctor/healed/MyWorld
```

### Compare with the frozen situations

To see which official behavior the mod changes, run the situations whose result is already known with the mod
installed, and read the first difference of each one:

```bash
worldline playtest check 'server-simulation/*' --mod=my-mod-server.jar --out=local/reports/my-mod
worldline playtest check 'client-simulation/cov-*' --mod=my-mod-client.jar --out=local/reports/my-mod
```

See [Playtest frozen situations](../reference/playtest/frozen-situations.md#install-your-mod-in-the-official-game).

### Test your mod with Java specs

To check what your own blocks and items do, write a Java spec and run it in the official client with the mod
installed on ModLoader, Ornithe or StationAPI:

```bash
worldline test run build/spec-classes --official --mod=my-mod.jar
```

See [Mods in Java specs](playtest/testing-your-mod/java-specs.md).

## 3. Write and verify first-party scenario scripts

Worldline provides two ways to author and verify deterministic mod scenarios: **Playtest**
(`worldline-scenario 2` and Java 8 API) and direct **lockstep/clientstep scenario scripts**
(`lockstep-script 3/4` and `client-script 2`).

### Option A: Playtest (`worldline-scenario 2`)

Package the Playtest runner JAR after running `Gate.java`:

```bash
java -Xmx1g gate/Gate.java
java -Xmx1g playtest/packaging/PlaytestPackage.java
```

This creates `.worldline/dist/playtest/worldline-test-runner-0.3.1.jar`. Write a declarative
`worldline-scenario 2` file (`playtest/examples/probe-mod-scenario/scenario.wlscenario` is a
working example; see [the Playtest API](../reference/testkit.md)):

```text
worldline-scenario 2
name my-probe-check
game b1.7.3
variant modloadermp+worldline-probe
domain server-simulation
side server
runs 2

step verify-artifacts
step build-probe server
step smoke-probe server

observe twins-match
observe marker artifact.verify PASS
observe marker world.ready true
```

Validate, compile, run, or diff a scenario against the official twin or your own `--candidate`:

```bash
RUNNER=.worldline/dist/playtest/worldline-test-runner-0.3.1.jar
java -Xmx1g -jar "$RUNNER" playtest validate path/to/scenario.wlscenario
java -Xmx1g -jar "$RUNNER" playtest compile path/to/scenario.wlscenario
java -Xmx1g -jar "$RUNNER" playtest run path/to/scenario.wlscenario
java -Xmx1g -jar "$RUNNER" playtest run path/to/scenario.wlscenario \
  --candidate="./my-candidate {input} {output}"
```

A vanilla `server-simulation`, `lighting` or `client-simulation` scenario can also run with your mod
installed in the official game. `--mod`, `--mod-config` and `--loader` are those of `playtest check`:

```bash
java -Xmx1g -jar "$RUNNER" playtest run path/to/scenario.wlscenario --mod=my-mod.jar
```

Observations such as `block-at` and `player-at` then say what your mod must do at a tick; see
[Observations](../reference/playtest/api-reference/file-formats.md#observations).

For Gradle mod builds, configure the plugin in `playtest/gradle-plugin/` (`worldlineScenarioValidate`,
`worldlineScenario`, `worldlineTest`) and the legacy providers (`b173-client`, `b173-server`,
`modloader-b1.7.3`, `forge-b1.7.3`, `stationapi`). Prepare `modloader-b1.7.3` and `forge-b1.7.3`
clients with `java loaders/tools/LegacyProfilerQualificationLauncher.java --prepare-playtest-all ...`
(see `loaders/modloader-forge/adapter/README.md`).

### Option B: Direct server/client scenario scripts

For first-party loader probes or local server variants, write `lockstep-script 3` (`b1.7.3`) or
`lockstep-script 4` (`1.2.5`) scripts (see `evidence/b1.7.3/stationapi+probe/server-simulation/probe-surfaces.script`
and `evidence/1.2.5/ornithe+probe/server-simulation/probe-surfaces.script`):

```text
lockstep-script 3
seed 17320111301
rand-seed 17320111341
dist-seed 17320111342
math-seed 17320111343
entity-seed 17320111344
container-seed 17320111345
nether-rand-seed 17320111346
nether-dist-seed 17320111347
mobs 0
preload 196
anchor none
ticks 221
digest-every 50
loader fabric-loader-0.19.3 73eed8c34bbad0320a2a3cba5346351e822f74f82b3f3c060574068474132958
loader babric-intermediary-b1.7.3 c042865157f4c6adb957b7b191b757419542d8cabbf5b1971125cc19d4566d15
loader stationapi-2.0.0-alpha.6.5 2f398b25df588026bc9a53d3fcca7e55a449e5aeda670023f3ccd6acab2a1978
mod example-mod <sha256>
mod-config <config-sha256>
mod-seed 17320111300
@ 1 login 0 player0 1
@ 10 chat 0 /give player0 <id> 1
@ 12 pset 0 0 ~1 2 <block> <meta>
```

Place a schema-3 PIN under `local/evidence/<game>/<variant>/server-simulation/PIN` (with matching
descriptors in `local/artifacts/mods/` or `WORLDLINE_LOCKSTEP_DESCRIPTORS`), audit hazards, freeze,
and re-verify:

```bash
# Audit hazards on one case (never checks or seals; used while drafting PIN hazard justifications)
WORLDLINE_LOCKSTEP_COLLECT=1 WORLDLINE_LOCKSTEP_CASE=my-case \
  java -Xmx1g gate/Gate.java --server-lockstep verify-myvariant --game b1.7.3

# Freeze agreed two-process official traces under local/evidence/
WORLDLINE_LOCKSTEP_PARALLEL=2 \
  java -Xmx1g gate/Gate.java --server-lockstep freeze-myvariant --game b1.7.3

# Fast verify against the local frozen trace hashes
WORLDLINE_VERIFY=fast WORLDLINE_LOCKSTEP_PARALLEL=2 \
  java -Xmx1g gate/Gate.java --server-lockstep verify-myvariant --game b1.7.3
```

First-party client mod scripts (`client-script 2`) follow the schema in
`contracts/formats/client-script.format` and `evidence/b1.7.3/ornithe+probe/client-simulation/probe-surfaces.script`,
verified via `java oracles/client-simulation/ClientLockstep.java verify-<variant>`. Unlike
`ServerLockstepLocalFiles`, `ClientstepVariant` reads PINs only from
`evidence/<game>/<variant>/client-simulation/PIN` (`oracles/client-simulation/runner/ClientstepVariant.java`).

## Reference

- [Server simulation](../reference/server-simulation.md) (`lockstep-script 1..4`)
- [Client simulation](../reference/client-simulation.md) (`client-script 1..2`)
- [Probe mods](../reference/probe-mods.md) (first-party ModLoaderMP, StationAPI, and Ornithe builds)
- [Minecraft 1.2.5 mod variants](../reference/mods-1.2.5.md)
- [Foreign UI contract](foreign-ui.md)
