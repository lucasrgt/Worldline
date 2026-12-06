---
title: GitHub Actions
description: Run Playtest on every push and pull request with one workflow file, cache the game files, upload reports and screenshots when a test fails, and read failures in the step summary and on the source line.
status: draft
since: 2.0
order: 0
---

# GitHub Actions

Run your Playtest tests on every push and pull request, and read a failure on the pull request itself, next to the
line that failed. The game runs without a window, so GitHub's standard Linux runner is enough.

## Add the workflow

```yaml title=".github/workflows/playtest.yml"
name: playtest
on: [push, pull_request]

jobs:
  playtest:
    runs-on: ubuntu-latest
    timeout-minutes: 30
    steps:
      - uses: actions/checkout@v4

      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '21'

      - uses: gradle/actions/setup-gradle@v4

      - name: Cache game files
        uses: actions/cache@v4
        with:
          path: ~/.cache/playtest
          key: playtest-${{ runner.os }}-${{ hashFiles('gradle/libs.versions.toml', 'build.gradle.kts') }}

      - name: Playtest
        run: ./gradlew playtest

      - name: Upload the report
        if: failure()
        uses: actions/upload-artifact@v4
        with:
          name: playtest-report
          path: build/playtest/
          retention-days: 14
```

Commit it, push, and open the **Actions** tab: the `playtest` job runs your tests and passes or fails with them.

## Cache the game files

On its first run, Playtest downloads the official Beta 1.7.3 client and server from Mojang and the Java 8 runtime the
game needs, then checks each by hash. The cache step keeps them in `~/.cache/playtest` between runs, so later runs
skip the download.

The cache key changes with your build files, which pin the Playtest version, and a new Playtest version can pin new
files. The cache stays private to your repository. Never commit the game files or upload them as an artifact: they
are Mojang's.

## Upload reports and screenshots on failure

The upload step runs only when the job failed, and keeps `build/playtest/`:

```text
build/playtest/
  report.html                          # every test, with its output
  junit.xml                            # for tools that read JUnit
  artifacts/<test id>/failure.txt      # the failure as printed
  artifacts/<test id>/failure.wltrace  # what the game did, tick by tick
  artifacts/<test id>/failure.png      # from ctx.screenshot("failure")
```

Screenshots are there only when a test or a hook takes them. To get one for every failure, add an `onTestFailed`
hook; see [save evidence when a test fails](../learn/setup-and-teardown.md#save-evidence-when-a-test-fails).

## Read failures in the step summary

When Playtest runs inside GitHub Actions, it writes a summary to the job's page, under the run's title:

```text
Playtest  1 failed | 41 passed | 1 optional failed

| Test                                        | Result   | Where              |
| ------------------------------------------- | -------- | ------------------ |
| PumpSpec > the pump line fills the tank     | failed   | PumpSpec.java:14   |
| PumpSpec > the pump pushes into pipes       | optional | PumpSpec.java:21   |

Seed 173. Download playtest-report for the trace and screenshots.
```

## See errors on the source line

For each failure, Playtest also prints a workflow command that GitHub turns into an annotation:

```text
::error file=src/playtest/java/example/PumpSpec.java,line=14,title=PumpSpec > the pump line fills the tank::values are not equal%0A- Expected  examplemod:tank [meta 15]%0A+ Received  examplemod:tank [meta 9]
```

On a pull request, the **Files changed** tab shows the expected and received values under line 14 of `PumpSpec.java`.
Optional failures appear as warnings, with `::warning`.

## Keep CI runs strict

Playtest turns on CI mode when the `CI` environment variable is `true`, which GitHub sets on every runner:

| In CI mode | Why |
| --- | --- |
| A test left marked `only()` fails the run | Otherwise the run would pass while skipping every other test |
| Snapshots are never written | A missing snapshot fails instead of being created |
| Output has no colours | Logs stay readable as plain text |

To try CI mode on your machine, run `CI=true ./gradlew playtest`. For a setup without Gradle, or one built from a
Worldline checkout, see [running in CI](../ci/running-in-ci.md).

## Next

- [Determinism](determinism.md)
- [Required and optional tests](../authoring/required-and-optional.md)
