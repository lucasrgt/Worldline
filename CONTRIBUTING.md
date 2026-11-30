# Contributing to Worldline

Read [AGENTS.md](AGENTS.md) first; its rules apply to every contributor.

1. Install the hooks once: `java tools/harness/Gate.java install-hooks`.
2. Keep each commit to one topic and within the size limits.
3. Run `java tools/harness/Gate.java` before pushing; the `pre-push` hook does this for you.
4. Evidence changes need the official JARs locally and an `Evidence-Change:` trailer that says
   why the evidence changed.

## JDK set

| Role | Release |
| --- | --- |
| Product and mod-facing API | Java 8 |
| Harness and host tests | JDK 21 |
| CI | Temurin `21.0.12+8.0.LTS` |
| TestKit Gradle plugin | JDK 17 |

`quality/jdk-pins.properties` holds these pins; the gate fails when CI drifts from them.

## Shared helpers

Use `tools/harness/HexDigest.java` for SHA-256 and `worldline.test.WorldlineAwait` for TestKit
waits. New copies of these patterns fail the duplication ratchet.
