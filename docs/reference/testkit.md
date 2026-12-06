---
title: Playtest API
description: Index of the Playtest reference, which replaces the single TestKit 2.0 page that used to live here.
status: stable
since: 2.0
---

# Playtest API

This page was the single TestKit 2.0 reference. Playtest is the same kit; its reference is now
split by area:

- [Java spec API](playtest/api-reference/java-api.md): `PlaytestSpec`, the collection DSL,
  `TestContext`, assertions and selectors.
- [UI, providers and the runner](playtest/api-reference/ui-and-runtime-api.md): the UI tree,
  waits, runtime providers and `TestRunner`.
- [Playtest CLI](playtest/api-reference/cli.md): `worldline test`, `worldline playtest`,
  `worldline init`, the project `doctor` and `migrate`, with every flag and exit code.
- [Scenario and trace formats](playtest/api-reference/file-formats.md): `worldline-scenario 2`,
  compiled targets, `probe-trace 1` and `worldline-diff 2`.
- [Config file reference](playtest/config-reference.md): every key of `playtest.toml` and the
  user config.
- [Project files](playtest/api-reference/project-files.md): snapshots, artifacts and reports.
- [Scenario API](playtest/api-reference/scenario-api.md): `Scenarios`, `ScenarioFormat`,
  `ScenarioCompiler`, `DomainScenarioRunner` and the model classes.
- [Gradle plugin](playtest/api-reference/gradle-plugin.md): tasks, extension and discovery.
- [Error codes](playtest/api-reference/error-codes.md).

The guides start at [what Playtest is](../guides/playtest/overview/what-is-playtest.md).
