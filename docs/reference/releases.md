---
title: Release packaging and distribution
description: Engine and Playtest artifacts, release locks, the release procedure, Central dry-run validation, the CLI zip, and changelog tooling.
status: draft
since: 2.0
---

# Release packaging and distribution

Worldline separates engine verification artifacts from Mojang game binaries and third-party mods. No
game classes, game assets, or third-party mod binaries are redistributed in any Maven coordinate or
archive.

Two products are packaged, each with its own version: the engine artifacts (`version` in
`playtest/release/worldline.properties`) and Playtest (`version` in
`playtest/release/playtest.properties`). The steps of a release are listed in order under
[Release procedure](#release-procedure). Run the commands in the code blocks from the repository
root on JDK 21.

## Engine Maven artifacts (`publish/` and `gate/EnginePackage.java`)

All coordinates publish under group `org.lazuria` at the version declared in
`playtest/release/worldline.properties` (`1.463.0` on this branch). The Gradle dependency graph
under `publish/` is checked against `gate/architecture/layers.properties` by
`gate/PublishGraphCheck.java`, whose `ARTIFACT_MODULES` map assigns each module to one artifact.

| Artifact | Contents | Target release | Dependencies |
| --- | --- | --- | --- |
| `worldline-api` | `platform/engine-api`, `platform/extensions` | Java 8 | — |
| `worldline-engine` | `platform/` modules `optimization`, `invariants`, `symbolgraph`, `semantics`, `trace`, `kernel`, `reproduction`, `mods`, `analysis`, `modtest`, `minimization`, `atlas`, `fuzz`, `profiling` and `coverage` | Java 8 | `worldline-api` |
| `worldline-spec` | `playtest/model`, `playtest/api`, `playtest/await` | Java 8 | `worldline-api` |
| `worldline-runner` | `playtest/runner` | Java 21 | `worldline-api`, `worldline-engine`, `worldline-spec` |
| `worldline-cli` | `platform/cli`, `platform/projectconfig` | Java 21 | `worldline-api`, `worldline-engine`, `worldline-spec`, `worldline-runner` |
| `worldline-provider-b173-server-lifecycle` | `games/b1.7.3/adapters/server` (`main` + `testkit`) | Java 8 | `worldline-api`, `worldline-spec` |

Three runtime providers compile against user-supplied game or mod binaries and ship only as source
archives (`-sources.jar` and `-sources.zip`):

- `worldline-provider-b173-client` (`games/b1.7.3/adapters/client`)
- `worldline-provider-stationapi` (`loaders/stationapi/adapter`)
- `worldline-provider-modloader-forge` (`loaders/modloader-forge/adapter`)

This command builds the archives into `.worldline/dist/engine/` and compares them with
`release/engine-artifacts.lock`:

```text
java -Xmx1g gate/Gate.java package-engine
```

- Each artifact in the table gets `<artifact>-<version>.jar`, `-sources.jar` and `-javadoc.jar`.
  Each source-only provider gets `-sources.jar` and `-sources.zip`.
- Entries are written in sorted order with one fixed timestamp (`gate/EnginePackageWriter.java`).
- The `-javadoc.jar` holds a generated index of packages and class names. The `javadoc` tool does
  not run.
- `gate/Gate.java` passes the arguments after `package-engine` to `gate/EnginePackage.java` and adds
  `--compile`. `--output DIR` sets another output directory. `--write-lock` writes the lock instead
  of comparing; see [relock](#when-a-product-class-changes-relock).
- `--compile` compiles the modules only when a module has no `.complete` marker under
  `.worldline/build/classes/`. It builds the portable adapters only when the server adapter class
  directories are missing. Classes that are already there are packaged as they are.

Every engine jar embeds `META-INF/LICENSE` and `META-INF/THIRD_PARTY_NOTICES.md`, and every engine
`.zip` embeds `LICENSE` and `THIRD_PARTY_NOTICES.md`.

## Playtest distribution (`playtest/packaging/PlaytestPackage.java`)

`PlaytestPackage` builds the Playtest distribution from the compiled classes under
`.worldline/build/`:

```text
java playtest/packaging/PlaytestPackage.java
```

It writes to `.worldline/dist/playtest/`:

- `worldline-test-api-<version>.jar`, `worldline-test-runner-<version>.jar` and
  `worldline-test-provider-b173-server-lifecycle-<version>.jar`;
- `maven/`, a Maven repository layout under `org/lazuria/` with a copy of each jar and a generated
  `.pom`;
- `checksums.properties`, with `format=1` and the SHA-256 of each jar;
- the launchers `worldline-test` and `playtest`, each also as `.cmd` and `.ps1`.

`<version>` is the constant `VERSION` in `PlaytestPackage.java`. The tool does not read
`playtest/release/playtest.properties`. It takes one optional argument, an output directory that
must stay under `.worldline/`. It does not compile the modules: without them it stops with
`missing compiled module <name>; run Gate first`. It does not empty the output directory.

## Gradle local publishing and dry-run Central staging

`settings.gradle.kts` includes one Gradle project per artifact, and each
`publish/<artifact>/build.gradle.kts` applies `publish/conventions.gradle.kts`. The conventions
disable the `compileJava`, `processResources`, `classes`, `jar` and `test` tasks of the
`java-library` projects, and each publication takes its files from `.worldline/dist/engine/`. The
publications depend on the root task `packageEngine`, which runs
`java -Xmx1g gate/Gate.java package-engine`.

To install into Maven Local with the Gradle 9.5.1 that
`loaders/probes/stationapi/BuildStationApiProbe.java` installs under `local/toolchains/`:

```text
local/toolchains/gradle-9.5.1/gradle-9.5.1/bin/gradle --no-daemon publishToMavenLocal
```

The repository root has no Gradle wrapper.

`publish/conventions.gradle.kts` also declares a Maven repository named `centralStaging` in every
project. Its directory is the Gradle property `worldline.stagingRepo`, else the system property of
the same name, else `central-m2` in the root project's build directory.

`release/central/CentralBundleTool.java` stages and checks a Maven Central Portal bundle offline,
without contacting any remote host:

```text
java -Xmx1g release/central/CentralBundleTool.java stage --repo REPO --bundle BUNDLE.zip --gnupg GNUPGHOME
java -Xmx1g release/central/CentralBundleTool.java validate --bundle BUNDLE.zip --gnupg GNUPGHOME
java -Xmx1g release/central/CentralBundleTool.java --self-test
```

- `stage` reads the Maven repository tree `REPO` and copies every `.pom` and `.jar`. For each it
  adds `.md5`, `.sha1`, `.sha256` and `.sha512` files and a detached `.asc` signature. It writes
  `BUNDLE.zip` and then runs the checks of `validate`.
- `GNUPGHOME` is a GnuPG home directory. It holds a signing key that works with an empty passphrase.
  The tool does not create the key.
- `validate` checks an existing bundle.
- `--self-test` builds a one-artifact repository in a temporary directory and generates a throwaway
  key there. It stages and validates the bundle, then removes one `.asc` file and expects a
  failure. It needs `gpg` on `PATH` and a file system with POSIX permissions.

The checks cover each `.pom` in the bundle:

- `groupId`, `artifactId` and `version` are present, the version is not a `-SNAPSHOT`, and the path
  matches the coordinate;
- the POM has `name`, `description`, `url`, a `license`, a `developer` and `scm`;
- `jar` packaging has the `.jar`, the `-sources.jar` and the `-javadoc.jar`; any other packaging has
  the `-sources.jar`;
- the `.pom` and each of those jars have matching MD5, SHA-1, SHA-256 and SHA-512 files and a
  `.asc` signature that `gpg --verify` accepts;
- each jar embeds `LICENSE` and `THIRD_PARTY_NOTICES.md`, and holds no entry under `net/minecraft/`
  or `com/mojang/` and no nested `.jar` or `.zip`.

After a passing `stage` the tool prints the checks it does not perform: namespace ownership of
`org.lazuria` (DNS TXT record or GitHub repository), Central Portal token authentication, the bundle
upload and its server-side validation, keyserver distribution of the signing key, immutability of
published coordinates, and the promote-or-drop decision in the Portal.

## Standalone CLI distribution (`worldline-cli-<version>.zip`)

`release/packaging/CliDistPackage.java` builds `worldline-cli-<version>.zip` under
`.worldline/dist/cli/`, with sorted entries and one fixed timestamp:

```text
java -Xmx1g release/packaging/CliDistPackage.java
```

The zip has one top directory, `worldline-cli-<version>/`, containing:

- `bin/worldline` and `bin/worldline.cmd`
- `lib/*.jar` (the compiled engine jars plus `worldline-dist-cli`)
- `providers/*-sources.jar` (the three source-only provider bundles)
- `LICENSE`, `THIRD_PARTY_NOTICES.md`, and `SHA256SUMS`

The tool reads the engine archives from `.worldline/dist/engine/`, so `package-engine` runs first.
`--engine-dist DIR` and `--output DIR` set other directories. `<version>` is the engine version. The
tool prints the SHA-256 of the zip; no lock records it.

`CliDistPackage` scans every entry and nested jar entry to reject Mojang game classes, game assets,
or third-party mods. `--self-test` runs that scan on a generated zip of forbidden entries.

`bin/worldline` starts `worldline.release.WorldlineDistCli`
(`release/cli/src/worldline/release/WorldlineDistCli.java`):

- `bin/worldline --version` prints `worldline <version>` and exits `0`.
- `bin/worldline --help` prints CLI usage and exits `0`.
- `bin/worldline runtime prepare <provider>`, for `b173-client`, `stationapi` and `modloader-forge`,
  verifies the user-supplied Minecraft Beta 1.7.3 client JAR
  (`af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c`) and compiles the provider
  sources locally into `~/.worldline/runtime/<provider>/classes`. It looks for the JAR in
  `WORLDLINE_CLIENT_JAR`, `~/.worldline/local/artifacts/`, `$WORLDLINE_HOME/local/artifacts/` and
  `local/artifacts/` under the current directory. When no verified game JAR is present, it exits `1`
  with:

  ```text
  Cannot prepare provider 'b173-client': local game JAR not found.
  Fetch your JAR (Minecraft Beta 1.7.3 client, expected SHA-256 af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c) via 'java toolchains/acquire/Acquire.java b1.7.3 all' or set WORLDLINE_CLIENT_JAR.
  Worldline never redistributes Mojang game binaries or third-party mod JARs.
  ```

## Notice audit and changelog generation

- `gate/NoticesCheck.java` verifies that every external URL in the `.properties` and `.json`
  descriptors of `games/*/artifacts`, `games/*/mappings`, `loaders/artifacts`, `loaders/mods`, and
  `toolchains/` has a table row in `THIRD_PARTY_NOTICES.md`. It also verifies that every `.zip`
  under `.worldline/dist/` and every `.jar` under `.worldline/dist/engine/` carries a non-empty
  `LICENSE` and `THIRD_PARTY_NOTICES.md`.
- `release/changelog/ChangelogTool.java` generates a grouped Markdown section from non-merge
  conventional commits while leaving released sections and
  `<!-- worldline:value ... -->` markers intact.

```text
java release/changelog/ChangelogTool.java --version X.Y.Z
java release/changelog/ChangelogTool.java --version X.Y.Z --in-place
```

The first form prints the section. The second inserts it into `CHANGELOG.md` above the first `## `
heading.

| Option | Effect | Without the option |
| --- | --- | --- |
| `--version NAME` | Sets the `## NAME` heading. The tool reads neither release manifest. | `Unreleased` |
| `--since REF` | Start of the commit range. | The first tag of `git tag --sort=-creatordate` whose name is a version with an optional `v` prefix; `testkit-v*` tags do not match. Without such a tag, the last commit that changed `CHANGELOG.md`. |
| `--until REF` | End of the commit range. | `HEAD` |
| `--in-place` | Inserts the section into the changelog file. | The section goes to standard output. |
| `--write PATH` | Writes the changelog with the section inserted to `PATH`. | The section goes to standard output. |
| `--replace` | Replaces a section that has the same heading. | `section already exists: ## NAME` |
| `--changelog PATH` | The changelog file to read. | `CHANGELOG.md` |
| `--repo DIR` | The repository to read. | The current directory. |

The tool reads the subjects of `git log --no-merges` over the range. It drops subjects that start
with `merge` or `chore(merge):` and lists a repeated subject once. It groups the rest by commit type
under `Features`, `Fixes`, `Performance`, `Documentation`, `Refactoring`, `Tests`, `Build and CI`,
`Maintenance` and `Other`. The section names the commit count and the range.

## Version strings

The two versions sit in several tracked files. The locks are rewritten by their tools; every other
file is edited by hand. The last column names what checks the value, if anything.

Engine version:

| File | Holds | Checked by |
| --- | --- | --- |
| `playtest/release/worldline.properties` | `version`, read by `gate/EnginePackage.java`, `publish/conventions.gradle.kts` and `release/packaging/CliDistPackage.java` | The manifest itself. |
| `release/engine-artifacts.lock` | `version` and every archive file name | Gate step `release-artifacts`. |
| `platform/engine-api/src/main/java/worldline/api/WorldlineVersion.java` | The constant `VERSION` | Nothing. No other tracked source names the constant. |
| `release/central/CentralBundleTool.java` | The coordinate of the `--self-test` fixture | Nothing. The fixture does not read the manifest. |
| `docs/reference/releases.md` | The values quoted on this page | Nothing. |

Playtest version:

| File | Holds | Checked by |
| --- | --- | --- |
| `playtest/release/playtest.properties` | `version` and `tag` | The manifest itself. `PlaytestReleaseCheck.java` compares `tag` with its argument. |
| `playtest/release/playtest-artifacts.lock` | `version` and the three jar names | Gate step `release-artifacts` (`gate/PlaytestRelease.java`); `PlaytestReleaseCheck.java`. |
| `playtest/packaging/PlaytestPackage.java` | `VERSION`: jar names, manifests and POMs | `PlaytestReleaseCheck.java`. In the gate, only through the jar names in the lock. |
| `playtest/gradle-plugin/build.gradle.kts` | The plugin `version` | Nothing. |
| `playtest/gradle-plugin/src/main/java/dev/worldline/gradle/WorldlineDistribution.java` | `VERSION`: the jar names and the release URL the plugin resolves | Nothing. |
| `playtest/gradle-plugin/src/main/java/dev/worldline/gradle/WorldlinePlugin.java` | `VERSION` | Nothing. |
| `platform/cli/src/main/java/worldline/cli/SpecRun.java` | `VERSION`, printed by `playtest --version` and the help text | `CliDocPasteTest.java`, against its own literal. |
| `platform/cli/src/main/java/worldline/cli/PlaytestReporter.java` | `VERSION`, printed in the report header | `ModpackCliTest.java`, against its own literal. |
| `platform/cli/src/main/java/worldline/cli/ModpackDoctor.java` | `VERSION`, printed in the doctor header | `ModpackCliTest.java`, against its own literal. |
| `platform/cli/src/main/java/worldline/cli/TestCommand.java` | A literal passed to the HTML report | Nothing. |
| `platform/cli/src/main/java/worldline/cli/WorldlineProjectInit.java` | The plugin version in the build file it generates | Nothing. |
| `playtest/runner/src/main/java/worldline/testkit/DefaultReporter.java` | A literal in the report header | Nothing. |
| `platform/cli/src/test/java/worldline/cli/CliDocPasteTest.java`, `platform/cli/src/test/java/worldline/cli/ModpackCliTest.java` | Expected output text | Both run from `worldline.cli.TestProjectConfigTest` in the gate step `tests`. |
| `playtest/gradle-plugin/src/test/java/dev/worldline/gradle/WorldlinePluginFunctionalTest.java` | Expected output text | It runs in the CI job `gradle-plugin`. |
| `docs/reference/playtest/api-reference/gradle-plugin.md` | The `playtest.release.version` doc-value markers | Nothing; see below. |
| `docs/guides/playtest/getting-started/install.md`, `docs/guides/playtest/reports/reading-results.md`, `docs/guides/use-it-for-your-mod.md`, `playtest/examples/README.md`, `CHANGELOG.md`, `docs/reference/releases.md` | Plain text | Nothing. |

`gate/docvalues/DocValuePlaytest.java` derives the doc value `playtest.release.version` from the
Playtest manifest. `gate/docvalues/DocValueSync.java` reads the Markdown files directly inside
`docs/`, `docs/reference/`, `docs/concepts/`, `docs/guides/` and `gate/architecture/`, and the root
files `README.md`, `AGENTS.md`, `CHANGELOG.md` and `CONTRIBUTING.md`. It does not read
`docs/reference/playtest/api-reference/gradle-plugin.md`, so those markers are edited by hand.

## When a product class changes: relock

Two tracked lock files record the bytes of the packaged archives. A change to a packaged class
changes an archive, and the default gate fails until the lock is rewritten.

| Lock file | Records |
| --- | --- |
| `release/engine-artifacts.lock` | `schema`, `version`, and for each engine jar its file name, size, SHA-256, entry count, class count and `entries.sha256`, one SHA-256 over the name and SHA-256 of every entry. Also the file name and SHA-256 of its `-sources.jar` and `-javadoc.jar`. For each source-only provider: the file name, size and SHA-256 of the `-sources.jar` and of the `-sources.zip`, and `sources.entries.sha256`. |
| `playtest/release/playtest-artifacts.lock` | `schema`, `version`, and for each of the three Playtest jars (`api`, `runner`, `provider`) its file name, size, SHA-256, entry count and class count, and one `entry.<path>` row with the SHA-256 of each jar entry. |

What moves each lock:

- The engine archives hold compiled classes, their sources, and both notice files. A change to a
  packaged source file changes at least its `-sources.jar`. A change to `LICENSE` or
  `THIRD_PARTY_NOTICES.md` changes every engine archive. A change of `version` changes every file
  name and manifest.
- The Playtest jars hold class files, a manifest and resources, and no sources. A change that leaves
  every packaged class file and resource byte-identical leaves this lock unchanged. The manifest
  holds the `VERSION` constant of `PlaytestPackage.java`.
- The class files come from the `javac` of the JDK that runs the gate.

The default gate compares both locks in its `release-artifacts` step (`gate/RepositoryVerify.java`).
The step packages the classes that the earlier `modules` and `portable-adapters` steps compiled. It
checks the Playtest jars first (`gate/PlaytestRelease.java`), then the engine archives
(`gate/EnginePackage.java`). The gate stops at the first difference with one of these lines, where
`<artifact>` is `api`, `runner` or `provider`:

```text
verify failed: Playtest artifact lock does not match playtest/release/playtest.properties
verify failed: Playtest artifact size drift: <artifact>
verify failed: Playtest artifact hash drift: <artifact>
verify failed: Playtest artifact entry census drift: <artifact>
verify failed: Playtest artifact entry drift: <entry>
verify failed: release/engine-artifacts.lock keys differ from packaged engine artifacts
verify failed: release/engine-artifacts.lock drift at <key>: <packaged value> != <locked value>
```

The engine comparison reports the first differing key in sorted order, for example
`artifact.cli.bytes`.

Rewrite the engine lock:

```text
java -Xmx1g gate/Gate.java package-engine --write-lock
```

`gate/Gate.java` sends a first argument `package-engine` or `--package-engine` to
`gate/EnginePackage.java` (`directTool` in `gate/Gate.java`). It compiles the gate sources, adds
`--compile`, and passes the remaining arguments through. With `--write-lock`, `EnginePackage` builds
the archives into `.worldline/dist/engine/`, writes `release/engine-artifacts.lock` from them and
skips the comparison. It prints `WORLDLINE_ENGINE_PACKAGE=PASS` and one SHA-256 line per artifact.

Rewrite the Playtest lock:

```text
java playtest/packaging/PlaytestPackage.java
java playtest/packaging/PlaytestReleaseCheck.java --write-lock
```

`--write-lock` is accepted only as the single argument. It reads the three jars from
`.worldline/dist/playtest/`, under the names that `version` in
`playtest/release/playtest.properties` gives, and writes
`playtest/release/playtest-artifacts.lock`. It prints `WORLDLINE_PLAYTEST_ARTIFACT_LOCK=WRITTEN`.
It builds nothing, so `PlaytestPackage` runs first.

Neither tool recompiles a changed module source: both package the module classes that are under
`.worldline/build/`. After a source change the order is:

```text
java gate/Gate.java
java -Xmx1g gate/Gate.java package-engine --write-lock
java playtest/packaging/PlaytestPackage.java
java playtest/packaging/PlaytestReleaseCheck.java --write-lock
java gate/Gate.java
```

The first gate run compiles the classes in its `modules` and `portable-adapters` steps. It stops in
`release-artifacts` with one of the lines above when an archive differs from its lock. The two locks
are independent: each can be rewritten alone. The last gate run compares again.

Commit the rewritten lock files. They are the only tracked files that the three packaging commands
write; the archives stay in the ignored `.worldline/` tree.

`playtest/gradle-plugin/build.gradle.kts` copies `playtest/release/playtest-artifacts.lock` into the
Gradle plugin, which checks each Playtest jar it resolves against the `sha256` rows; see
[distribution](playtest/api-reference/gradle-plugin.md#distribution).

## Release procedure

No tracked file runs a release from start to end. The steps follow the order in which the tools
read each other's output. A step without a command is done by hand.

1. **Set the version strings, by hand.** Edit the files under [Version strings](#version-strings)
   for the product being released. For Playtest, set `tag` to `testkit-v<version>` in
   `playtest/release/playtest.properties`: `PlaytestReleaseCheck` accepts only that form and only
   `status=release-ready`. The version is part of every archive name, manifest and lock, so this
   step comes before packaging.
2. **Write the changelog section.** Print the section, then insert it into `CHANGELOG.md`:

   ```text
   java release/changelog/ChangelogTool.java --version X.Y.Z
   java release/changelog/ChangelogTool.java --version X.Y.Z --in-place
   ```

   The options are under [changelog generation](#notice-audit-and-changelog-generation). The
   section lists the commits that exist when the tool runs. Steps 1 and 2 are independent of each
   other: the tool reads neither release manifest. No archive contains `CHANGELOG.md`, so this step
   moves no lock. The `doc-values` gate step checks the doc-value markers in `CHANGELOG.md`.
3. **Run the default gate.**

   ```text
   java gate/Gate.java
   ```

   Its `modules` and `portable-adapters` steps compile the product classes. Its `release-artifacts`
   step packages them and compares the archives with the two locks.
4. **Relock when step 3 stops on a lock difference.** Rewrite the lock that differs, then run
   step 3 again. Commit the rewritten lock file; see
   [relock](#when-a-product-class-changes-relock).

   ```text
   java -Xmx1g gate/Gate.java package-engine --write-lock
   java playtest/packaging/PlaytestPackage.java
   java playtest/packaging/PlaytestReleaseCheck.java --write-lock
   ```
5. **Collect the archives.** A passing gate run leaves them in `.worldline/dist/playtest/`,
   `.worldline/dist/engine/` and `.worldline/dist/cli/`. The same archives are built without the
   gate by:

   ```text
   java playtest/packaging/PlaytestPackage.java
   java -Xmx1g gate/Gate.java package-engine
   java -Xmx1g release/packaging/CliDistPackage.java
   ```

   The first two commands are independent. `CliDistPackage` reads the engine archives, so it runs
   after `package-engine`.
6. **Check the Playtest release against its tag name.**

   ```text
   java playtest/packaging/PlaytestReleaseCheck.java testkit-vX.Y.Z
   ```

   The check compares the argument with `tag` and requires `status=release-ready`. It compares
   `VERSION` in `PlaytestPackage.java` and the lock `version` with the manifest `version`, and the
   jars in `.worldline/dist/playtest/` with the lock. It prints a line that starts with
   `WORLDLINE_PLAYTEST_RELEASE=PASS`, or `Playtest release check failed: <reason>`. It reads no git
   tag, and the gate does not run it. `--verify-directory DIR` runs the same checks on another
   directory without the tag comparison.
7. **Publish to Maven Local and dry-run the Central bundle.** This step is independent of step 6,
   and its three commands are independent of each other.

   ```text
   local/toolchains/gradle-9.5.1/gradle-9.5.1/bin/gradle --no-daemon publishToMavenLocal
   java -Xmx1g release/central/CentralBundleTool.java --self-test
   java -Xmx1g release/central/CentralBundleTool.java stage --repo REPO --bundle BUNDLE.zip --gnupg GNUPGHOME
   ```

   `stage` needs a Maven repository tree `REPO` that holds the engine publications.
   `publish/conventions.gradle.kts` declares the repository `centralStaging` for that tree; see
   [Central staging](#gradle-local-publishing-and-dry-run-central-staging).
8. **Tag, by hand.** No tool creates a tag. The existing tags have two forms: `v<version>` for the
   engine and `testkit-v<version>` for Playtest. The
   [Playtest rename map](playtest-rename-map.md#flags-properties-and-formats) keeps the `testkit-`
   prefix. `playtest/release/playtest.properties` sets `version=0.3.1`, `status=release-ready` and
   `tag=testkit-v0.3.1`, and the highest `testkit-v*` tag is `testkit-v0.3.0`.
   `playtest/release/worldline.properties` sets `version=1.463.0`, and the highest `v*` tag is
   `v1.463.0`.

### Not automated

- `.github/workflows/gate.yml` is the only workflow. It runs on `push` and `pull_request` with
  `contents: read` permission. Its jobs `gate`, `changed-plan`, `gradle-plugin` and `attribution`
  create no tag, upload no archive and publish nothing; see
  [continuous integration](ci.md#github-workflow-jobs).
- With the hooks installed (`java gate/Gate.java install-hooks`), `.githooks/pre-push` runs the
  default gate before every push, or only its history checks when the same tree just passed the
  whole gate. It publishes nothing.
- Maven Central: `CentralBundleTool` stops at the offline checks. The upload is by hand.
- GitHub release files: the Gradle plugin downloads `worldline-test-api-<version>.jar` and
  `worldline-test-runner-<version>.jar` from the release `testkit-v<version>` when its cache and
  Maven Local hold no copy
  (`playtest/gradle-plugin/src/main/java/dev/worldline/gradle/WorldlineDistribution.java`).
  `worldline verify-install` reads `checksums.properties` from that release
  (`platform/cli/src/main/java/worldline/cli/InstallVerifier.java`). `PlaytestPackage` writes the
  three files. No tracked file uploads them.
- Gradle plugin: `playtest/gradle-plugin/build.gradle.kts` applies `com.gradle.plugin-publish`. No
  tracked file runs a publish task.

## What the gate checks about a release

The default gate (`java gate/Gate.java`, [default gate steps](gate.md#default-gate-steps)) runs
these checks. CI runs the same gate on every push and pull request.

| Gate step | Check | Implemented in |
| --- | --- | --- |
| `oracle-consumers` | No `.jar`, `.zip`, `.class`, `.litemod` or `.jsa` file is tracked. | `gate/OracleConsumerCheck.java` |
| `line-endings` | The tools under `gate/`, `playtest/packaging/` and `release/` hold no `Files.write` call that writes lines with the platform line separator. | `gate/LineEndingCheck.java` |
| `harness-self-tests` | The notices check and the publish graph check pass a clean fixture and report a broken one. | `gate/NoticesCheckTest.java`, `gate/PublishGraphCheckTest.java` |
| `source-policy` | The pins in `gate/quality/jdk-pins.properties` match `java.release` in `playtest/release/worldline.properties` and in `gate/architecture/layers.properties`, the `java-version` of every workflow under `.github/`, and the toolchain of `playtest/gradle-plugin/build.gradle.kts`. | `gate/JdkPinCheck.java` |
| `release-artifacts` | The three Playtest jars, packaged again, match `playtest/release/playtest-artifacts.lock`: lock `schema`, lock `version` against the manifest, size, SHA-256, entry count and every entry. | `gate/PlaytestRelease.java` |
| `release-artifacts` | Every artifact is included in `settings.gradle.kts` and has a `publish/<artifact>/build.gradle.kts` whose project dependencies equal the expected set: derived from `gate/architecture/layers.properties` for the module artifacts, fixed in the check for the providers. Every module belongs to one artifact. | `gate/PublishGraphCheck.java` |
| `release-artifacts` | The engine archives, packaged again, match `release/engine-artifacts.lock`. Packaging rejects entries under `net/minecraft/` or `com/mojang/`, nested `.jar` and `.zip` files, class files in a source bundle and duplicate entries. | `gate/EnginePackage.java`, `gate/EnginePackageWriter.java` |
| `release-artifacts` | The CLI zip builds from the engine archives and passes the forbidden-content scan. The scan reports the forbidden entries of a generated zip. | `release/packaging/CliDistPackage.java` |
| `release-artifacts` | The Central bundle tool passes its `--self-test`. The step needs `gpg` on `PATH`. | `release/central/CentralBundleTool.java` |
| `notices` | Every descriptor URL has a row in `THIRD_PARTY_NOTICES.md`. Every `.zip` under `.worldline/dist/` and every `.jar` under `.worldline/dist/engine/` carries `LICENSE` and `THIRD_PARTY_NOTICES.md`. | `gate/NoticesCheck.java` |

The `release-artifacts` step is in `gate/RepositoryVerify.java`, and its rows above are in the order
it runs them. It deletes `.worldline/dist/playtest/`, `.worldline/dist/engine/` and
`.worldline/dist/cli/` before it packages each of them.

The gate does not run:

- `playtest/packaging/PlaytestReleaseCheck.java`, which holds the `tag`, `status` and `VERSION`
  checks;
- `release/changelog/ChangelogTool.java` or `release/changelog/ChangelogToolTest.java`;
- `CentralBundleTool` in `stage` or `validate` mode on the engine archives;
- any Gradle task of the build under `publish/`. `PublishGraphCheck` reads `settings.gradle.kts` and
  the `build.gradle.kts` files as text.
