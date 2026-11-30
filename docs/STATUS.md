---
title: Status
description: What each (variant, domain) entry covers today, its twin status, and what is missing.
status: stable
since: 2.0
---

# Status

Game `b1.7.3`. The `vanilla` variant has evidence in every domain below; two ModLoaderMP
variants have `server-simulation` evidence.

| Domain | Covered | Coverage | Twins | Missing | Consumers |
| --- | --- | --- | --- | --- | --- |
| `server-simulation` | `world-only` (100 ticks, idle player, spawn preload) and `generated-inputs` | Official server JAR: 1293/3288 methods, 49124/125677 instructions, 3654/12653 branches (best case) | official and mapped match, 2 runs each | Nether, real player packets, light beyond periodic digests; `generated-inputs` trace is not published | Lazuli `lockstep.rs` |
| `client-simulation` | One controlled client tick with movement trace | Not measured | official and mapped match | Multi-tick traces, GUI, input variety | Lazuli movement oracle |
| `protocol` | 577 frozen server scenarios; 481 replayable by `--qualify protocol` | 481/577 rows replayable | official only | Last receipt (full replayable set, one job): 461/481 match. m643's frozen persisted-morning check is wrong for vanilla; m555 and m457 fail in every replay with the merged Packet51 sub-volumes; m599 needs a second replay to refreeze; m131 and m634 hash live chunk content; the other 14 are mob, random-drop or timing flakes. See the resume notes | Lazuli server tests, external conformance, functional census |
| `worldgen` | 9x9 chunks for six seeds, Overworld and Nether, generation, population and lighting | JaCoCo optional, not pinned | official and mapped match | Other dimensions' edge cases, structure variety beyond the seeds | Lazuli worldgen tests (`m111`, `m121` cross-check) |
| `saves` | Fresh, scripted, round-trip and autosave/unload/reload worlds; 17 NBT schemas | Not pinned | official and mapped match | Player inventory variety, more tile entities | Lazuli persistence |
| `rendering` | Nothing | None | None | Everything | None |

## Variants

| Variant | State |
| --- | --- |
| `vanilla` | Evidence above |
| StationAPI | `m620-stationapi-testkit-driver` and `b173-stationapi-world-controls-cycle` refrozen on the first-party probe mod (`mods/probes/stationapi`), running headless on Mesa EGL surfaceless with inline resource/tag reloads |
| `modloadermp` | `server-simulation`, loader-neutral: the nine vanilla cases on the ModLoaderMP server overlay, official twin twice (JDK 21, ModLoader's Java 8 reflection emulated in the agent). Two cases equal vanilla; four differ only by ModLoaderMP's 0xE6 mod-check packet at login; three diverge in the tick of `/time set` (the overlay's `ConsoleCommandHandler` does not shift scheduled ticks). All listed in the PIN |
| `modloadermp+probe` | `server-simulation`, native era: the first-party ModLoaderMP probe in one version-3 case (`probe-surfaces`): registry, worldgen hook, block, tile entity, entity, item, recipe and 0xE6 packets; official twin twice. Mod-class coverage is not measured |
| StationAPI on the server | No `server-simulation` evidence yet: needs a Knot launch and an intermediary-name (biny) twin |
| ModLoader client, Forge | TestKit providers exist; no variant evidence yet |

## Known gaps outside the domains

- 481 of the 577 protocol rows run through `--qualify`; the other 96 use runners it cannot drive.
- Smokes `m26-native-multiplayer`, `m32-remote-terrain-render` and `m33-chunk-traversal` are
  cited by the network semantics catalog and wait for a replacement before removal.

## Protocol repair: resume notes

- Receipt: `evidence/b1.7.3/vanilla/protocol/receipt.properties`, 461/481 at `d8631fa65`, one job. `--qualify` through the
  Gate stops after 14,400 s; on a loaded workstation one sequential job does not finish in that
  time, so the receipt run called `java -Xmx1g -cp .worldline/gate/classes ExternalConformance
  --qualify=vanilla/protocol` with `WORLDLINE_EXTERNAL_JOBS=1` (4 h 45 min). The per-row report is
  not committed.
- Adapter: the block cache dropped every Packet51 sub-volume. The server sends one instead of
  Packet52 when ten or more blocks of a chunk change in one tick, so fire spread, ore fade, melt and
  fluid states that arrived that way never reached the client. The cache now merges them
  (`B173ChunkRegionMerge`). `awaitHealth` now sends the Packet10 pulse, because the server sends
  Packet8 only from the player update each Packet10 drives; that fixed m258 to m266.
- Fixed and passing twice: m258 to m266, m153, m333, m397 (dispenser wait for `23:4`), m606, m386,
  m308, m67, m23, m28 to m31, m65 and m66 (varying values moved off the signal line; m31 also logs
  in on sand). m65's frozen signal is unchanged; the smoke now prints it, so Lazuli needs no change.
- Refrozen to two identical official outputs: m112, m317, m361 and m365 (stale frozen values), and
  m415 (frozen with the lossy cache). m415's trace literal `packet53-flowing-lava10-as-11:2` is now
  inaccurate: the 10:2 state arrives in a Packet51 sub-volume.
- FROZEN-WRONG, not refrozen:
  - m643: with `allow-nether=false` the Nether world keeps its own WorldInfo copy, frozen at the
    `time set` value, and `save-all` writes `level.dat` from it last. The persisted time is 18000,
    never morning. With the Nether ticking it is 18647, the Nether's own clock. The persisted-morning
    check needs another observation, for example the time a fresh login receives.
- Fail in every replay with the fix: m555 (three times; it passes with the old cache) samples the
  torch once six ticks after the wool and lands on a 76:4 that a Packet51 sub-volume carries after
  Packet53 75:4, so its wait needs polling. m457 failed three times with the fix and passed once
  with the old cache.
- m599: frozen with the lossy cache like m415. Its flow cell now first shows `8:1` from a
  sub-volume instead of `9:1`; one replay so far, a second is needed before refreezing.
- m131 and m634 hash live chunk content, which now includes merged sub-volumes (lava and water
  flow). m131 passed once and failed once with the fix; they should hash content that no tick
  changes.
- Flaky (mob AI, random drops or timing; both outcomes seen across the replays of this round):
  m570 (failed three times with the repeater unpowered, passed in the receipt run), m451, m452,
  m408, m461, m388, m448, m358, m409, m412, m423, m449, m450, m454, m458, m464, m506, m665,
  `b173-gold-shovel-harvest-lifecycle-cycle` (gravel drops flint) and
  `b173-mushroom-random-tick-conformance-cycle`.
- Next: convert m571, m343 and m594 from fixed windows to polling now that their outcome reaches
  the client.
- Lazuli passes `m156`, so it sends a farmland-hydration BlockChange the official server never
  sends (`requiresSelfNotify[60]` is false); a scenario that pins the absent Packet53 is unwritten.
- `--qualify-changed` replays only what changed: with the PIN at HEAD the plan reads `unchanged`, and
  a file under `smokes/m31-incremental-world/` selects only that row. The protocol PIN's
  `qualified.commit` stays at `f5d92df4b` until a receipt passes.
