---
title: Playtest reference
description: Every Playtest reference page, grouped by what you are looking up.
status: draft
since: 2.0
---

# Playtest reference

Find the reference page for the thing you're looking up. To learn Playtest step by step, start at
[install Playtest](../guides/playtest/getting-started/install.md) instead.

## Writing tests

| Page | Look up |
| --- | --- |
| [Java spec API](playtest/api-reference/java-api.md) | Spec classes, the test DSL, `ctx`, matchers and selectors, and their 2.0 names |
| [UI, providers and the runner](playtest/api-reference/ui-and-runtime-api.md) | The UI tree, its locators and matchers, runtime providers, running specs from Java |
| [Scenario and trace formats](playtest/api-reference/file-formats.md) | Every line of a `.scenario` file |
| [Scenario API](playtest/api-reference/scenario-api.md) | Generating and running scenarios from your own Java tools |
| [Machine map](playtest/machine-map.md) | The file that names a mod machine's slots, tanks and energy |
| [Server matrix](playtest/server-matrix.md) | Every server command and `server.properties` key, and its Playtest call |
| [Frozen situations](playtest/frozen-situations.md) | The 1,239 situations with a frozen result, and `playtest check` |
| [Vanilla behaviours](playtest/vanilla-behaviours/index.md) | The behaviours `toMatchVanilla` replays, by family |

## Running tests

| Page | Look up |
| --- | --- |
| [Playtest CLI](playtest/api-reference/cli.md) | Every task and command, run options and exit codes |
| [Gradle plugin](playtest/api-reference/gradle-plugin.md) | Plugin tasks, the `playtest {}` block and how it finds your mod |
| [Config file reference](playtest/config-reference.md) | Every key of `playtest.toml` and the user config |
| [Project files](playtest/api-reference/project-files.md) | Snapshots, failure files and the JSON, JUnit and HTML reports |
| [Error codes](playtest/api-reference/error-codes.md) | Every coded error and what raises it |

Uncoded messages, with their fixes, are in [common errors](../guides/playtest/troubleshooting/common-errors.md).
