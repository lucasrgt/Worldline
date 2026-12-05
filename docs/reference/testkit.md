---
title: Playtest API
description: Index of the Playtest reference, which replaces the single TestKit 2.0 page that used to live here.
status: stable
since: 2.0
---

# Playtest API

This page was the single TestKit 2.0 reference. Playtest is the same kit; its reference is now
split by area:

- [Java spec API](playtest/api-reference/java-api.md): `WorldlineSpec`, the collection DSL,
  `TestContext`, assertions, selectors, the UI tree and runtime providers.
- [Playtest CLI](playtest/api-reference/cli.md): `worldline test`, `worldline testkit`,
  `worldline init`, the project `doctor` and `migrate`, with every flag and exit code.
- [File formats](playtest/api-reference/file-formats.md): `worldline-scenario 2`, compiled
  targets, `probe-trace 1`, `worldline-diff 2`, project configuration, snapshots, artifacts and
  reports.
- [Scenario API](playtest/api-reference/scenario-api.md): `Scenarios`, `ScenarioFormat`,
  `ScenarioCompiler`, `DomainScenarioRunner` and the model classes.
- [Gradle plugin](playtest/api-reference/gradle-plugin.md): tasks, extension and discovery.
- [Error codes](playtest/api-reference/error-codes.md).

The guides start at [what Playtest is](../guides/playtest/overview/what-is-playtest.md).
