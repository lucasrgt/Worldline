# Worldline Engineering Guide

All repository artifacts (code, docs, commit messages) are written in English.

## Behavioral constitution

1. **The official JARs are the oracle.** The Minecraft Beta 1.7.3 client and dedicated-server JARs
   decide behavior. Decompiled or mapped code explains it but never proves it.
2. **Evidence is frozen twin output.** A recorder runs the official JAR and the RetroMCP-mapped
   build; output is frozen only when every run matches. See
   [twins](docs/concepts/twins.md) and the [evidence policy](docs/concepts/evidence-policy.md).
3. **One PIN per (variant, domain).** Evidence lives under `evidence/<game>/<variant>/<domain>/`
   and its PIN binds the evidence hash and the official JAR hashes. Domains are listed in
   [evidence domains](docs/reference/domains.md); mods are variants, never domains.
4. **Consumers come first.** Lazuli reads smokes, published files, the census and lockstep files
   directly. Never remove or rename anything in `docs/architecture/oracle-consumers.properties`
   without a paired consumer change; the gate fails when one disappears.
5. **Legal boundary.** Never commit official JARs, assets, decompiled sources, mod JARs or loader
   archives. They live in the ignored `local/` tree. The gate fails on any tracked `.jar`, `.zip`,
   `.class` or `.litemod`.

## Engineering constitution

1. **File ceilings (tokei code lines):** 250 for product modules, 300 for harness and verification
   code, 150 for adapters. Smoke scenarios are limited to 150 executable statements; reviewed
   overages in `quality/smoke-statement-debt.properties` only shrink. Tests are unlimited, but
   product logic never moves into tests or harness code to dodge a ceiling.
2. **Module order.** Modules depend only on modules declared before them in
   `docs/architecture/layers.properties`. Cycles fail closed.
3. **One owner per responsibility.** Every Java package and tool directory is registered once in
   `docs/architecture/responsibilities.properties`. Filler names (`util`, `misc`, `helpers`,
   `common`, ...) are rejected. Split packages are listed as debt that only shrinks.
4. **Ratchets only move one way.** Counts in `quality/` and `docs/architecture/ratchets.properties`
   (frozen smokes, lint suppressions, duplicated method bodies, duplicated patterns) only fall;
   coverage floors only rise. Lower a count in the same change that removes the debt.
5. **Smallest complete change.** Add an abstraction or dependency only when it creates a real
   boundary. Missing tools, missing evidence and unresolved checks fail closed.
6. **One topic per commit.** Run `java tools/harness/Gate.java install-hooks` once per clone.
   - Subject `type(scope): summary`, at most 72 characters, one topic (no `,` `;` `&` `+` lists),
     no claims such as `complete`, `full`, `all`, `exact`, `identical` or `parity`.
   - At most 30 files with five or more new lines and 1,200 new lines; moves and deletions are free.
   - Changes under `docs/architecture/`, `tools/harness/`, `.githooks/`, `.github/`, `skills/` or to
     this file need an `Architecture-Change: <why>` trailer.
   - Changes under `evidence/` or `smokes/` need an `Evidence-Change: <why>` trailer.
   - The gate audits every commit after the baseline in `docs/architecture/commit-policy.properties`.
7. **Plain words.** Docs say what the code does in short sentences. No hype and no process jargon.
   Every page under `docs/` outside `docs/history/` is listed in `docs/README.md` and starts with
   `title`, `description`, `status` and `since` frontmatter.

## Canonical verification

Before reporting work complete, run from the repository root:

```text
java tools/harness/Gate.java
```

The default gate never starts Minecraft. In order it checks: the consumer contract, evidence PINs,
docs index, responsibilities, commit history, ratchets, harness self-tests, the optimization
catalog, behavior contracts and the functional census, adapter kinds, runtime input descriptors,
recompile defects, game collection type swaps in harness code (`quality/collection-swaps.properties`),
source budgets and quality, smoke runner compilation, module builds, portable adapters, TestKit
release artifacts, Atlas and TestKit surfaces, and the host test suite.

Work that runs the game uses the commands in the [Gate CLI](docs/reference/gate.md). On a shared
workstation give every game JVM an explicit `-Xmx`, run at most two game processes at once, and
keep `WORLDLINE_EXTERNAL_JOBS` at 2 or lower.

## Skills

- `skills/b1-7-3-anti-slop/SKILL.md`: writing rules for Beta 1.7.3 work.
