# Changelog

## 2.0.0

Worldline becomes a clean oracle for Minecraft Beta 1.7.3.

- Evidence is organized by domain (`server-simulation`, `client-simulation`, `protocol`,
  `worldgen`, `saves`, `rendering`) and variant, with one PIN per entry under
  `evidence/<game>/<variant>/<domain>/`.
- The default gate checks the consumer contract, PINs, docs, responsibilities, commit history and
  ratchets, and builds and tests every module without starting the game.
- Versioned git hooks in `.githooks/`; one CI workflow.
- AeroModelLib is no longer part of Worldline.
- The 1.x pin, swarm, train, container and cache machinery is removed. Its documentation and
  changelog are archived in `docs/history/1.x/`; [removed items](docs/history/1.x/REMOVED.md).
