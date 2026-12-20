---
title: Continuous integration
description: GitHub Actions jobs, caching, changed-oracle planning, and local or cloud game lanes.
status: stable
since: 2.0
---

# Continuous integration

GitHub Actions verifies repository structure, compilation, module unit tests, Gradle plugin builds, changed-oracle plans, and commit hygiene on every push and pull request without game binaries or third-party mod files. Oracles that launch the game client or server run locally on the owner workstation or on an isolated cloud VM with sealed game inputs.

## Execution lanes

| Job or suite | Lane | Trigger | Inputs needed | Cost model |
| --- | --- | --- | --- | --- |
| `gate` (`java -Xmx1g gate/Gate.java`) | GitHub runner (`ubuntu-latest`) | `push`, `pull_request` | Repository tree, JDK 21, `tokei` | GitHub Linux runner minutes (free on public repositories) |
| `changed-plan` (`--changed BASE --plan`) | GitHub runner (`ubuntu-latest`) | `pull_request` | PR base SHA, repository tree, JDK 21 | GitHub Linux runner minutes |
| `gradle-plugin` (`gradle -p playtest/gradle-plugin test`) | GitHub runner (`ubuntu-latest`) | `push`, `pull_request` | Repository tree, JDK 21, Gradle 9.5.1 | GitHub Linux runner minutes |
| `attribution` | GitHub runner (`ubuntu-latest`) | `push`, `pull_request` | Git history, `vars.ATTRIBUTION_PATTERNS` | GitHub Linux runner minutes |
| Full static + runtime gate (`--runtime`) | Owner PC or cloud spot VM | Manual or pre-push | Sealed game JDK, `local/` game and mod binaries | Local hardware or cloud compute VM |
| Oracle qualification (`--changed`, `--qualify`, `--qualify-changed`) | Owner PC or cloud spot VM | Manual or scheduled run | Sealed game JDK, `local/` binaries, target oracle fixtures | Local hardware or cloud compute VM |

Never attach `local/` archives, Mojang JARs, third-party mod JARs, or `Acquire` downloads to GitHub-hosted workflows. Only `vars.ATTRIBUTION_PATTERNS` (a repository variable, not a secret) is read during the `attribution` job.

## GitHub workflow jobs

The workflow in [gate.yml](../../.github/workflows/gate.yml) pins every third-party action by full commit SHA and runs with `permissions: contents: read`.

1. **`gate` compiles the harness and runs all static checks and module unit suites.**
   Three caches eliminate repeated work across runs:
   - `~/.cargo/bin/tokei` keyed by `gate/quality/tokei-pins.properties` (downloads and verifies the pinned source tarball on a cache miss).
   - `.worldline/gate` keyed by the gate, oracle-harness, protocol, and census Java sources plus `gate/quality/jdk-pins.properties`.
   - `.worldline/control/cache` (via `WORLDLINE_CONTROL_DIR=${{ github.workspace }}/.worldline/control`) storing compiled module classes and `TestReceiptCache` evidence receipts, keyed on gate and module Java sources with a runner-OS restore prefix.

   After the gate, also when it fails, the job writes `java gate/RunHistory.java 1` to the job summary: the
   result and the step times of that run.

2. **`changed-plan` prints affected oracles on pull requests.**
   It restores `.worldline/gate` and runs `java -Xmx1g gate/Gate.java --changed "${{ github.event.pull_request.base.sha }}" --plan`, writing the oracle plan to both the job log and `$GITHUB_STEP_SUMMARY`. Unlike `Gate.java --changed BASE`, `--plan` skips static gate re-execution and runs no game processes.

3. **`gradle-plugin` builds and tests the TestKit Gradle plugin.**
   `setup-gradle` installs Gradle `9.5.1` on JDK `21.0.12+8.0.LTS` and runs `gradle -p playtest/gradle-plugin test --no-daemon`. Packaging tests that depend on a pre-built runner JAR skip cleanly when that local archive is absent.

4. **`attribution` enforces commit hygiene and mirror path limits.**
   It inspects only the commits introduced by the push or pull request for `Co-Authored-By:` trailers, `Generated with` markers, and any regex lines configured in `vars.ATTRIBUTION_PATTERNS`. It also verifies `git ls-files` contains no mirror-stripped report or configuration paths.

## Commit policy baseline resolution

Public mirrors rewrite branch tips without rewriting functional file contents, so pinning the commit-policy baseline by a single commit SHA breaks in public clones. In `gate/architecture/commit-policy.properties` (`schema=2`), `CommitPolicy` locates the baseline on `--first-parent HEAD` by exact `baseline.author_date` and `baseline.subject` instead of raw hash. If zero commits match (for example, in a shallow clone) or more than one commit matches, verification fails closed.

## Owner PC and cloud game lanes

Game-lane execution uses the local commands documented in [Gate CLI](gate.md), [Evidence and verification](evidence.md), and [Game JDK sealing](game-jdk.md):

1. Fast local verification after running the static gate:
   `java -Xmx1g gate/Gate.java --changed BASE`
2. Full static plus local runtime verification:
   `java -Xmx1g gate/Gate.java --runtime`
3. Cloud spot VM runs use the owner's private archive helper scripts (`Worldline-archive/cloud/vm-prepare.sh`, `vm-startup.sh`, `vm-run.sh`, and `wait-runs.sh`) outside this repository to stage sealed game assets onto ephemeral compute instances and collect qualification reports.

To prevent stale or unauthenticated cloud triggers, this repository contains zero cloud credentials or service-account keys. Adding automated cloud dispatch in the future requires Workload Identity Federation (WIF) scoped to a reviewer-gated GitHub environment (`pull_request_target` must never be used).
