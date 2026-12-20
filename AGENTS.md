# Worldline repository rules

Every repository artifact (code, docs, commit messages) is written in English.

## Evidence

1. **The official JARs are the oracle.** The official Minecraft Beta 1.7.3 and 1.2.5 client and
   dedicated-server JARs decide behavior. Decompiled or mapped code explains it, never proves it.
2. **Evidence is frozen twin output.** Output is frozen only when the official JAR and the
   RetroMCP recompile agree on every run ([twins](docs/concepts/twins.md),
   [evidence policy](docs/concepts/evidence-policy.md)). Verify-fast confirms a frozen hash; it
   never creates or reseals evidence.
3. **One PIN per (game, variant, domain)** under `evidence/<game>/<variant>/<domain>/`, binding
   the evidence hash and the official JAR hashes. Domains are listed in
   [evidence domains](docs/reference/domains.md); mods are variants, never domains.
4. **Consumers come first.** Never remove or rename anything listed in
   `gate/architecture/oracle-consumers.properties` without a paired consumer change.
5. **Legal boundary.** Never commit official JARs, assets, decompiled sources, mod JARs, loader
   archives or AppCDS archives. They live in the ignored `local/` tree. The gate fails on any
   tracked `.jar`, `.zip`, `.class`, `.litemod` or `.jsa`.

## Code

1. **File ceilings (tokei code lines):** 250 for product modules, 300 for harness and verification
   code, 150 for adapters. Smoke scenarios are limited to 150 executable statements; overages in
   `gate/quality/smoke-statement-debt.properties` only shrink. Product logic never moves into tests or
   harness code to dodge a ceiling.
2. **Module order.** Modules depend only on modules declared before them in
   `gate/architecture/layers.properties`.
3. **One owner per responsibility.** Every Java package and tool directory is registered once in
   `gate/architecture/responsibilities.properties`. Filler names (`util`, `misc`, `helpers`,
   `common`, ...) are rejected.
4. **Ratchets only move one way.** Counts in `gate/quality/` and `gate/architecture/ratchets.properties`
   only fall and coverage floors only rise. Lower a count in the change that removes the debt.
5. **Smallest complete change.** Add an abstraction or dependency only for a real boundary.
   Missing tools, evidence and checks fail closed.

## Commits

Run `java gate/Gate.java install-hooks` once per clone.

- Subject `type(scope): summary`, at most 72 characters, one topic (no `,` `;` `&` `+` lists),
  no claims such as `complete`, `full`, `all`, `exact`, `identical` or `parity`.
- No `Co-Authored-By:` trailer and no text `generated with` anywhere in the message (the match
  ignores case and also hits `regenerated with`). The `commit-msg` hook, the gate's history audit
  and the CI job `attribution` reject them.
- At most 30 files with five or more new lines and 1,200 new lines; moves and deletions are free.
- Changes to the gate and its policies need an `Architecture-Change: <why>` trailer: anything under
  `gate/`, `oracles/harness/`, `.githooks/` or `.github/`, and this file. Oracle recorders, scripts,
  scenario sources and census tools do not, so `git log --grep=Architecture-Change` lists the
  changes of rules.
- Changes under `evidence/` need an `Evidence-Change: <why>` trailer.
- The reason of a trailer has at least 20 characters.
- The gate audits every commit after the baseline in `gate/architecture/commit-policy.properties`.

## Docs

Docs say what the code does in short sentences, with no hype and no progress vocabulary. Every
page under `docs/` outside `docs/history/` is listed in `docs/README.md`, and every page in
`docs/reference/`, `docs/concepts/` and `docs/guides/` starts with `title`, `description`,
`status` (`stable` or `draft`) and `since` frontmatter.

## Verification

Run `java gate/Gate.java` before reporting work complete. It never starts the game; its
steps are listed in the [Gate CLI](docs/reference/gate.md). Commands that run the game are there
too. On a shared workstation give every game JVM an explicit `-Xmx`, run at most two game
processes at once, and keep `WORLDLINE_EXTERNAL_JOBS` at 2 or lower.
