---
title: Testing a modpack
description: Check a set of mods together, from install order and ID conflicts to a combined run on the official server, and see where the Doctor ends and Playtest starts.
status: stable
since: 2.0
order: 1
---

# Testing a modpack

A modpack fails in ways no single mod does: two mods claim the same block ID, a jar mod replaces a
class another mod also replaces, or the pack behaves differently once both mods tick in the same
world. You check the first two statically with the Doctor and the third with a combined run.

```text
pack folder ──▶ Doctor check ──▶ fix IDs and order ──▶ variant PIN ──▶ combined run ──▶ freeze ──▶ verify
               static, no game                       loader + mods     official server   traces     every change
```

## Doctor and Playtest

| Question | Tool |
| --- | --- |
| Do two mods register the same block, item, entity or packet ID? | Doctor `check` |
| Do two jar mods replace the same base class, or two Mixins the same method? | Doctor `check` |
| Is a dependency missing, or loaded in the wrong order? | Doctor `check` |
| Does the server agree with the client on IDs? | Doctor `check --client` |
| Does the pack boot and run on the official server, the same way every time? | Doctor `check --runtime`, or a combined Playtest run |
| Does a world keep its blocks across a pack update? | Doctor `diff`, `integrity`, `heal` |
| Does a given sequence of player actions give the same world with and without a mod? | Playtest combined run against the loader-neutral baseline |

The Doctor finds problems you can see in the archives. Playtest finds the ones you can only see
by running the game. Run the Doctor first: a combined run of a pack with an ID collision tells
you less than the Doctor's finding does.

## 1. Lay out the pack under local/

Mod archives never enter Git. Put them, and everything derived from them, under `local/`:

```text
local/
  artifacts/mods/<id>.properties        # one descriptor per archive, from artifacts/mods/TEMPLATE.properties.example
  mods/<sha256>/<archive>               # the archive, in a folder named by its SHA-256
  pack-doctor/my-pack/pack.json         # optional manifest for the Doctor
  evidence/b1.7.3/<variant>/server-simulation/PIN   # the combined run's binding
```

## 2. Check the pack statically

```bash
worldline doctor check local/pack-doctor/my-pack/pack.json
```

Fix every finding with severity `broken` before you run anything. The
[Doctor guide](../../pack-doctor.md) explains each check and the per-author report.

## 3. Fix the install order

Load order is part of the variant, not something the run discovers.

### Jar mods (ModLoader, ModLoaderMP)

With `loader.launch=jar-mod`, the `loader.N` archives, and any mod archive whose descriptor has
`overlay=true`, go on the classpath ahead of the official JAR in PIN order. The JVM loads a class
from the first archive that has it, so `loader.1` wins over `loader.2`, and both win over the
official JAR. Every other `mod.N` archive is copied into the run's `mods/` folder, and ModLoader
loads it from there. The Doctor reports every class two archives both replace.

### Knot (StationAPI, Ornithe)

With `loader.launch=knot`, the loader, its mappings and its libraries go on the classpath in PIN
order, and every Fabric mod archive is copied into `mods/`. Fabric Loader orders the mods itself
from their metadata; the PIN's `mod.N` order does not change it. Declare real dependencies in the
pack manifest's `requires` so the Doctor can check them.

## 4. Describe the combined variant

A variant is a loader plus a set of mods. Its PIN names every archive by descriptor id and
SHA-256. Name the variant `<loader>+<mod>+<mod>`, mods sorted:

```properties title="local/evidence/b1.7.3/modloadermp+first-mod+second-mod/server-simulation/PIN"
schema=3
game=b1.7.3
domain=server-simulation
variant=modloadermp+first-mod+second-mod
claim=native-era
official.server.sha256=033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d
official.client.sha256=af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c
mapped.twin=none
twins=official,official
loader.launch=jar-mod
loader.hooks=modloadermp
loader.1=modloadermp-server-b1.7.3@<sha256>
mod.1=first-mod@<sha256>
mod.2=second-mod@<sha256>
mod.config.dir=-
inputs=version-3 scripts in this directory
```

Copy the `hazard.N` lines from `evidence/b1.7.3/modloadermp+probe/server-simulation/PIN` for the
loader's own classes, then add one for each finding in your mods that cannot change a trace. The
full key list is in [server simulation](../../../reference/server-simulation.md#mod-variants).

ModLoader keeps its per-tick hooks in a map keyed by mod object identity, so the order in which
two hooked mods tick is not fixed. A ModLoaderMP variant is deterministic only when at most one
of its mods registers a tick hook; with two, the twin runs disagree and the run fails.

## 5. Run the combined variant

```bash
WORLDLINE_LOCKSTEP_PARALLEL=1 \
  java -Xmx1g tools/harness/Gate.java --server-lockstep verify-modloadermp+first-mod+second-mod
```

The run boots the official server with every archive, replays each script next to the PIN, and
runs it twice. Both traces must be byte-identical; a pack that is not deterministic fails here,
and the hazard scan names the class and the call that caused it.

To see what the pack changes about vanilla, run the loader-neutral cases on the pack and compare
them with the loader alone:

```bash
java -Xmx1g tools/harness/Gate.java --server-lockstep baseline-modloadermp+first-mod+second-mod
```

`baseline-VARIANT` reports each case as a byte-for-byte match, a packet-summary-only difference,
or the first divergent tick and line.

## 6. Freeze and verify

```bash
java -Xmx1g tools/harness/Gate.java --server-lockstep freeze-modloadermp+first-mod+second-mod
WORLDLINE_VERIFY=fast java -Xmx1g tools/harness/Gate.java --server-lockstep verify-modloadermp+first-mod+second-mod
```

`freeze` writes `traces.sha256` and seals the local PIN. After each pack change, `verify` replays
the cases and names the first case and tick that moved.

## Combined runs with the probe

The first-party probe mods under `mods/probes/` are small mods with one block, one item, one
entity and one packet each. Add the probe to a variant (`modloadermp+probe`,
`stationapi+probe`, `ornithe+probe`) to check that a loader in your pack still registers and runs
a mod at all before you add your own. The committed probe variants are the worked examples:
`evidence/b1.7.3/modloadermp+probe/`, `evidence/b1.7.3/stationapi+probe/` and
`evidence/1.2.5/ornithe+probe/`.
