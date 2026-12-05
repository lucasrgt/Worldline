---
title: Testing a mod with Playtest
description: Where to start with Playtest, the test kit that runs your cases on the official game and reports the first divergence.
status: stable
since: 2.0
---

# Testing a mod with Playtest

Playtest runs your tests on a controlled Minecraft Beta 1.7.3 and reports the first tick, block,
packet or frame that differs from what you expect. The guides are in their own section:

- [What Playtest is](playtest/overview/what-is-playtest.md) and its [runtimes](playtest/overview/runtimes.md).
- [Your first spec](playtest/getting-started/first-spec.md), [running it on the game](playtest/getting-started/first-game-run.md) and
  [your first scenario](playtest/getting-started/first-scenario.md).
- [Mods in Java specs](playtest/testing-your-mod/java-specs.md) and
  [mods on their real loader](playtest/testing-your-mod/loader-variants.md).
- [Testing a modpack](playtest/testing-a-modpack/modpacks.md).
- [Reading results](playtest/reports/reading-results.md) and
  [running in CI](playtest/ci/running-in-ci.md).

The reference starts at the [Playtest API](../reference/testkit.md) index. For the Doctor and the
loader setup, see [using Worldline for your mod](use-it-for-your-mod.md).

The mod itself is never committed. Keep its archive under `local/`; its hash goes into the
variant PIN when a run becomes evidence.
