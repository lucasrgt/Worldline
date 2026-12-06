---
title: Running in CI
description: Run Playtest on any CI server, with or without Gradle, cache the game files, collect the JUnit report and keep CI runs strict and small.
status: draft
since: 2.0
order: 1
---

# Running in CI

Run your tests on every push, on any CI server. The game runs without a window, so a plain Linux machine with JDK 21
is enough. On GitHub, follow [GitHub Actions](../workflow/github-actions.md) instead: it adds the step summary and
annotations on the source line.

## What every CI job needs

| Step | Why |
| --- | --- |
| JDK 21 | Playtest runs on it, and downloads the Java 8 runtime the game needs |
| Restore `~/.cache/playtest` | The game files Playtest downloads on the first run; later runs skip the download |
| `./gradlew playtest` | Runs your tests; CI mode turns on by itself when `CI=true` |
| Keep `build/playtest/` | `junit.xml` for the CI server, and each failed test's files |

## Run it with Gradle

```yaml title=".gitlab-ci.yml"
playtest:
  image: eclipse-temurin:21-jdk
  variables:
    XDG_CACHE_HOME: "$CI_PROJECT_DIR/.cache"
  cache:
    key:
      files: [build.gradle.kts]
    paths: [.cache/playtest]
  script:
    - ./gradlew playtest
  artifacts:
    when: always
    paths: [build/playtest/]
    reports:
      junit: build/playtest/junit.xml
```

The cache key changes with your build file, which pins the Playtest version. Most CI servers cache only inside the
project folder, so `XDG_CACHE_HOME` moves the game files there.

Never commit the game files or upload them as a public artifact: they are Mojang's. The cache stays private to your
project.

## Run it without Gradle

A mod without a Gradle build runs the `playtest` command line from the
[releases page](https://github.com/lazuria-org/worldline/releases). Pin the version in the job:

```sh title="ci/playtest.sh"
#!/bin/sh
set -eu
version=2.0.0
curl -fsSL -o playtest.zip \
  "https://github.com/lazuria-org/worldline/releases/download/playtest-v$version/playtest-$version.zip"
unzip -q -o playtest.zip -d .playtest
.playtest/bin/playtest test build/libs/my-mod.jar --reporter=default,junit
```

`playtest test` takes the same options as `./gradlew playtest` and writes the same `build/playtest/` folder. Its exit
code is the number of required tests that failed; see [exit codes](../../../reference/playtest/api-reference/cli.md#exit-codes).

Pin the version. A new Playtest release can change a default, and your CI should change only when you decide.

## Keep CI runs strict

Playtest turns on CI mode when the `CI` environment variable is `true`, which every major CI server sets:

| In CI mode | Why |
| --- | --- |
| A test left marked `only()` fails the run | Otherwise the run passes while skipping every other test |
| Snapshots are never written | A missing snapshot fails instead of being created |
| Output has no colours | Logs stay readable as plain text |

If your CI server doesn't set `CI`, pass `--ci`. To see CI mode on your machine, run `CI=true ./gradlew playtest`.

## Keep CI runs small

| Option | Use it when |
| --- | --- |
| `--bail=1` | You want the first failure fast, not the whole list |
| `--reporter=agent` | Logs read by scripts or an AI assistant; only failures, as `key=value` lines |
| `--reporter=dot` | Hundreds of tests would flood the log |
| `--no-unicode` | The CI log viewer breaks on symbols |
| `--repeat=2` | A scheduled job that hunts for [determinism](../workflow/determinism.md) breaks |

Every option is in the [CLI reference](../../../reference/playtest/api-reference/cli.md#options).

## Next

- [GitHub Actions](../workflow/github-actions.md)
- [Reading results](../reports/reading-results.md)
