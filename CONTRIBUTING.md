# Contributing to Worldline

[AGENTS.md](AGENTS.md) holds the repository rules; they apply to every contributor.
The [code of conduct](CODE_OF_CONDUCT.md) holds everywhere in the project.

## Workflow

1. Install the hooks once: `java gate/Gate.java install-hooks`. `commit-msg` checks the
   subject and trailers, `pre-commit` the change size, and `pre-push` runs the default gate
   unless the same tree just passed it.
2. Keep each commit to one topic:
   - subject `type(scope): summary`, at most 72 characters, where `type` is one of `feat`, `fix`,
     `refactor`, `docs`, `test`, `chore`, `ci`, `perf` or `build`;
   - no lists in the subject (`,` `;` `&` `+`) and no claim words such as `complete`, `full`,
     `all`, `exact`, `identical` or `parity`;
   - at most 30 files with five or more new lines and 1,200 new lines; moves and deletions are
     free;
   - no `Co-Authored-By:` trailer and no text `generated with` in the message.
3. Add the trailers the paths need, each with a reason of at least 20 characters:
   - `Architecture-Change: <why>` for changes to the gate and its policies: `gate/`,
     `oracles/harness/`, `.githooks/`, `.github/` or `AGENTS.md`;
   - `Evidence-Change: <why>` for changes under `evidence/`, including the recorded smoke data in
     `evidence/b1.7.3/vanilla/protocol/smokes/`.
4. Run `java gate/Gate.java` before pushing. When a change can touch recorded behavior,
   also run `java gate/Gate.java --changed`, which verify-fasts the affected oracles
   ([verifying changes quickly](docs/guides/verifying-changes-quickly.md)).
5. Freezing or resealing evidence needs the official JARs locally and the full verify; verify-fast
   cannot write evidence.

The gate audits every commit after the baseline in `gate/architecture/commit-policy.properties`.

## Platform

The gate is verified on Linux, in CI. On Windows, run it under WSL2. `java gate/Prerequisites.java`
lists what a machine still lacks for the default gate; the gate runs it as its first step.

## JDK set

| Role | Release |
| --- | --- |
| Product and mod-facing API | Java 8 |
| Harness and host tests | JDK 21 |
| CI | Temurin `21.0.12+8.0.LTS` |
| TestKit Gradle plugin | JDK 17 |

`gate/quality/jdk-pins.properties` holds these pins; the gate fails when CI drifts from them.

## Shared helpers

Use `oracles/harness/HexDigest.java` for SHA-256 and `org.lazuria.playtest.WorldlineAwait` for Playtest
waits. New copies of these patterns fail the duplication ratchet.
