---
title: Playtest frozen situations
description: List the 1,239 Beta 1.7.3 situations with a frozen result and run any of them with a mod or on another engine.
status: stable
since: 2.0
---

# Playtest frozen situations

Compare a mod, a port or another engine with the official Beta 1.7.3 game in situations whose result is
already known. The list is the one of the [Atlas](../atlas.md), with every row of the protocol suite.

## List the situations

```bash
worldline playtest cases                       # all 1,239
worldline playtest cases 'saves/*'             # one domain
worldline playtest cases '*redstone*' '*rail*' # by subject
```

Each line has the name, a tab and what the situation covers.

| Domain | Cases | What a case is |
| --- | --- | --- |
| `server-simulation` | 118 | A script of actions on a server, compared tick by tick |
| `protocol` | 577 | What a client sees after it joins a server and acts: place, craft, eat, fight, smelt |
| `lighting` | 7 | The same, with each light update between two ticks |
| `client-simulation` | 186 | Keys and mouse on a client; `connect-` cases join a server and `window-` cases open a real window |
| `client-seams` | 5 | Sounds and text the client asks the system for |
| `rendering` | 245 | The pixels of a scene, and `client-options` |
| `saves` | 28 | The files a world leaves on disk |
| `worldgen` | 61 | The blocks of a seed in one dimension |
| `wire` | 11 | The packets of a network session and the state they leave |
| `realtime` | 1 | Bands for wall-clock speed |

## Check the official game

```bash
worldline playtest check saves/region-edge-limits
```

The official game runs the situation and must repeat the frozen hash. It runs on the Java the evidence was
recorded on, which is not the Java of the command: see [game JDK](../game-jdk.md). Set
`WORLDLINE_TWIN_JAVA` to use another one.

85 cases cannot run alone, so `check` answers `SKIPPED` and names the command that runs them:
`realtime/bands`, `wire/replay-world-state`, the seven `worldgen/targeted-digests` cases and 76 `protocol`
cases with a runner of their own. `playtest cases` marks them `not alone`. A `rendering`
case needs EGL and the Mesa version of the evidence; a `window-` case needs an X server and the
sound files, plays in real time and can need `--timeout=3600`.

## Install your mod in the official game

```bash
worldline playtest check 'server-simulation/mp-*' --mod=my-mod.jar
```

Each case runs twice on the official game: once with the loader alone and once with your mod in it. So every
difference comes from the mod, not from the loader. `SAME` means the mod changes nothing in that situation. A
mod that adds blocks to new terrain differs from the start of every case that generates terrain: nearly all the
server ones and nine of the client ones, which mostly play on a flat world.

| Cases | How many | The archive to give |
| --- | --- | --- |
| `server-simulation`, `lighting` | 125 | The server version of the mod |
| `client-simulation`, without `connect-` and `window-` | 136 | The client version |
| `protocol` that can run alone, on `ornithe` and `lazuli-loader` | 501 | The server version |

| Option | Effect |
| --- | --- |
| `--mod=FILE` | The mod's archive; repeat it for a pack |
| `--mod-config=DIR` | Files to put in the game's `config/` |
| `--loader=ID` | `modloadermp`, `stationapi`, `ornithe`, or the Lazuli loader: `lazuli-loader` for the mods of `ornithe`, `lazuli-loader+stationapi`, and `lazuli-loader+modloadermp` on a server |

Without `--loader`, an archive with `fabric.mod.json` runs on `stationapi` when it names StationAPI and on
`ornithe` when it does not; any other archive runs on `modloadermp`, also when it replaces classes of the game.

- The case fails when the game loads no class of an archive, because then the mod did not run and `SAME` would
  mean nothing.
- When a case differs, it runs again with the mod. If the two runs differ, the line says that the mod is not
  repeatable there: it reads the clock, a file or a random number that no seed controls.
- The loader alone must repeat its frozen hash in the cases its [evidence](../server-simulation/variants.md)
  lists. Its trace is kept, so the next mod starts only one game.
- ModLoader reads `mods/` in the order of the file system, as in a real game, so a pack that depends on the
  order of its archives can fail to start.
- On a server, a mod compiled for a Java later than 8 runs on the Java of the command, and so does the loader it is
  compared with.
- Run `java gate/Gate.java` once first, because it compiles the harness. The loader's files must be in
  `local/mods/`, and `stationapi` needs EGL.
- In a `protocol` case a client with no loader and no mod joins the server with your mod, and must see what it
  sees on the official one. The loader alone runs only when it does not. A mod with packets of its own always
  differs there. The servers of ModLoaderMP and StationAPI send such a packet at each login, so `check` skips
  these cases with them.
- To find the mod that breaks a pack, or its conflicts and cost, use [Pack Doctor](../pack-doctor.md).

## Compare your own engine

```bash
worldline playtest check 'server-simulation/mp-*' \
  --candidate="./my-engine {input} {output}" --out=build/differences
```

`check` runs the command once for each case. It replaces these words in it:

| Word | Value |
| --- | --- |
| `{input}` | The input file: the frozen script or scene, or a short spec for `saves`, `worldgen` and `wire` |
| `{output}` | Where the command writes its trace, in the [trace format](../trace-formats.md) of the domain |
| `{domain}` | The domain of the case, as a [scenario file](api-reference/file-formats.md) names it |
| `{workdir}` | An empty folder for this case |

The official result comes from `evidence/` when it is published there. Otherwise the official game records it
once, and `.worldline/playtest-vanilla/` keeps it, so the next comparison starts only your command.

## Compare your own server

A `protocol` case takes a server program instead of a command that writes a trace:

```bash
worldline playtest check 'protocol/*furnace*' --server=./my-server
```

The program starts in an empty folder with a `server.properties`, like the official server. See
[external conformance](../external-conformance.md) for what it must read and print. A real client joins it, and
the case is `SAME` when the client sees what it saw on the official one.

## Read the result

Each case prints one line with its status, name, time and first difference:

```text
DIFFERENT  lighting/light-pair  0 s  first difference at tick 1, block(6,100,-58): official 89:0, candidate 50:0
```

| Status | Meaning |
| --- | --- |
| `SAME` | The trace is the official one |
| `DIFFERENT` | The traces differ; `--out` writes the candidate's `.trace` and a `.diff` with the first 25 differences |
| `FAILED` | A game or the command did not finish, or the official game did not repeat the frozen hash |
| `SKIPPED` | The case cannot run alone, or has no input a candidate can read |

## Options and exit codes

| Option | Default | Effect |
| --- | --- | --- |
| `--candidate=CMD` | none | Command to compare; without it the official game is checked |
| `--server=FILE` | none | Server program for the `protocol` cases |
| `--mod=FILE`, `--mod-config=DIR`, `--loader=ID` | none | Mods in the official game, as above |
| `--out=DIR` | none | Folder for the trace and diff of each compared case |
| `--root=DIR` | current folder | Worldline checkout |
| `--work=DIR` | `.worldline/playtest` | Scratch folder |
| `--jobs=N` | `1` | How many cases run at once, up to 16; allow 2 to 4 GB of memory for each |
| `--timeout=SECONDS` | `900` | Limit for each game or command |
| `--keep-scratch` | off | Keeps the files of each run, with the log of the official game |

| Exit code | Meaning |
| --- | --- |
| `0` | Every case that ran is the same |
| `1` | A case failed, or none ran |
| `2` | Unknown option, or no case named |
| `3` | A case differs |
