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
| `specs` | string | `"build/classes/java/worldlineTest"` | project | Compiled specs for the CLI: a class directory or a JAR. |
| `spec_class` | string | `"*"` | project | Spec class the CLI runs; `*` runs every spec. |
| `classpath` | array of strings | `[]` | project | Extra classes and JARs for specs and the game. |
| `world` | string | `"worldline-test-world"` | project | World path handed to the runtime provider. |
| `snapshots` | string | `"snapshots"` | project | Folder of `toMatchSnapshot` files. |
| `game_files` | string | `""` | both | Folder with `minecraft.jar` and `minecraft_server.jar`; empty means `.local/oracles/b1.7.3`. |
| `cache` | string | `""` | both | Folder for downloaded Playtest JARs; empty means the Gradle cache. |
| `game_jdk` | string | `""` | both | JDK the Gradle plugin runs specs with; empty means Gradle's JDK. |
| `runtime.enabled` | boolean | `true` | project | `false` runs specs without the game. |
| `runtime.provider` | string | `"worldline.b173.B173TestRuntimeProvider"` | project | Runtime provider class or runtime id. |
| `runtime.seed` | integer | `173` | project | World seed of each run. |
| `runtime.lock` | string | `".local/official-runtime.lock"` | project | File lock that keeps one game open at a time. |
| `runtime.overlay` | boolean | `false` | project | Asks the provider to draw a progress HUD in the game window. |
| `report.reporters` | array of strings | `["default", "agent", "junit"]` | project | Reporters of a run: default, verbose, dot, json, junit, agent. |
| `report.artifacts` | string | `"build/worldline/results"` | project | Folder of per-test artifacts. |
| `report.junit` | string | `"build/test-results/worldlineTest/TEST-worldline.xml"` | project | File the junit reporter writes. |
| `report.json` | string | `"build/worldline/report.json"` | project | File the json reporter writes. |
| `doctor.base` | string | `""` | project | Worldline variant a pack runs on; the Doctor's `--base`. |
| `doctor.suppressions` | array of strings | `[]` | project | Suppression files the Doctor applies. |
| `matrix.loader` | array of strings | `[]` | project | Hosts to run the same tests on, one run each. |
<!-- config-keys:end -->

A key written as `table.key` lives under a `[table]` header: `runtime.seed` is `seed` under
`[runtime]`. Every key is optional, so an empty `playtest.toml` is valid.

The table lists the keys Playtest reads today. The keys the 2.0 guides add, such as `[modpack]`, are under
[planned keys](#planned-keys).

## File rules

- The file is UTF-8 TOML. Playtest reads strings (`"..."` or `'...'`), integers, `true` and
  `false`, arrays of one type, `#` comments and `[table]` headers. Floats, dates, inline tables
  and dotted keys fail with the file and line.
- Relative paths in `playtest.toml` start at the folder that holds it. Paths in the user config
  are absolute or start with `~/`.
- An unknown key or table fails with its file, line and the nearest valid name:

  ```text
  playtest.toml:2: unknown key runtime.sed; did you mean runtime.seed?
  ```

- A value of the wrong type fails with `<key> in <file>:<line> must be <type>`. A string key
  outside the `both` group and `doctor.base` cannot be empty.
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
`loader = "lazuli"` and fail otherwise with `mods mix archive types`. The runtime takes one archive
today: more than one fails with `running more than one mod archive is not available yet`.

```toml title="playtest.toml"
mods = ["libs/other-mod.jar"]
```

### `specs`

The compiled specs that `worldline test` runs: a class directory or a JAR. The Gradle plugin
ignores it and runs the specs it compiles.

```toml title="playtest.toml"
specs = "build/spec-classes"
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

The folder where the Gradle plugin keeps the Playtest JARs it downloads, one subfolder per
version. Empty means `~/.gradle/caches/worldline-playtest`. The Gradle property
`worldline.distributionDir` replaces it.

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

The world seed of tests that do not set their own (`--seed`). A number has no quotes; text needs quotes and works
like the Create World screen in Beta 1.7.3: quoted text that is a whole number is read as that number, so
`seed = "42"` equals `seed = 42`, and any other text becomes the seed through Java's `String.hashCode()`.
Text seeds are planned for 2.0; today the value must be a number.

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
json = "build/report.json"
```

## `[doctor]`

The Doctor reads this table from `playtest.toml` in the current folder. A flag on the command line
wins over it. Today the Doctor runs as `worldline doctor`; in 2.0 it is
`./gradlew playtestDoctor`.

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

## `[matrix]`

### `matrix.loader`

Hosts to run the same tests on, once per host, with the results side by side. Each item is a
`loader` value other than `auto`. The key parses and validates; a non-empty list fails before the
run with `[matrix] loader is not available yet`.

```toml title="playtest.toml"
[matrix]
loader = ["modloader", "lazuli"]
```

## Planned keys

Planned for 2.0; today an unknown key fails, so these keys fail until they ship. Each one is described on the guide
page that uses it.

| Key or table | Type | Use | Guide |
| --- | --- | --- | --- |
| `extensions` | array of strings | Playtest extensions to load, as Maven coordinates | [Extensions](../../guides/playtest/authoring/extensions.md) |
| `[modpack]` `name`, `loader`, `mods`, `exclude`, `world` | strings and arrays | The modpack's mods and the world its game checks use | [Test a modpack](../../guides/playtest/testing-a-modpack/modpacks.md#describe-the-modpack) |
| `[modpack.side]` | table of strings | Mods that run only on `client` or `server` | [Test a modpack](../../guides/playtest/testing-a-modpack/modpacks.md#describe-the-modpack) |
| `[modpack.order]` | table | Which mod loads after which | [Test a modpack](../../guides/playtest/testing-a-modpack/modpacks.md#describe-the-modpack) |
| `[modpack.config]` | table of strings | Config files copied into the game's `config/` | [Test a modpack](../../guides/playtest/testing-a-modpack/modpacks.md#describe-the-modpack) |
| `[modpack.download]` | table of strings | Where each mod is downloaded from | [Maintain a modpack](../../guides/playtest/modpacks/maintain-a-modpack.md#download-mods-instead-of-committing-them) |
| `[doctor.allow]` | table of strings | Doctor findings kept on purpose, with the reason | [Maintain a modpack](../../guides/playtest/modpacks/maintain-a-modpack.md#accept-a-warning-on-purpose) |
| `[doctor.budget]` `tick`, `memory` | strings | The cost each mod may add | [Maintain a modpack](../../guides/playtest/modpacks/maintain-a-modpack.md#set-a-performance-budget) |
| `[determinism]` `allow` | array of strings | Calls the determinism scan may ignore | [Determinism hazards](../../guides/playtest/cases-and-fixtures/determinism.md#allow-a-safe-call) |
| `[server]` | table | `server.properties` keys for server tests | [Server properties](../../guides/playtest/servers/server-properties.md) |
| `auto_tick` | integer | Turns on auto-tick: the bound, in ticks, that each game assertion waits | [Waiting for the game](../../guides/playtest/learn/ticking-the-game.md#let-playtest-tick-for-you) |

`loader = "forge"` and a text `runtime.seed` are planned with them.

## Precedence

Each key takes the first value it finds, high to low:

1. A flag: a CLI option, a `playtest {}` block in `build.gradle.kts`, or a Gradle property.
2. `playtest.toml`.
3. The user config.
4. The default in the table above.

The official JARs also read `WORLDLINE_CLIENT_JAR` and `WORLDLINE_SERVER_JAR` at the flag level,
and `WORLDLINE_ARTIFACT_ROOT` in place of the default.
