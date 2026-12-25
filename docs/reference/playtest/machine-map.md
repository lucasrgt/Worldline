---
title: Machine map
description: Every key of a Playtest machine map, the TOML file that names a mod machine's item slots, tanks, gas tanks and energy ports.
status: draft
since: 2.0
order: 2
---

# Machine map

Look up a key of a machine map. For how to use one in a test, see
[machines: slots, tanks and energy](../../guides/playtest/learn/machines.md).

## Keys

| Key | Type | Required | Use |
| --- | --- | --- | --- |
| `block` | string or array of strings | yes | The block the map describes, `modid:name` |
| `slots.<role>` | integer or array of integers | no | Item slot numbers for a role |
| `tanks.<name>` | integer | no | Fluid tank index, as the mod's liquids API numbers it |
| `gases.<name>` | integer | no | Gas tank index, as the mod's API numbers it |
| `energy.port` | integer | no | Energy port index, as the mod's energy API numbers it; 0 when absent |

A key written as `table.key` lives under a `[table]` header: `slots.input` is `input` under `[slots]`.

## Files

- One file per machine in `src/playtest/machines/`, named `<mod>-<machine>.toml`, for example
  `examplemod-macerator.toml`.
- An [extension](../../guides/playtest/authoring/extensions.md) ships its maps in `playtest/machines/` in its
  resources. A project map for the same block replaces the extension's.
- Two maps for the same `block` in one place fail with both file names. The maps of all extensions are one place.

A broken line stops the first test that names a port, with the file and the line:
`machine map examplemod-macerator.toml:5: slot 1 is output and battery`.

## `block`

The block id. A map for a block that doesn't exist in the run fails with
`machine map examplemod-macerator.toml: unknown block examplemod:macerator`.

```toml title="src/playtest/machines/examplemod-macerator.toml"
block = "examplemod:macerator"
```

Give a list when a machine is two blocks, such as one that is lit and one that is not:

```toml
block = ["b1.7.3:furnace", "b1.7.3:lit_furnace"]
```

## `[slots]`

Each key is a role, used in tests as `slot("role")`. An integer is one slot; an array is a group of slots, used as
`slot("role", index)` with an index from 0. Role names match `[a-z][a-z0-9_]*`. A slot number used by two roles fails.

```toml
[slots]
input = 0
output = 1
battery = 2
upgrade = [3, 4, 5]
```

## `[tanks]`

Each key names a fluid tank, used as `handle.tank("name")`. The value is the tank's index in the mod's liquids API.
Reading a tank needs an adapter for that API.

```toml
[tanks]
water = 0
steam = 1
```

## `[gases]`

The same as `[tanks]`, for gas tanks, used as `handle.gas("name")`.

```toml
[gases]
hydrogen = 0
```

## `[energy]`

`port` is the energy port's index in the mod's energy API, used as `handle.energy()`. Reading it needs an adapter
for that API. A machine with one port needs no `[energy]` table; with one, a failed tank assertion shows the energy too.

```toml
[energy]
port = 0
```
