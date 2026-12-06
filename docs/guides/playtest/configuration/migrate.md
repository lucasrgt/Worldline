---
title: Move to playtest.toml
description: Turn worldline-test.properties and worldline.toml into one playtest.toml with one command, and what changes when you do.
status: stable
since: 2.0
order: 3
---

# Move to playtest.toml

Replace `worldline-test.properties` and `worldline.toml` with one `playtest.toml`. The old files
keep working for one release, with a warning on every run.

## Run migrate

From the folder that holds the old files:

```bash
worldline migrate
```

```text
WORLDLINE_MIGRATE=PASS
wrote=/home/you/my-mod/tests/worldline/playtest.toml
old files kept; delete them after checking playtest.toml
```

`--root=DIR` migrates another folder. The rename map lists this command as `playtest migrate`; it
is `worldline migrate` until the CLI is renamed.

## What it changes

- It writes `playtest.toml` with every setting of the old files, and nothing else. A run with the
  new file passes the same options as a run with the old ones.
- It keeps `worldline-test.properties` and `worldline.toml`. Delete them once you have checked the
  new file; from then on, `playtest.toml` is read alone.
- It refuses when `playtest.toml` already exists, and writes nothing if the new file would read
  back differently.

Old keys become these keys:

| Old key | `playtest.toml` key |
| --- | --- |
| `source` | `specs` |
| `spec` | `spec_class` |
| `classpath` (one string) | `classpath` (an array) |
| `mod` | `mods` |
| `world`, `snapshots` | `world`, `snapshots` |
| `provider` | `runtime.provider` |
| `runtime.lock`, `overlay` | `runtime.lock`, `runtime.overlay` |
| `reporter` (comma list) | `report.reporters` (an array) |
| `artifacts` | `report.artifacts` |
| `runtime` (worldline.toml) | `game` |
| `noRuntime` (worldline.toml) | `runtime.enabled`, inverted |
| `loader` (worldline.toml) | dropped; it was descriptive, and `loader = "auto"` now detects the host |
| `format` | dropped; it was always `1` |

`worldline-test.properties` used CLI defaults that differ from the `playtest.toml` defaults, so
`migrate` writes them out when your file left them unset: `snapshots = "__snapshots__"`,
`report.artifacts = ".worldline/test-results"`, `runtime.lock = ".worldline/official-runtime.lock"`,
`report.reporters = ["default"]` and the two report files under `.worldline/reports/`. Delete
those lines to take the new defaults.

## When migrate refuses

### worldline.toml names profile NAME, and playtest.toml has no profiles

`playtest.toml` has no profiles. Set `game_files` in the [user config](user-config.md) to the
folder of that profile's JARs, remove `profile` from `worldline.toml`, and run `worldline migrate`
again.

### playtest.toml already exists

The project is already migrated. Compare the files by hand, then delete the old ones.

## When both files exist

`playtest.toml` wins, and every run warns:

```text
warning: playtest.toml wins; worldline-test.properties and worldline.toml in /home/you/my-mod are ignored and can be deleted
```

## A worldline-tests folder

When the folder also has the older `worldline-tests/` layout, `worldline migrate` first moves it
to `tests/worldline/`, which then gets a new `playtest.toml`. See the
[CLI reference](../../../reference/playtest/api-reference/cli.md#worldline-migrate).
