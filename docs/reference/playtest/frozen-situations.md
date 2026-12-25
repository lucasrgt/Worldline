---
title: Playtest frozen situations
description: List the 662 Beta 1.7.3 situations with a frozen result and run any of them against a mod or another engine.
status: stable
since: 2.0
---

# Playtest frozen situations

Compare a mod, a port or another engine with the official Beta 1.7.3 game in situations whose result is
already known. The [Atlas](../atlas.md) holds the list: every case with a frozen hash outside the
[protocol suite](../domains.md).

## List the situations

```bash
worldline playtest cases                       # all 662
worldline playtest cases 'saves/*'             # one domain
worldline playtest cases '*redstone*' '*rail*' # by subject
```

Each line has the name, a tab and what the situation covers.

| Domain | Cases | What a case is |
| --- | --- | --- |
| `server-simulation` | 118 | A script of actions on a server, compared tick by tick |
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

Nine cases need their whole group, so `check` answers `SKIPPED` and names the command that runs it:
`realtime/bands`, `wire/replay-world-state` and the seven `worldgen/targeted-digests` cases. A `rendering`
case needs EGL and the Mesa version of the evidence; a `window-` case needs an X server and the sound files.

## Compare your own version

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
| `--out=DIR` | none | Folder for the trace and diff of each compared case |
| `--root=DIR` | current folder | Worldline checkout |
| `--work=DIR` | `.worldline/playtest` | Scratch folder |
| `--timeout=SECONDS` | `900` | Limit for each game or command |
| `--keep-scratch` | off | Keeps the files of each run, with the log of the official game |

| Exit code | Meaning |
| --- | --- |
| `0` | Every case that ran is the same |
| `1` | A case failed, or none ran |
| `2` | Unknown option, or no case named |
| `3` | A case differs |
