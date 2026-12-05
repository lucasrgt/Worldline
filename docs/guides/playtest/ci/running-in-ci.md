---
title: Running in CI
description: Run Playtest headlessly on every push, keep the official JARs and the client build out of Git with a cache, publish JUnit results, and keep the Worldline gate green.
status: stable
since: 2.0
order: 1
---

# Running in CI

Playtest never opens a window, so it runs on any CI machine with JDK 21. This page turns the
[first spec](../getting-started/first-spec.md) into a script, runs it in a workflow, and caches
the inputs that must not enter Git.

## 1. Put the run in a script

A script runs the same way on your machine and in CI:

```sh title="tests/ci/playtest.sh"
#!/bin/sh
# Runs the host-only Playtest specs headlessly. WORLDLINE points at a Worldline checkout.
set -eu
: "${WORLDLINE:?set WORLDLINE to the Worldline checkout}"
unset DISPLAY WAYLAND_DISPLAY XAUTHORITY
DIST="$WORLDLINE/.worldline/dist/testkit"
if [ ! -f "$DIST/worldline-test-runner-0.3.1.jar" ]; then
  (cd "$WORLDLINE" && java -Xmx1g tools/harness/Gate.java && java -Xmx1g testkit/packaging/TestKitPackage.java)
fi
cd "$(dirname "$0")/.."
rm -rf build/spec-classes
javac -Xlint:-options --release 8 -classpath "$DIST/worldline-test-api-0.3.1.jar" \
  -d build/spec-classes src/test/java/example/FirstSpec.java
java -Xmx1g -jar "$DIST/worldline-test-runner-0.3.1.jar" test run build/spec-classes \
  --no-runtime --ci --no-unicode --reporter=default,junit \
  --junit=build/test-results/playtest.xml --artifacts=build/playtest-artifacts
```

`--ci` fails the run when a test is left marked `.only()`. `--no-unicode` keeps CI logs plain.

## 2. Run it locally

```bash
WORLDLINE=/path/to/Worldline tests/ci/playtest.sh
```

```text
 WORLDLINE TEST  v0.3.1  1 files | 5 selected

 PASS selectors > glass is block 20 4ms
 PASS selectors > the diamond sword is read only
 PASS doubles 1
 PASS doubles 2
 PASS doubles 3

 Tests  0 failed | 5 passed | 0 flaky | 0 skipped | 0 todo
 Duration  92ms
```

The JUnit file is at `tests/build/test-results/playtest.xml`.

## 3. Call it from a workflow

```yaml title=".github/workflows/playtest.yml"
name: playtest
on: [push, pull_request]

jobs:
  playtest:
    runs-on: ubuntu-latest
    timeout-minutes: 60
    steps:
      - uses: actions/checkout@v4
      - uses: actions/checkout@v4
        with:
          repository: lucasrgt/Worldline
          ref: <pinned commit>
          path: worldline
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '21'
      - name: Install tokei
        run: |
          version="$(awk -F= '/^version=/{print $2}' worldline/quality/tokei-pins.properties)"
          cargo install --locked --git https://github.com/XAMPPRocky/tokei --tag "v$version" tokei
      - name: Playtest
        run: WORLDLINE="$GITHUB_WORKSPACE/worldline" tests/ci/playtest.sh
      - if: always()
        uses: actions/upload-artifact@v4
        with:
          name: playtest-results
          path: |
            tests/build/test-results
            tests/build/playtest-artifacts
```

Pin Worldline to a commit. A new Worldline commit can change a default, and your run should only
change when you decide.

## 4. Cache the local inputs

Specs that run on the game need inputs that are never committed: the official JARs, the RetroMCP
workspace, and the controlled client that the `controlled-client-tick` smoke builds. Restore them
from a private cache or artifact, keyed by the hashes Worldline pins:

```yaml title=".github/workflows/playtest.yml (cache step)"
      - uses: actions/cache@v4
        with:
          path: |
            worldline/local
            worldline/.worldline/smokes/controlled-client-tick
          key: worldline-local-${{ hashFiles('worldline/artifacts/*.properties', 'worldline/smokes/controlled-client-tick/smoke.properties') }}
```

Fill the cache once from a machine that has the JARs. Never upload the JARs to a public
artifact: the cache stays private to your repository.

## 5. Keep runs headless and small

| Setting | Why |
| --- | --- |
| `unset DISPLAY WAYLAND_DISPLAY XAUTHORITY` | Recorders refuse to touch a display; the scenario runner removes them from every child |
| `-Xmx1g` on every JVM | Recorders and the scenario runner start game JVMs with `-Xmx1g`; give the runner the same |
| `WORLDLINE_SLOTS=1` | One game JVM at a time on a small runner |
| `--timeout=SECONDS` on `worldline testkit run` | Bounds each recorder and candidate process (default 900) |
| `--bail=1` on `worldline test run` | Stops after the first failure |

## The Worldline gate

If you change Worldline itself (a new probe, a new recorder option), run its gate before you
push. It never starts the game:

```bash
java -Xmx1g tools/harness/Gate.java
```

The gate checks, among much else, that every smoke descriptor names the Playtest contract it
exercises and that the packaged Playtest artifacts match `testkit/release/testkit-artifacts.lock`.
See the [Gate CLI](../../../reference/gate.md).
