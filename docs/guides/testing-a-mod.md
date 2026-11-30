---
title: Testing a mod with TestKit
description: Write one scenario and run it against the official game and against Lazuli.
status: draft
since: 2.0
---

# Testing a mod with TestKit

TestKit is the scenario API over the oracle. A scenario describes a fixture, actions and
observations once; a provider runs it against the official JAR (with the mod on its real loader)
or against Lazuli through its bridge, and TestKit compares the observations.

- Examples: `testkit/examples/`, with a ready `worldline-test.properties`.
- Gradle: the plugin in `testkit/gradle-plugin/` acquires the oracle, verifies its hashes and runs
  the specs.
- Providers: `b173-client`, `b173-server`, `modloader-b1.7.3`, `forge-b1.7.3` and `stationapi`.
  The ModLoader and Forge clients are prepared with
  `java tools/loaders/LegacyProfilerQualificationLauncher.java --prepare-testkit-all ...`; see
  `adapters/modloader-forge/README.md`.
- Release: `testkit/release/testkit.properties` names the version, and
  `testkit/release/testkit-artifacts.lock` locks every packaged entry. Refresh the lock with
  `java testkit/packaging/TestKitReleaseCheck.java --write-lock` after a reviewed change.

The mod itself is never committed. Point the provider at your local mod JAR; its hash goes into the
variant PIN when the run becomes evidence.
