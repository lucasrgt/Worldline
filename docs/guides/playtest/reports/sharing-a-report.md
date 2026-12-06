---
title: Sharing a report
description: Send a run's offline report to someone who doesn't use Playtest, and attach the right files to a bug for your mod, another mod or a pack.
status: draft
since: 2.0
order: 2
---

# Sharing a report

Send a failed run to someone who doesn't have Playtest, such as another mod's author, and give them enough to
replay the failure.

## 1. Run with the report on

Every run writes its report to `build/playtest/`. Run the tests that show the problem:

```bash
./gradlew playtest --name="drops a ruby"
```

```text
build/playtest/
  report.html                 # every test, its output and its failure files
  report.json                 # with --reporter=json
  junit.xml                   # with --reporter=junit
  artifacts/<test id>/        # the failure files of each failed test
```

## 2. Open the report

Open `build/playtest/report.html` in a browser. It works offline: no server, no Playtest install. For each failed
test it shows the `FAIL` block, the steps, the screen that was open, and what the game did on each tick up to the
failure.

## 3. Send it

Zip the whole `build/playtest/` folder, so the page keeps its failure files:

```bash
cd build && zip -r playtest-report.zip playtest/
```

Add the seed and the command line you ran. With both, the reader replays the failure on their own machine:

```bash
./gradlew playtest --name="drops a ruby" --seed=173
```

## 4. Attach the right files to a bug

| Bug in | Attach |
| --- | --- |
| Your mod | The spec source, `failure.txt`, `failure.trace`, `failure.scenario`, `failure.modrun`, the seed and the command line |
| Another mod, found in your pack | The same, plus your `playtest.toml` and the list of mods; [run with some of the mods](../modpacks/maintain-a-modpack.md#run-with-some-of-the-mods) first to show which two disagree |
| A screen | The above, plus `failure.gui.txt` and any screenshot the test took |
| Anything | The zipped `build/playtest/` folder |

`failure.modrun` names the mod archive by its hash, so the author can tell whether you ran the same build.

## Don't attach

Never attach the official game JARs, mod archives you don't own, or decompiled sources. The report and the failure
files hold none of them: they hold names, positions, item counts and hashes.

## Next

- [Running Playtest in CI](../ci/running-in-ci.md)
