---
title: Cross-era bridge evidence
description: How a Minecraft 1.2.5 mod run on Beta 1.7.3 through the lazuli-loader 1.2.5 bridge is compared with the same mod on its native era, and what the comparison covers.
status: draft
since: 2.0
---

# Cross-era bridge evidence

The lazuli-loader 1.2.5 bridge loads unmodified Forge 1.2.5 and ModLoader 1.2.5 mods on the
official Beta 1.7.3 game. A cross-era run has no ground truth of its own: the two eras generate
different worlds, so whole traces never match. Worldline records the mod on its native era and on
Beta 1.7.3 with the same inputs, then compares only what the mod owns.

## The bridge probe

`loaders/probes/forge125bridge/` is a first-party Forge 1.2.5 server mod written against the
obfuscated 1.2.5 server names, built by `BuildForge125BridgeProbe.java` and pinned by
`loaders/mods/worldline-probe-forge-125-bridge.properties`. It has:

| Surface | What it does |
| --- | --- |
| Block with a TileEntity | id 212, wood; its TileEntity counts ticks and cycles the block's metadata every 10 ticks |
| Item | id 4268; used on a block it launches the probe entity and uses up one item |
| Entity | `WorldlineBridgeProbeEntity`, id 201; gravity, drag and block collision through the game's `moveEntity`, no random numbers, removed after 60 ticks |
| Recipe | two dirt side by side make two probe items, checked through the game's `CraftingManager` |
| Custom payload | FML channel `WL:BRIDGE`: `CRAFT` and `ECHO:` requests, replies and event announcements |
| Event hook | Forge `IPickupHandler`: every pickup is announced |
| Changed signature | the block overrides the three-argument 1.2.5 `idDropped`, which the bridge adapts to Beta 1.7.3's two-argument call |

Every reply carries era-independent values only (counts, ids, metadata). The probe uses no
scheduled block ticks: both eras run at most 1,000 scheduled ticks per world tick, and a new
world's backlog of fluid ticks differs by era, so a scheduled tick's delay is not comparable.

## The two variants

- `evidence/1.2.5/forge-1.2.5+bridgeprobe/server-simulation/`: the probe on Forge 3.3.8.152 and the
  official 1.2.5 server, case `bridgeprobe` (`claim=native-era`).
- `lazuli-loader+bridge125-probe` (Beta 1.7.3): the same archive on the official Beta 1.7.3 server
  under Knot with Calamus gen2, the lazuli-loader core and its `bridge-1.2.5` adapter. Its PIN is
  local (`local/evidence/b1.7.3/`) until the lazuli-loader archives are released and pinned.

Both scripts fix the spawn at `0 100 0`, lay a stone platform at y 99, teleport the player onto
it and play the same inputs at the same ticks, so block, TileEntity and entity coordinates are the
same absolute numbers in both eras.

The Beta 1.7.3 variant uses three PIN keys of the `knot` launch:

| Key | Meaning |
| --- | --- |
| `loader.hooks=lazuli` | the alias of `loader.hooks=lazuli-loader`, which the frozen Beta 1.7.3 lazuli-loader PINs use: the driver fires the lazuli-loader `server.started` and `server.tick` sites (which sit in the `MinecraftServer` methods the driver replaces) through `lazuli.loader.core.Hooks`, only when the core injected them |
| `loader.file.N=DEST\|SOURCE\|SHA256` | a local input copied into the run directory after its hash is checked: the bridge reads the official 1.2.5 server JAR and the era correspondence table there |
| `loader.derived=DIR` | where the loader writes archives it derives at run time (the rewritten mods); the agent takes their classes as mod classes, prints `LOCKSTEP_AGENT_DERIVED <id> <sha256>` for each archive and scans them for hazards. Once their hashes are known, `loader.derived.N=ID SHA256 PATH` pins each archive by content hash instead, as the frozen lazuli-loader PINs do |

## Projection

```text
java oracles/server-simulation/projection/LockstepProjection.java SPEC NATIVE.trace BRIDGE.trace
```

The spec (`lockstep-projection 1`, here `loaders/probes/forge125bridge/bridgeprobe.projection`) names
the mod's block and item ids, entity and TileEntity names and payload channels. Each class is a
sequence of `(tick, value)` compared in order:

| Class | Value |
| --- | --- |
| `registry` | kind, numeric id and key of each mod registration (the namespace differs by era) |
| `blocks` | every `b` line at a cell that ever held a mod block |
| `tiles` | mod TileEntity `te` lines (position, name, NBT hash) and their removal |
| `entities` | mod entity `e` lines without the entity id and Random state, which follow world history |
| `items` | the mod item stacks lying in the world each tick (positions come from the world's Random) |
| `packets` | `k` lines on the mod's channels: client, id, channel, length and hash |
| `inputs` | every `i` echo |

A class is `match`, `match-shifted` (the same values with every tick moved by one constant) or
`differ` with the first difference. `tile-ends-with-block` ends a TileEntity's compared state when
its mod block leaves the cell.

## Result for the probe

| Class | Result | Note |
| --- | --- | --- |
| `registry` | match, 4 | block 212, item 4268, entity 201, TileEntity |
| `blocks` | match, 13 | placement, 11 metadata pulses, removal by hand |
| `tiles` | match, 116 | the TileEntity's NBT hash every tick it exists |
| `entities` | match, 60 | position, motion, flags and NBT hash bit for bit over its lifetime |
| `items` | match, 22 | the two dropped probe items |
| `packets` | match-shifted, 9, dt 1 | same bytes; the Beta 1.7.3 writer sends a tick's packets at the end of the next tick |
| `inputs` | match, 37 | every input applied with the same resolved arguments and result |

Not comparable across eras, with the reason:

- TileEntity end: 1.2.5 defers a TileEntity's removal (`World.removedBlockEntities`), so it ticks
  once more after its block is broken; Beta 1.7.3 removes it at once. `tile-ends-with-block`.
- Packet timing: the Protocol 14 writer schedule delays every server packet by one tick against the
  1.2.5 writer; packet contents and order are compared, the tick offset is reported.
- Scheduled block ticks, world generation, vanilla entities and item positions: they follow each
  era's own world and Random history.
- The login exchange: Forge 1.2.5 adds its `REGISTER` and mod-list handshake and defers the login
  by one tick; the bridge does not reproduce Forge's handshake on Beta 1.7.3.
