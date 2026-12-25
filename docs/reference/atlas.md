---
title: Knowledge Atlas
description: How to search what Worldline proves about the game, and what is still open, with worldline atlas.
status: stable
since: 2.0
---

# Knowledge Atlas

The Atlas answers three questions from the files in this repository: which situations of the game have a
proof, what a case tests, and what is still open. It builds its records each time it runs, so it cannot fall
behind the evidence. It does not start Minecraft and needs no JAR.

It is not the [Sensitivity Atlas](sensitivity-atlas.md), which plants defects to see whether the evidence
notices them.

## Ask it something

Run the commands from the repository root:

```sh
worldline atlas proofs                 # totals: cases, branches of the game, Playtest capabilities
worldline atlas index "piston"         # the best matches for a word, with their status and tags
worldline atlas index proof-saves      # the records with one tag
worldline atlas show atlas.case.b1.7.3.vanilla.server-simulation.arrow-explosion
worldline atlas gaps                   # what has no proof yet
worldline atlas context "wolf" --format=json --budget=20   # a short bundle for an AI agent
```

`worldline atlas` without arguments lists the other commands.

## What a record is

| Record | One for each | Read from |
| --- | --- | --- |
| `atlas.case.<game>.<variant>.<domain>.<name>` | Frozen case, in both game versions and every loader variant | `evidence/manifest.properties` and the files it names; `evidence/b1.7.3/vanilla/rendering/` |
| `atlas.experiment.<name>` | Beta 1.7.3 protocol scenario | `evidence/b1.7.3/vanilla/protocol/smokes/` |
| `atlas.code.<game>.<side>.<class>` | Class of the game | The coverage tables, `census/unreachable/` |
| `atlas.capability.<name>` | Playtest capability | `playtest/parity.tsv` |
| `atlas.claim.<subject>.<question>` | Block or entity question of the functional census | `census/functional/` |
| `atlas.scenario.<behavior>` | Named vanilla behavior that a mod test can compare with | The behavior catalog |

The other kinds (`role`, `boundary`, `field`, `invariant`, `hypothesis` and so on) describe the semantic catalog
and the controls of the runtime.

A new evidence domain that the Atlas cannot read makes the gate fail. So no case stays out of it in silence.

## What a status means

- **A case is `VERIFIED`** when it has a frozen hash. The record keeps the hash and the file it is in.
- **A loader case** links to the vanilla case. When the loader changes the result, the record gives the first tick
  that differs and the reason, both from the entry's `PIN`.
- **A class** counts its branches: tested, proved unreachable, listed with a reason, and open. `STRONG` means that
  no branch is listed or open, `PARTIAL` that some are, and `UNKNOWN` that no case reaches it.
- **A capability** is `STRONG` when Playtest has it, `PARTIAL` when part of it works, and `UNKNOWN` when it is only
  planned.

The two versions are counted in different ways. Beta 1.7.3 has a
[checked account](unreachable-code.md#branch-account-tested-dead-or-listed-beta-173) of its branches, so a branch
that is neither unreachable nor listed there is tested. Minecraft 1.2.5 has no such account yet: its rows count
only what the simulation cases reach, and everything else is open, even a branch that a save, render or network
case may run.

The subsystem of a case or class (`redstone`, `mob-ai`, `saves`) comes from its name. It helps you find a
record; read the record to see what the case tests.

The real-mod scripts in `evidence/1.2.5/mod-scripts/` have no frozen result, so the Atlas has no record for them.

## Add to it

You do not edit the Atlas. Freeze a case, add a row to a census table or change `playtest/parity.tsv`, and the
next run has it. The readers are in `platform/atlas/`.
