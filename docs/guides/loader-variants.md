---
title: Mods on their real loader
description: Run a ModLoaderMP, StationAPI, Ornithe or Forge 1.2.5 mod archive on the official server, script what players do, and freeze the result.
status: stable
since: 2.0
order: 20
---

# Mods on their real loader

To test a real mod archive, run it as a **variant** of the server recorder: the official
dedicated server, the real loader, your archive, and a script of what players do. The run is
deterministic, so you freeze its trace once and verify every later build against it.

Three terms recur below. A **variant** is a loader plus a set of mods, named
`<loader>+<mod>`. Its **PIN** is a properties file that names every archive by SHA-256 and holds
the frozen trace hashes. A **lockstep script** lists what players and the world do on each tick of
the server recorder (the *lockstep* recorder steps the server one tick at a time).

```text
descriptor + archive ──▶ variant PIN ──▶ lockstep script ──▶ verify-VARIANT ──▶ freeze ──▶ verify --fast
local/artifacts/mods     loader + mods     inputs per tick    two runs agree      hashes     each build
```

The first-party probes under `mods/probes/` are the worked example for each loader. Their
variants (`modloadermp+probe`, `stationapi+probe`, `ornithe+probe`) are committed; yours stay
under `local/`.

## 1. Register the archive

Copy the descriptor template, fill in the exact size and SHA-256, and put the archive in a folder
named by its hash:

```bash
mkdir -p local/artifacts/mods local/mods/<sha256>
cp artifacts/mods/TEMPLATE.properties.example local/artifacts/mods/my-mod.properties
cp build/libs/my-mod-1.0.0.jar local/mods/<sha256>/
java mods/probes/VerifyArtifacts.java --descriptor local/artifacts/mods/my-mod.properties
```

## 2. Scan it

```bash
java -Xmx1g tools/harness/modscan/ModScan.java scan --out local/reports/my-mod-scan.tsv \
  local/mods/<sha256>/my-mod-1.0.0.jar
```

Each `BLOCKING` finding stops a run unless the PIN lists it with a reason; see
[determinism](playtest/cases-and-fixtures/determinism.md#what-the-scan-flags).

## 3. Write the variant PIN

Start from the probe PIN of your loader and swap the probe for your mod.

### ModLoaderMP

```bash
mkdir -p local/evidence/b1.7.3/modloadermp+my-mod/server-simulation
cp evidence/b1.7.3/modloadermp+probe/server-simulation/PIN \
  local/evidence/b1.7.3/modloadermp+my-mod/server-simulation/PIN
```

Set `variant=modloadermp+my-mod` and `mod.1=my-mod@<sha256>`, and point `mod.config.dir` at
your config folder or `-`. Jar-mod classes keep official obfuscated names, so the variant runs the
official twin twice (`mapped.twin=none`).

### StationAPI

```bash
mkdir -p local/evidence/b1.7.3/stationapi+my-mod/server-simulation
cp evidence/b1.7.3/stationapi+probe/server-simulation/PIN \
  local/evidence/b1.7.3/stationapi+my-mod/server-simulation/PIN
```

StationAPI runs under Knot (`loader.launch=knot`): Fabric Loader, Babric intermediary mappings
and StationAPI on the classpath, your mod in `mods/`. The variant runs the intermediary twin
twice. Swap the probe's `mod.N` line for yours.

### Ornithe

```bash
mkdir -p local/evidence/b1.7.3/ornithe+my-mod/server-simulation
cp evidence/b1.7.3/ornithe+probe/server-simulation/PIN \
  local/evidence/b1.7.3/ornithe+my-mod/server-simulation/PIN
```

Ornithe runs under Knot with Calamus gen2 intermediary mappings. For Minecraft 1.2.5, copy
`evidence/1.2.5/ornithe+probe/` instead and pass `--game 1.2.5` to every command.

### Forge 1.2.5

```bash
mkdir -p local/evidence/1.2.5/forge-1.2.5+my-mod/server-simulation
cp evidence/1.2.5/forge-1.2.5/server-simulation/PIN \
  local/evidence/1.2.5/forge-1.2.5+my-mod/server-simulation/PIN
```

The 1.2.5 dedicated server runs Forge 3.3.8.152. This PIN is the loader-neutral one: set
`variant=forge-1.2.5+my-mod` and `claim=native-era`, add `mod.1=my-mod@<sha256>`, drop the
`neutral.*`, `divergence`, `evidence.sha256` and `inputs` lines, and pass `--game 1.2.5` to every
command. Keep `jvm.options`: Forge's tick set needs it to stay deterministic. Scripts are `lockstep-script 4`.
See [Minecraft 1.2.5 mod variants](../reference/mods-1.2.5.md) for the configuration pins.

## 4. Script what players do

Put scripts next to the PIN. Version 3 (b1.7.3) and version 4 (1.2.5) scripts name the loader
and mod archives and may use your mod's namespaced ids:

```text title="local/evidence/b1.7.3/stationapi+my-mod/server-simulation/place.script"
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
ticks 120
digest-every 20
loader fabric-loader-0.19.3 <sha256>
loader babric-intermediary-b1.7.3 <sha256>
loader stationapi-2.0.0-alpha.6.5 <sha256>
mod my-mod <sha256>
mod-config <sha256>
mod-seed 17320111300
@ 1 login 0 probe 1
@ 6 look 0 0 90 1
@ 17 pset 0 0 -1 0 my-mod:my_block 0
@ 20 set 4 ~0 4 my-mod:my_block 0
@ 23 spawn 2 ~1 2 my-mod:my_entity 0
```

Copy the `loader` lines from the probe script of the same loader. `modgen-VARIANT-SEED-TICKS`
writes a script that exercises every block, item and entity your mod registers. The ops are in
[server simulation](../reference/server-simulation.md#script-format-lockstep-script-2).

## 5. Run it

```bash
WORLDLINE_LOCKSTEP_COLLECT=1 WORLDLINE_LOCKSTEP_CASE=place \
  java -Xmx1g tools/harness/Gate.java --server-lockstep verify-stationapi+my-mod
```

`WORLDLINE_LOCKSTEP_COLLECT=1` lists every hazard the case meets without failing on it, so you
can write the PIN's `hazard.N` lines. Run again without it: both runs must agree byte for byte.

## 6. Freeze, then verify every build

```bash
java -Xmx1g tools/harness/Gate.java --server-lockstep freeze-stationapi+my-mod
WORLDLINE_VERIFY=fast java -Xmx1g tools/harness/Gate.java --server-lockstep verify-stationapi+my-mod
```

`freeze` writes `traces.sha256` and seals `evidence.sha256` in the local PIN. `verify --fast`
runs each case once and compares it with the frozen hash. A change in your mod that moves a
block, an entity or a packet fails at the first tick it shows.

## 7. Compare with vanilla

```bash
java -Xmx1g tools/harness/Gate.java --server-lockstep baseline-stationapi+my-mod
```

`baseline` runs the vanilla cases on your variant and reports each as a byte-for-byte match, a
packet-summary-only difference, or the first divergent tick and line. A mod that should not
change vanilla gameplay shows matches.

## Client side

The client recorder runs `client-script 2` cases on loader variants of the client
(`modloadermp`, `forge-1.0.6`, `stationapi`, `ornithe`):

```bash
java -Xmx1g tools/harness/clientstep/ClientLockstep.java verify-ornithe+probe
```

Unlike the server recorder, it reads PINs only from `evidence/<game>/<variant>/client-simulation/`
in the tree, so a private client variant needs a local branch. See
[client simulation](../reference/client-simulation.md).
