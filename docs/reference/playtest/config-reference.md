---
title: Config file reference
description: Every key of playtest.toml and the Playtest user config, with its type, default, the file it may appear in, and an example.
status: stable
since: 2.0
order: 1
---

# Config file reference

Look up a key of `playtest.toml` or of the [user config](../../guides/playtest/configuration/user-config.md).
For ready-made files, see [configure Playtest](../../guides/playtest/configuration/configure-playtest.md).

## Keys

"File" says where a key may appear: `project` keys only in `playtest.toml`, `both` keys also in the
user config.

<!-- config-keys:start -->
| Key | Type | Default | File | Use |
| --- | --- | --- | --- | --- |
| `game` | string | `"b1.7.3"` | project | Game version the specs target. |
| `loader` | string | `"auto"` | project | Host that runs the game and loads the mods; auto detects it. |
| `mods` | array of strings | `[]` | project | Mod archives besides your build output; types are detected. |
| `extensions` | array of strings | `[]` | project | Playtest extensions to load, as Maven coordinates. |
| `specs` | string | `"src/playtest/java"` | project | Spec source directory, or compiled classes/JAR for the CLI. |
| `spec_class` | string | `"*"` | project | Spec class the CLI runs; `*` runs every spec. |
| `classpath` | array of strings | `[]` | project | Extra classes and JARs for specs and the game. |
| `world` | string | `"worldline-test-world"` | project | World path handed to the runtime provider. |
| `snapshots` | string | `"snapshots"` | project | Folder of `toMatchSnapshot` files. |
| `game_files` | string | `""` | both | Folder with `minecraft.jar` and `minecraft_server.jar`; empty means `.local/oracles/b1.7.3`. |
| `cache` | string | `""` | both | Folder for downloaded Playtest JARs; empty means the user Playtest cache. |
| `game_jdk` | string | `""` | both | JDK the Gradle plugin runs specs with; empty means Gradle's JDK. |
| `runtime.enabled` | boolean | `true` | project | `false` runs specs without the game. |
| `runtime.provider` | string | `"worldline.b173.B173TestRuntimeProvider"` | project | Runtime provider class or runtime id. |
| `runtime.seed` | integer or string | `173` | project | World seed of each run, as integer or text. |
| `runtime.lock` | string | `".local/official-runtime.lock"` | project | File lock that keeps one game open at a time. |
| `runtime.overlay` | boolean | `false` | project | Asks the provider to draw a progress HUD in the game window. |
| `report.reporters` | array of strings | `["default", "agent", "junit"]` | project | Reporters of a run: default, verbose, dot, json, junit, agent. |
| `report.artifacts` | string | `"build/playtest/artifacts"` | project | Folder of per-test artifacts. |
| `report.junit` | string | `"build/playtest/junit.xml"` | project | File the junit reporter writes. |
| `report.json` | string | `"build/playtest/report.json"` | project | File the json reporter writes. |
| `report.html` | string | `"build/playtest/report.html"` | project | Offline HTML report written after each run. |
| `modpack.name` | string | `""` | project | Display name of the modpack shown in headers. |
| `modpack.loader` | string | `""` | project | Host that loads the modpack; empty uses top-level loader. |
| `modpack.mods` | array of strings | `[]` | project | Mod paths and globs that form the modpack. |
| `modpack.exclude` | array of strings | `[]` | project | Paths and globs excluded from modpack.mods. |
| `modpack.world` | string | `""` | project | Save folder copied for modpack world checks and heal. |
| `modpack.side` | table of strings | `{ }` | project | Mods restricted to `client` or `server` side. |
| `modpack.order` | table of order rules | `{ }` | project | Per-mod load order rules (`after`, `before`). |
| `modpack.config` | table of strings | `{ }` | project | Config files copied into the game `config/` folder. |
| `modpack.download` | table of strings | `{ }` | project | Mod download URLs pinned into `playtest.lock`. |
| `doctor.base` | string | `""` | project | Worldline variant a pack runs on; the Doctor's `--base`. |
| `doctor.suppressions` | array of strings | `[]` | project | Suppression files the Doctor applies. |
| `doctor.allow` | table of strings | `{ }` | project | Accepted Doctor finding keys mapped to reasons. |
| `doctor.budget.tick` | string | `""` | project | Per-tick budget enforced by `playtestDoctor --run`. |
| `doctor.budget.memory` | string | `""` | project | Memory budget enforced by `playtestDoctor --run`. |
| `matrix.loader` | array of strings | `[]` | project | Hosts to run the same tests on, one run each. |
<!-- config-keys:end -->

A key written as `table.key` lives under a `[table]` header: `runtime.seed` is `seed` under
`[runtime]`. Every key is optional, so an empty `playtest.toml` is valid.

The table lists every key Playtest reads today. Keys still planned for upcoming engine work are under
[planned keys](#planned-keys).

## File rules

- The file is UTF-8 TOML. Playtest reads strings (`"..."` or `'...'`), bare and quoted keys, integers,
  `true` and `false`, arrays of one type, single-line inline tables (`{ key = value }`), `#` comments
  and `[table]` headers. Floats, dates and dotted keys fail with the file and line.
- Relative paths in `playtest.toml` start at the folder that holds it. Paths in the user config
  are absolute or start with `~/`.
- An unknown key or table fails with its file, line and the nearest valid name:

  ```text
  playtest.toml:2: unknown key runtime.sed; did you mean runtime.seed?
  ```

- A value of the wrong type fails with `<key> in <file>:<line> must be <type>`. A string key whose
  default is non-empty cannot be empty.
- Without `playtest.toml`, every key takes its default; Playtest runs and detects the loader from
  the mod.

## Top-level keys

### `game`

The game version the specs target, written by `worldline init`. The Gradle plugin copies it to
`worldline.runtime`; nothing else reads it yet.

```toml title="playtest.toml"
game = "b1.7.3"
```

### `loader`

The host that runs the game and loads the mods.

| Value | Host |
| --- | --- |
| `auto` | Detected from the mods: a ModLoader or ModLoaderMP mod gives `modloader`, a StationAPI mod (`fabric.mod.json` that names `stationapi`) gives `stationapi`, a jar-mod or no mod gives `vanilla` |
| `vanilla` | The official game plus jar-mods |
| `modloader` | ModLoader, with ModLoaderMP on top |
| `stationapi` | StationAPI |
| `lazuli` | The lazuli-loader, which hosts ModLoader, ModLoaderMP, jar-mods, StationAPI and the 1.2.5 bridge together. Not available yet |

Before a run, the CLI and the Gradle plugin check the host against the type of every mod archive.
A host that cannot load a mod fails and names the host to use. `lazuli` parses and validates, then
fails with `loader lazuli is not available yet`. The runtime still comes from
[`runtime.provider`](#runtimeprovider): use `modloader-b1.7.3` for `modloader` and
`stationapi-b1.7.3` for `stationapi`.

```toml title="playtest.toml"
loader = "stationapi"
```

### `mods`

Mod archives besides your build output, which the Gradle plugin adds itself (see
[discovery](api-reference/gradle-plugin.md#discovery)). Paths start at the project folder. Each
archive's type is detected as for `loader = "auto"`. Archives of more than one type need
`loader = "lazuli"` and fail otherwise with `mods mix archive types`. Without `[modpack]`,
single-run `mods` holds one archive.

```toml title="playtest.toml"
mods = ["libs/other-mod.jar"]
```

### `extensions`

Maven coordinates of Playtest extensions added to the `playtest` implementation dependencies by
the Gradle plugin.

```toml title="playtest.toml"
extensions = ["org.example:playtest-ext:1.0.0"]
```

### `specs`

The spec source directory (default `src/playtest/java`) compiled by Gradle's `playtest` source
set, or a `.java` source directory, compiled class directory, or JAR handed to the CLI.

```toml title="playtest.toml"
specs = "src/playtest/java"
```

### `spec_class`

The spec class to run; `*` runs every spec under `specs`. `worldline test SPEC` replaces it for
one run.

```toml title="playtest.toml"
spec_class = "example.ChestSpec"
```

### `classpath`

Extra class directories and JARs for the spec compile and run. The CLI passes them as
`--classpath`; the plugin adds them to `productClasspath`, which turns its discovery off.

```toml title="playtest.toml"
classpath = ["../build/classes/java/main", "libs/api.jar"]
```

### `world`

The world path handed to the runtime provider (`--world`). b1.7.3 uses only its last name.

```toml title="playtest.toml"
world = "fixtures/flat-world"
```

### `snapshots`

The folder of `toMatchSnapshot` files (`--snapshots`). See
[snapshots](api-reference/project-files.md#snapshots).

```toml title="playtest.toml"
snapshots = "src/test/snapshots"
```

### `game_files`

The folder that holds the official `minecraft.jar` and, for server tests, `minecraft_server.jar`.
Empty means `.local/oracles/b1.7.3` in the project. Usually set once in the user config.

```toml title="~/.config/playtest/config.toml"
game_files = "~/minecraft/b1.7.3"
```

### `cache`

The folder where Playtest caches downloaded distributions, official game JARs, Temurin 8 runtimes,
and downloaded modpack archives. Empty uses `$XDG_CACHE_HOME/playtest` (default `~/.cache/playtest`,
or `%LOCALAPPDATA%\playtest` on Windows). The Gradle property `worldline.distributionDir` replaces
distribution resolution directly.

```toml title="~/.config/playtest/config.toml"
cache = "~/.cache/playtest"
```

### `game_jdk`

The JDK home the Gradle plugin starts the runner with; the game runs in that JVM. Empty means
the JDK that runs Gradle. The CLI runs on the JDK you start it with and ignores this key.

```toml title="~/.config/playtest/config.toml"
game_jdk = "/usr/lib/jvm/java-21"
```

## `[runtime]`

### `runtime.enabled`

`false` runs specs without the game: the CLI passes `--no-runtime`, the plugin sets
`noRuntime`, and the project Doctor skips the client JAR check.

```toml title="playtest.toml"
[runtime]
enabled = false
```

### `runtime.provider`

The runtime provider: a class name or a runtime id such as `stationapi-b1.7.3`. See
[runtimes](../../guides/playtest/overview/runtimes.md).

```toml title="playtest.toml"
[runtime]
provider = "stationapi-b1.7.3"
```

### `runtime.seed`

The world seed of tests that do not set their own (`--seed`). A number has no quotes; text needs
quotes and works like the Create World screen in Beta 1.7.3: quoted whole integers parse numerically
(`seed = "42"` equals `seed = 42`), and any other non-empty text becomes the seed through Java's
`String.hashCode()`.

```toml title="playtest.toml"
[runtime]
seed = 42             # a number
# seed = "gargamel"   # text, the same world as typing gargamel in the game
```

### `runtime.lock`

The lock file that keeps one game open at a time across runs (`--runtime-lock`).

```toml title="playtest.toml"
[runtime]
lock = ".worldline/official-runtime.lock"
```

### `runtime.overlay`

`true` asks the provider to draw a progress HUD in the game window (`--overlay`).

```toml title="playtest.toml"
[runtime]
overlay = true
```

## `[report]`

### `report.reporters`

The reporters of a run: `default`, `verbose`, `dot`, `agent`, `json`, `junit`. At least one;
an unknown name fails. See [reading results](../../guides/playtest/reports/reading-results.md).

```toml title="playtest.toml"
[report]
reporters = ["dot", "junit"]
```

### `report.artifacts`

The root of the per-test artifact folders (`--artifacts`). See
[artifacts](api-reference/project-files.md#artifacts).

```toml title="playtest.toml"
[report]
artifacts = "build/playtest/artifacts"
```

### `report.junit`

The file the `junit` reporter writes (`--junit`).

```toml title="playtest.toml"
[report]
junit = "build/junit.xml"
```

### `report.json`

The file the `json` reporter writes (`--json`).

```toml title="playtest.toml"
[report]
json = "build/playtest/report.json"
```

### `report.html`

The offline HTML report written after every run (`--html`).

```toml title="playtest.toml"
[report]
html = "build/playtest/report.html"
```

## `[modpack]`

Modpack metadata, globs, ordering, side rules, config staging, and downloads.

### `modpack.name`

Display name shown in Doctor headers. Empty uses the project directory name.

```toml title="playtest.toml"
[modpack]
name = "Skyblock Classic"
```

### `modpack.loader`

Host that loads the modpack (`vanilla`, `modloader`, `stationapi`, `auto`, or `lazuli`). Empty
falls back to top-level `loader`.

```toml title="playtest.toml"
[modpack]
loader = "modloader"
```

### `modpack.mods`

Mod paths and globs relative to the project folder that compose the pack.

```toml title="playtest.toml"
[modpack]
mods = ["pack/mods/*.jar", "pack/mods/*.zip"]
```

### `modpack.exclude`

Paths and globs excluded from `modpack.mods`.

```toml title="playtest.toml"
[modpack]
exclude = ["pack/mods/old-*.jar"]
```

### `modpack.world`

Save folder copied when running world checks and `playtestHeal`.

```toml title="playtest.toml"
[modpack]
world = "pack/world"
```

### `modpack.side`

Table mapping mod IDs to `"client"` or `"server"`.

```toml title="playtest.toml"
[modpack.side]
"minimap" = "client"
"backup-tool" = "server"
```

### `modpack.order`

Table mapping mod IDs to inline tables with `after` and/or `before` lists of mod IDs.

```toml title="playtest.toml"
[modpack.order]
"better-arrows" = { after = ["arrow-fix"] }
```

### `modpack.config`

Table mapping destination config names in `config/` to source files in the pack repository.

```toml title="playtest.toml"
[modpack.config]
"examplemod.cfg" = "pack/config/examplemod.cfg"
```

### `modpack.download`

Table mapping mod IDs to HTTPS download URLs cached in `<cache>/mods/` and pinned in
`playtest.lock`.

```toml title="playtest.toml"
[modpack.download]
"better-arrows" = "https://example.com/better-arrows-1.2.zip"
```

## `[doctor]`

The Doctor reads this table from `playtest.toml` in the project directory. Command-line options
win over it. Run via `./gradlew playtestDoctor` or `playtest doctor`.

### `doctor.base`

The Worldline variant whose loaders a pack runs on. Passed as `--base` to `check`, `diff`,
`heal`, `integrity` and `profile` when the command has no `--base`. See the
[Doctor reference](../pack-doctor.md).

```toml title="playtest.toml"
[doctor]
base = "stationapi"
```

### `doctor.suppressions`

Suppression files, relative to the project. Each one is passed as `--suppressions` to `check`,
`diff` and `triage`, before any on the command line.

```toml title="playtest.toml"
[doctor]
suppressions = ["doctor-suppressions.json"]
```

### `doctor.allow`

Accepted Doctor finding keys mapped to human reasons explaining why each warning or overlap is kept.

```toml title="playtest.toml"
[doctor.allow]
"class-overlap:EntityArrow" = "arrow-fix replaces the arrow on purpose"
```

### `doctor.budget.tick`

Maximum per-tick cost a single mod may add during `playtestDoctor --run` (`ns`, `us`, `ms`, or `s`).

```toml title="playtest.toml"
[doctor.budget]
tick = "5ms"
```

### `doctor.budget.memory`

Maximum RSS memory a single mod may add during `playtestDoctor --run` (`KB`, `MB`, or `GB`).

```toml title="playtest.toml"
[doctor.budget]
memory = "150MB"
```

## `[matrix]`

### `matrix.loader`

Hosts to run the same tests on sequentially, once per host, with side-by-side matrix summary
output. Each item is a valid `loader` host other than `auto`; unavailable hosts such as `lazuli`
fail with `loader <host> is not available yet`.

```toml title="playtest.toml"
[matrix]
loader = ["vanilla", "modloader"]
```

## Planned keys

Remaining planned keys; unknown keys fail closed until shipped. Each one is described on its guide page.

| Key or table | Type | Use | Guide |
| --- | --- | --- | --- |
| `[determinism]` `allow` | array of strings | Calls the determinism scan may ignore | [Determinism hazards](../../guides/playtest/cases-and-fixtures/determinism.md#allow-a-safe-call) |
| `[server]` | table | `server.properties` keys for server tests | [Server properties](../../guides/playtest/servers/server-properties.md) |
| `auto_tick` | integer | Turns on auto-tick: the bound, in ticks, that each game assertion waits | [Waiting for the game](../../guides/playtest/learn/ticking-the-game.md#let-playtest-tick-for-you) |

`loader = "forge"` is planned once Forge host integration lands.

## Precedence

Each key takes the first value it finds, high to low:

1. A flag: a CLI option, a `playtest {}` block in `build.gradle.kts`, or a Gradle property.
2. `playtest.toml`.
3. The user config.
4. The default in the table above.

The official JARs also read `WORLDLINE_CLIENT_JAR` and `WORLDLINE_SERVER_JAR` at the flag level,
and `WORLDLINE_ARTIFACT_ROOT` in place of the default.
