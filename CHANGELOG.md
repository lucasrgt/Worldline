# Changelog

## 2.0.0 (not yet released)

Worldline 2.0 is an oracle for two games, Minecraft Beta 1.7.3 and Minecraft 1.2.5. It runs the
official client and dedicated-server JARs headless and freezes what they do as evidence.

### Evidence

- Evidence is grouped by game, variant and domain, with one PIN per entry under
  `evidence/<game>/<variant>/<domain>/` ([evidence manifest](docs/reference/evidence.md)). The
  manifest has 18 entries: 12 for Beta 1.7.3 and 6 for 1.2.5.
- Seven domains: `server-simulation`, `client-simulation`, `protocol`, `wire`, `worldgen`,
  `saves` and `rendering` ([domains](docs/reference/domains.md)). Rendering is recorded but has
  no PIN yet.
- Recorders run the official JAR and a RetroMCP recompile built with a patched Fernflower
  ([twins](docs/concepts/twins.md)); the protocol suite runs the official server only.
- Mods are variants recorded on their real loader: ModLoaderMP, StationAPI and Ornithe for
  Beta 1.7.3, each also with a first-party probe mod, and Forge for 1.2.5. Third-party mod runs
  stay in the ignored `local/` tree.
- Census and audit tables: the functional census, subsystem census, run-loop and server-main
  census, unreachable-code ledger, entity and item census, 1.2.5 era delta and mod surface, the
  recompile-defect audits and the cross-oracle checks. See the [docs index](docs/README.md).

### Tooling

- The default gate (`java tools/harness/Gate.java`) checks the consumer contract, PINs, docs,
  responsibilities, commit history and ratchets, and builds and tests every module without
  starting the game. Versioned git hooks live in `.githooks/`; CI is one workflow.
- `Gate.java --changed` runs verify-fast (the official JAR once per case against the frozen hash)
  only for the oracles whose inputs changed. Freezes and reseals still need the full verify
  ([verifying changes quickly](docs/guides/verifying-changes-quickly.md)).
- TestKit 2.0: a Java 8 scenario API, the `worldline-scenario 2` text format, a twin runner and
  external candidate diffing, with a Gradle plugin ([TestKit](docs/reference/testkit.md)).
- The b1.7.3 client adapter drives mod UI libraries through a generic foreign UI contract, with
  Butter as the reference consumer ([guide](docs/guides/foreign-ui.md)).

### Removed

- AeroModelLib, its TestKit contracts, semantic roles and atlas subsystem.
- The BetaVault item-reference module (`modules/itemref`), which belongs to BetaVault.
- The 1.x pin, swarm, train, container and cache machinery. Its documentation lives in the git
  tag `docs-history-1.x`; [removed items](docs/history/1.x/REMOVED.md) stays in the tree because
  frozen evidence cites it.
