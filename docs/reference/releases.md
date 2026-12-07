---
title: Release packaging and distribution
description: Engine artifacts, source-only provider bundles, Central dry-run validation, CLI distribution zip, and changelog tooling.
status: draft
since: 2.0
---

# Release packaging and distribution

Worldline separates engine verification artifacts from Mojang game binaries and third-party mods. No game classes, game assets, or third-party mod binaries are redistributed in any Maven coordinate or archive.

## Engine Maven artifacts (`publish/` and `gate/EnginePackage.java`)

All coordinates publish under group `org.lazuria` at the version declared in `playtest/release/worldline.properties` (`1.463.0` on this branch). The Gradle dependency graph under `publish/` is checked against `gate/architecture/layers.properties` by `gate/PublishGraphCheck.java`.

| Artifact | Contents | Target release | Dependencies |
| --- | --- | --- | --- |
| `worldline-api` | `platform/engine-api`, `platform/extensions` | Java 8 | — |
| `worldline-engine` | Oracle, trace, invariant, minimization, coverage, and fuzz modules | Java 8 | `worldline-api` |
| `worldline-spec` | `playtest/model`, `playtest/api`, `playtest/await` | Java 8 | `worldline-api` |
| `worldline-runner` | `playtest/runner` | Java 21 | `worldline-api`, `worldline-engine`, `worldline-spec` |
| `worldline-cli` | `platform/cli`, `platform/projectconfig` | Java 21 | `worldline-api`, `worldline-engine`, `worldline-spec`, `worldline-runner` |
| `worldline-provider-b173-server-lifecycle` | `games/b1.7.3/adapters/server` (`main` + `testkit`) | Java 8 | `worldline-api`, `worldline-spec` |

Three runtime providers compile against user-supplied game or mod binaries and ship only as source archives (`-sources.jar` and `-sources.zip`):

- `worldline-provider-b173-client` (`games/b1.7.3/adapters/client`)
- `worldline-provider-stationapi` (`loaders/stationapi/adapter`)
- `worldline-provider-modloader-forge` (`loaders/modloader-forge/adapter`)

Deterministic jars, `-sources.jar`, `-javadoc.jar`, and `release/engine-artifacts.lock` are produced and verified by:

```sh
java -Xmx1g gate/Gate.java package-engine
```

Every packaged jar embeds `META-INF/LICENSE` and `META-INF/THIRD_PARTY_NOTICES.md`, and every `.zip` embeds `LICENSE` and `THIRD_PARTY_NOTICES.md`.

## Gradle local publishing and dry-run Central staging

To install into Maven Local using Gradle 9.5.1:

```sh
local/toolchains/gradle-9.5.1/gradle-9.5.1/bin/gradle --no-daemon publishToMavenLocal
```

Offline Maven Central Portal dry-run bundles are staged and checked with `release/central/CentralBundleTool.java` against a throwaway GPG homedir without contacting any remote host:

```sh
java -Xmx1g release/central/CentralBundleTool.java stage \
  --repo ~/.cache/worldline-rel/central-m2 \
  --bundle ~/.cache/worldline-rel/central-staging/worldline-central-bundle-1.463.0.zip \
  --gnupg ~/.cache/worldline-rel/gnupg
```

Offline checks verify XML POM fields (`name`, `description`, `url`, `licenses`, `developers`, `scm`), non-snapshot versions, matching `-sources.jar` and `-javadoc.jar`, MD5/SHA-1/SHA-256/SHA-512 checksums, detached `.asc` GPG signatures, notice files, and absence of Mojang or mod entries. DNS TXT verification on `lazuria.org`, Portal token auth, remote upload, keyserver lookup, coordinate immutability, and deployment promotion require network credentials during an actual release.

## Standalone CLI distribution (`worldline-cli-<version>.zip`)

`release/packaging/CliDistPackage.java` builds a reproducible `worldline-cli-<version>.zip` under `.worldline/dist/cli/` containing:

- `bin/worldline` and `bin/worldline.cmd`
- `lib/*.jar` (the compiled engine jars plus `worldline-dist-cli`)
- `providers/*-sources.jar` (the three source-only provider bundles)
- `LICENSE`, `THIRD_PARTY_NOTICES.md`, and `SHA256SUMS`

`CliDistPackage` scans every entry and nested jar entry to reject Mojang game classes, game assets, or third-party mods. Running from a clean `HOME`:

- `bin/worldline --version` prints the release version and exits `0`.
- `bin/worldline --help` prints CLI usage and exits `0`.
- `bin/worldline runtime prepare <provider>` verifies the user-supplied Minecraft Beta 1.7.3 client JAR (`af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c`) and compiles the provider sources locally. When no verified game JAR is present, it exits non-zero with:

  `Cannot prepare provider 'b173-client': local game JAR not found. Fetch your JAR (Minecraft Beta 1.7.3 client, expected SHA-256 af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c) via 'java toolchains/acquire/Acquire.java b1.7.3 all' or set WORLDLINE_CLIENT_JAR. Worldline never redistributes Mojang game binaries or third-party mod JARs.`

## Notice audit and changelog generation

- `gate/NoticesCheck.java` verifies that every external URL across `games/*/artifacts`, `games/*/mappings`, `loaders/artifacts`, `loaders/mods`, and `toolchains/` has a table row in `THIRD_PARTY_NOTICES.md`, and that every archive zip carries `LICENSE` and `THIRD_PARTY_NOTICES.md`.
- `release/changelog/ChangelogTool.java` generates a grouped Markdown section from non-merge conventional commits while leaving released sections and `<!-- worldline:value ... -->` markers intact.
