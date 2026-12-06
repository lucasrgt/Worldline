---
title: Cross-project contracts
description: The declarative schemas for every cross-project format, the hook-surface IDL, the generator and the drift check.
status: draft
since: 2.0
---

# Cross-project contracts

`contracts/` is the single declarative source for every format that crosses a project boundary:
the traces, scripts and digests that Worldline writes and Lazuli reads, the evidence PIN and
manifest, the Playtest project files and the neutrality proof. It also holds the hook-surface
IDL that the Java lazuli-loader and Lazuli's lazuli-hooks both implement.

```text
contracts/
  formats/<format>.format   one versioned schema per format
  hooks/surface.idl         the versioned mod hook surface
tools/contracts/            schema reader, drift check and generator
```

The schemas are written from what the current writers actually emit and what the frozen evidence
contains. The hand-written readers and writers stay in place for now; the drift check keeps them
and the schemas in step until they are generated.

## Format schema grammar

A schema is a UTF-8 text file. Each line is one statement; `#` starts a comment when it is the
first non-blank character of a line. Field statements are indented and belong to the `line` block
above them; every other statement starts in the first column.

### Header statements

| Statement | Meaning |
| --- | --- |
| `format <id>` | Format id, the file name without `.format` |
| `status stable\|draft` | `draft` formats are not written by any code yet |
| `versions <n> <n> ...` | Every version the schema describes |
| `kind lines\|properties\|json` | Line-oriented records, a `.properties` key set, or a JSON document checked as key paths |
| `header <text>` | `lines`: the exact first line; `{version}` stands for the version number |
| `version-key <key> [<template>]` | `properties`: the key holding the version, as `{version}` or inside a template such as `worldline.neutrality.v{version}` |
| `fixed-version <n>` | The format has no version marker; every file is version `n` |
| `comments` | Lines whose first non-blank character is `#`, and blank lines, are allowed |
| `hand-edited` | People edit the files; a stable format then needs no `writer` |
| `doc <path#anchor>` | The prose reference for the format |
| `evidence <glob>` | Frozen files of this format; repeatable; a `**` segment also matches no folder |
| `sample-over <bytes>` | Files larger than this are sampled by the drift check (default 524288) |
| `writer <path> <regex>` | A writer's source file and a Java regex whose group 1 captures each line tag it emits |
| `reader <path> full\|subset <regex>` | A reader and its tag-capture regex; `full` must handle every tag |
| `type <name> /<regex>/` | A named value type |
| `enum <name> <value> <value> ...` | A named closed value set |

`writer` and `reader` regexes describe how that file spells a line tag in its source (for example
`append\("([a-z+-]+) "`), not a list of tags. The drift check compares the captured set with the
schema's tags.

### Line blocks (`kind lines`)

```text
line <tag> [<label>] [v<range>] [first] [last] [once] [indent <n>] [noscan]
  <field> ...
```

- `<tag>` is the literal first token. `-` means the line has no tag and starts with its first
  field. Several blocks may share a tag; a line is valid when any block for its version matches.
  `<label>` names a block when the tag is shared (`@ set`, `@ use`).
- `v<range>` limits the block to versions, such as `v2-4`, `v3` or `v1,3`. Default: all.
- `first` / `last`: the line must be the first or last line of the file. `once`: at most once.
- `indent <n>`: the line starts with exactly `n` spaces.
- `noscan`: the tag is written through a computed string, so the static writer scan skips it.

Fields follow in order, one per statement, separated from the previous field by one space:

| Field statement | Token form |
| --- | --- |
| `<name> <type>` | a positional value |
| `<name>= <type>` | `<name>=<value>` |
| `'<literal>'` | exactly that token |
| `<name> <type> ...` | the rest of the line, possibly empty or containing spaces |

Modifiers after the type: `?` optional, `*` zero or more, `+` one or more, `v<range>` only in those
versions. A rest-of-line field may be followed by more fields; it then takes the shortest text that
lets them match. Its type constrains that text unless it is `text`. Built-in types: `int` (`-?[0-9]+`), `uint`, `long`, `hex` (`[0-9a-f]+`), `hex8`,
`hex16`, `sha256` (64 hex digits), `bits32` and `bits64` (1 to 8 or 16 lowercase hex digits),
`bool01` (`0|1`), `bool` (`true|false`), `token` (no spaces), `text` (anything), `path`, `dash`
(`-`). A type may also be written inline as `/regex/` or `a|b|c`. A value that can contain spaces
belongs in a rest-of-line field or a quoted-string type, because the generated Rust parser splits
tokens on spaces outside `"..."`.

### Key blocks (`kind properties`)

```text
key <name-pattern> <type> required|optional [v<range>]
param <name> /<regex>/
```

`{param}` segments in a key name match the named parameter's regex (`{entry}.title`). A required
key with a parameter cannot be checked for presence, only for its value.

### JSON documents (`kind json`)

A `json` format uses the same `key` and `param` statements, and `version-key` names the member that
holds the version (or `fixed-version` gives it). The drift check reads the document as key paths: object members join with `.`
and array elements are written `[]`, so every finding's id is `findings[].id`. An object reads `{}`
and an array `[]` when its key is typed; a scalar reads as its JSON text without quotes, and `null`
as `null`. A required key must appear in every object at its parent path, and nowhere else. A
writer regex captures the member names a writer spells; a key path matches the name of its last
segment, and a `{param}` segment matches any name.

## Formats

Worldline tracks <!-- worldline:value repo.contracts.formats -->39<!-- /worldline:value --> format schemas under `contracts/formats/`:

| Schema | Versions | Status | Writers and evidence |
| --- | --- | --- | --- |
| `lockstep-script` | 1–4 | stable | lockstep script generators; `evidence/b1.7.3/vanilla/server-simulation/*.script`, variant and mod scripts |
| `lockstep-trace` | 1–4 | stable | `tools/harness/lockstep/common`; `m1-world.trace` (version 1 only is frozen) |
| `client-script` | 1–5 | stable | client script generators; `evidence/b1.7.3/vanilla/client-simulation`, 1.2.5 client cases |
| `client-trace` | 1–5 | stable | `tools/harness/clientstep`; `basics.trace` |
| `client-net` | 1 | stable | the connect-mode transcript; `clientstep/evidence/connect/*.net` |
| `wire-trace` | 2 | stable | `tools/harness/wire`; every `session.trace` file |
| `wire-client-state` | 1 | stable | the wire client stage lines; `client-state.txt` |
| `terrain-trace` | 1–2 | stable | `tools/harness/terrain`; no frozen body, only hashes |
| `terrain-seeds`, `terrain-cases` | 1 | stable | the worldgen seed and targeted-case lists |
| `saves-digest`, `saves-index` | 1 | stable | `tools/harness/saves`; every `.digest` and `index.txt` |
| `saves-roundtrip-diff` | 1 | stable | the b1.7.3 round-trip diff |
| `saves-roundtrip-diff-summary` | 1 | stable | the 1.2.5 round-trip diff summary |
| `saves-schema` | 1 | stable | `tools/harness/saves`; value-free `saves-schema 1` files across b1.7.3 (36) and 1.2.5 (57) |
| `anvil-chunk-nbt`, `anvil-entity-nbt`, `anvil-tile-entity-nbt` | 1 | stable, hand-edited | 1.2.5 Anvil chunk, 41 entity, and 11 TileEntity NBT schemas read by mods (`evidence/1.2.5/vanilla/saves/schemas/`) |
| `anvil-level-dat-nbt`, `anvil-player-dat-nbt`, `anvil-map-data-nbt` | 1 | stable, hand-edited | 1.2.5 Anvil `level.dat`, `players/*.dat`, and `data/{idcounts,map_*}.dat` schemas |
| `anvil-itemstack-nbt` | 1 | draft | 1.2.5 ItemStack `id`/`Count`/`Damage`/`Slot` + `tag`/`tag.ench[]` + custom mod keys |
| `evidence-pin` | 2–3 | stable, hand-edited | every `PIN` |
| `evidence-manifest` | 1–2 | stable, hand-edited | `evidence/manifest.properties` |
| `protocol-receipt`, `verify-receipt` | 1 | stable | the protocol suite receipt and the verify receipts |
| `mod-surface` | 1 | stable | `tools/harness/modscan`; the eight mod-surface ledgers (two games; local, community, union and MCArchive) |
| `mod-surface-gaps` | 1 | stable | `ModScan mod-surface-gaps`; the two community and two MCArchive gap lists |
| `backport-surface` | 1 | stable | `ModScan backport-surface`; 1.2.5-to-b1.7.3 bridge classification of called vanilla members |
| `era-correspondence` | 1 | stable | `ModScan era-delta --correspondence-out`; built from the official JARs, so no committed evidence |
| `playtest-project`, `playtest-contract` | 1 | draft | none yet |
| `playtest-parity` | 1 | stable, hand-edited | the Playtest capability matrix, `contracts/playtest/parity.tsv` |
| `neutrality` | 1 | draft | none yet |
| `pack-doctor-report` | 1 | stable | `tools/packdoctor`; the fixture pack's `report.json` |
| `pack-doctor-idmap`, `pack-doctor-heal` | 1 | stable | `tools/packdoctor`; the fixture `idmap.json` and `heal.json` |
| `realtime-bands` | 1 | stable | `tools/harness/realtime`; the real-time tolerance bands `bands.txt` |
| `pack-doctor-pack` | 1 | stable, hand-edited | Doctor and minimizer manifests; the fixture `pack.json` |

### Playtest project and contract

`playtest-project` describes the `playtest.properties` file at the root of a mod repository, and
`playtest-contract` one `playtest/contracts/<id>.contract`. Both are drafts: they follow the
Playtest spec and no code reads or writes them yet. Their version is the `v<n>` suffix of
`schema=worldline.playtest.project.v1` and `schema=worldline.playtest.contract.v1`.

### Playtest capability matrix

`playtest-parity` describes `contracts/playtest/parity.tsv`: one tab-separated row per engine capability,
naming the Playtest surface that reaches it, its status and the test that proves it. The gate step
`playtest-parity` checks it against the evidence manifest and generates the
[capability matrix page](playtest/capability-parity.md) from it.

### Neutrality proof

`neutrality` describes a `schema=worldline.neutrality.v1` declaration: an optimization variant
whose claim is `behavior-neutral`. The proof it names is that every case of the `base` variant,
run under the optimized variant in each listed domain, has the base trace hash. It is a draft.

### Mod-surface ledgers

`mod-surface` and `mod-surface-gaps` are tab-separated. The schema grammar separates fields with
one space, so each row is one field whose type is the whole tab-separated row. The drift check
reads a `\t` escape in a writer or reader source as the tab it stands for.

## Hook-surface IDL

The two `census` declarations import the Beta and 1.2.5 mod-surface ledgers. The
neutral events and behaviours are the mod-facing interface. The generated census
interfaces expose descriptor-level calls, overriding callbacks, class handles,
field accessors and reflective lookups. The game, owner, member kind and JVM
descriptor determine each binding. In both languages reference values are opaque
handles; primitive parameters keep their JVM widths. The first argument identifies
the host receiver or class. A listed setter describes the field access shape;
the host enforces the field's access permissions.

The generator writes `hooks/bindings.tsv` next to the Java and Rust sources. Its
`--verify` check compares compiled Java methods and Rust trait methods against the
IDL and both ledgers. A missing method on either side fails verification.


`contracts/hooks/surface.idl` (version 1) lists what a mod sees, with names that describe
behaviour and are neutral to Java and Rust:

- `handle`: an opaque reference owned by the host (`World`, `Entity`, `Nbt`, ...);
- `struct` and `enum`: plain data (`BlockPos`, `ItemStack`, `Side`, ...);
- `event`: a notification from the host to the mod; `cancellable` events return whether the
  action goes ahead;
- `call`: a request from the mod to the host;
- `behavior`: the callbacks a mod implements for an object it registered (a block, an item, a tile
  entity, an inventory, a window, an entity, a screen, a renderer). A method the mod does not
  implement keeps the vanilla behaviour.

Every member records the sources it was seeded from with `from <source>:<name>[=<count>]`:
ModLoader's `BaseMod`, ModLoaderMP's `BaseModMp`, the ModLoader static API, StationAPI's event
classes and the 1.2.5 mod-surface census. Only names and counts are recorded. The generated
`SURFACE` list holds one id per event, call and behaviour method, so a coverage test on each side
can prove that both implementations implement every member.

## Generator

`java tools/contracts/Contracts.java generate` writes, under the ignored `.worldline/contracts/`:

| Output | Consumer |
| --- | --- |
| `java/worldline/worldline/contracts/<Format>Format.java` | Worldline readers and writers |
| `java/lazuli-loader/lazuli/loader/contracts/<Format>Format.java` | the Java lazuli-loader |
| `java/lazuli-loader/lazuli/loader/hooks/HookSurface.java` | the Java lazuli-loader hook interfaces |
| `rust/lazuli-oracle/src/contracts/<format>.rs`, `runtime.rs`, `mod.rs` | Lazuli's lazuli-oracle |
| `rust/lazuli-hooks/src/lib.rs` | Lazuli's lazuli-hooks traits |

Each Java format class holds the format id, versions, header, a constant per tag or key, the exact
line regex of every block in every version, a `parse(line, version)` that returns the matched
block and its field values, and one typed class per block. Properties formats get the key table and
`validate(properties, version)`. The Java targets Java 8, so the same source runs in the game JVM.
Each Rust module holds the same constants, the block or key spec tables, one struct per block, a
`Line` enum and `parse_line(line, version)`. The Rust runtime (`tools/contracts/rust/runtime.rs`)
matches tokens with backtracking and checks built-in types exactly; named regex types only
require a non-empty token, since Lazuli links no regex engine. The hook surface becomes a Java
class with `Events`, `Host` and one interface per behaviour, and Rust `Events`, `Host` and
behaviour traits.

## Changing a format

1. Bump the version in the writer and add it to `versions`. A change that an old reader would
   misread always needs a new version.
2. Update the schema: new lines and fields carry `v<new>`, removed ones stop at the old version.
3. Regenerate both sides with `java tools/contracts/Contracts.java generate`.
4. Update the hand-written writer and readers (Worldline and Lazuli) in the same change, then run
   the gate. The drift check fails while either side still disagrees with the schema.

## Drift check

The gate step `contracts` runs `java tools/contracts/Contracts.java check`:

- every schema parses, and every `doc`, `writer` and `reader` path exists;
- every line of every frozen evidence file of a format must match a block of that format and
  version, and `first`, `last` and `once` hold; files larger than `sample-over` are checked on
  their first 4096 lines, their last 1024 lines and every 16th line between; every key of a
  properties file must be described and have a valid value, and required keys must be present;
- the tags captured from all of a format's `writer` sources must equal the schema's tags (minus
  `noscan` tags; the header's first word may also be captured), and each `reader`'s captured tags must be a subset (`subset`) or equal
  (`full`). A captured key also matches a `{param}` key when it equals one of the key's literal
  segments, so `.pin` matches `{entry}.pin`;
- a self-test makes one-sided changes in a throwaway repository (an undescribed line, an unknown
  version, a field outside its version, a writer tag or key the schema lacks, a schema tag no
  writer emits, a reader tag the schema lacks, a missing required key, a JSON member missing from one
  array element, an undescribed JSON member) and expects each to fail;
- the generator runs and its Java output compiles with `--release 8`.

`java tools/contracts/Contracts.java drift <format>...` runs the drift check on some formats only.
A one-sided change to a writer, a reader, the evidence or the schema therefore fails the gate.
