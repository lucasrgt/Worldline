# Security policy

## Official Minecraft artifacts

Worldline never redistributes the official Minecraft Beta 1.7.3 or 1.2.5 client or dedicated-server
JARs, original assets, or decompiled game sources. Each user acquires the hash-pinned JARs locally
with `java toolchains/acquire/Acquire.java [b1.7.3|1.2.5] client|server|all`, into the ignored
`local/` tree. Public GitHub-hosted workflows must not run `Acquire.java` or copy any official JAR.

## Third-party mods

Third-party mod JARs (for example BetaTweaks, IronChests, EnderStorage, Railcraft and
CodeChickenCore) stay on the user's machine. Their JARs and the evidence recorded with them live
only in the ignored `local/` tree and are never committed or redistributed. The tree tracks only
their hash descriptors in `loaders/mods/`, which name a file and its SHA-256 and contain no mod
code.

## Built archives

AppCDS archives (`.jsa`) embed the classes of the game they were built from. They are built
locally and never distributed. The default gate fails on any tracked `.jar`, `.zip`, `.class`,
`.litemod` or `.jsa` file.

## Java versions

- Product and mod-facing modules compile for Java 8 (`product.release=8`), so mods and the
  legacy loaders can load them. The legacy loaders run on a local Java 8 runtime, which is never
  committed.
- The harness, host tests and CI use JDK 21; CI pins Temurin `21.0.12+8.0.LTS`.
- `gate/quality/jdk-pins.properties` holds this closed set, and the gate fails when CI drifts from it.

## Reporting a vulnerability

Email the maintainer through the GitHub account that owns this repository. Do not open a public
issue for undisclosed oracle, credential, or supply-chain defects.

## Supply chain

- `tokei` is pinned by version in `gate/quality/tokei-pins.properties`.
- Every third-party component, its license and how it is fetched is listed in
  `THIRD_PARTY_NOTICES.md`.
- The only workflow, `.github/workflows/gate.yml`, runs the static gate and never downloads game
  JARs.

## Branch protection

Enabling GitHub `main` branch protection is an operator action (repository administration). This
tree cannot turn it on. Verify live protection with:

```text
gh api repos/lucasrgt/Worldline/branches/main/protection
```

A local markdown note is not proof that protection is enabled.
