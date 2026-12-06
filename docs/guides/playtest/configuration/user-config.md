---
title: User config
description: Where the Playtest user config lives on Linux, macOS and Windows, the three machine settings it holds, and the order in which settings win.
status: stable
since: 2.0
order: 2
---

# User config

Tell Playtest once where your game files, download cache and JDK are, for every project on your
machine. Project settings stay in [`playtest.toml`](configure-playtest.md).

## Where it lives

| System | File |
| --- | --- |
| Linux, macOS | `$XDG_CONFIG_HOME/playtest/config.toml`, or `~/.config/playtest/config.toml` when `XDG_CONFIG_HOME` is unset |
| Windows | `%APPDATA%\playtest\config.toml` |

A relative `XDG_CONFIG_HOME` is ignored. The file is optional.

## What belongs there

Only machine settings. Paths are absolute or start with `~/`.

```toml title="~/.config/playtest/config.toml"
# Folder with minecraft.jar and minecraft_server.jar.
game_files = "~/minecraft/b1.7.3"
# Where the Gradle plugin keeps the Playtest JARs it downloads.
cache = "~/.cache/playtest"
# JDK the Gradle plugin runs specs with.
game_jdk = "/usr/lib/jvm/java-21"
```

| Key | Default |
| --- | --- |
| `game_files` | `.local/oracles/b1.7.3` in the project |
| `cache` | `~/.gradle/caches/worldline-testkit` |
| `game_jdk` | the JDK that runs Gradle |

Any other key fails and names the file, for example `game belongs in playtest.toml`. The
[config file reference](../../../reference/playtest/config-reference.md#game_files) describes
each key.

To write `game_files` from Gradle:

```bash
./gradlew worldlineConfigure -PworldlineGameFiles="$HOME/minecraft/b1.7.3"
```

It refuses to replace a `game_files` that is already there.

## Which setting wins

Each setting takes the first value it finds, high to low:

1. A flag: a CLI option, a `worldline {}` block in `build.gradle.kts`, or a Gradle property such
   as `-Pworldline.clientJar=PATH`.
2. `playtest.toml` in the project.
3. The user config.
4. The built-in default.

So a project can still pin its own `game_files`, and one command can still override the project.
For the official JARs, `WORLDLINE_CLIENT_JAR` and `WORLDLINE_SERVER_JAR` count as flags, and
`WORLDLINE_ARTIFACT_ROOT` replaces the default with `<root>/b1.7.3/`.

## The old user config

`~/.worldline/config.toml` is still read for one release when the new file is absent. Playtest
takes `clientJar` and `serverJar` from its `[profiles.b173-local]` table, or the profile that the
old `worldline.toml` names, and prints:

```text
/home/you/.worldline/config.toml is read for one more release; set game_files in /home/you/.config/playtest/config.toml
```

Once the new file exists, the old one is ignored with a warning, and you can delete it.
