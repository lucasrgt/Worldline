---
title: Lint knowledge export
description: Static b1.7.3 knowledge format exported by census/lint-export for downstream mod linters.
status: stable
since: 2.0
---

# Lint knowledge export

`census/lint-export/` exports a deterministic, line-oriented `lint-knowledge 1` file that lets an external linter validate Beta 1.7.3 mods offline without bundling Worldline JARs or non-free mappings.

## What goes into an export

Every record in `lint-knowledge 1` comes from one of these sources under clean terms:

- **Official Beta 1.7.3 JARs**: class, field, and method declarations, inheritance edges, and JVMS access flags read from `local/artifacts/minecraft-b1.7.3-client.jar` and `local/artifacts/minecraft-b1.7.3-server.jar` to compute client, server, and shared availability.
- **CC0-1.0 mapping tables**: Ornithe `calamus-intermediary-gen2` (`b1.7.3`), Ornithe `feather-gen2` (`b1.7.3`), and Babric `intermediary` (`b1.7.3`, verified `CC0-1.0` upstream).
- **Neutral hook taxonomy**: `event`, `call`, and `behavior` signatures extracted from [contracts/hooks/surface.idl](../../contracts/hooks/surface.idl) with census provenance stripped.
- **Unreachable bytecode ledger**: `class`, `method`, and `handler` targets read from `census/unreachable/unreachable.tsv` using only obfuscated targets, dead-branch counts, and static proof tags.
- **Worldline case references**: curated case identifiers pointing to frozen evidence scripts and Pack Doctor probe suites.

Mappings derived from MCP or RetroMCP are excluded.

## Running the exporter

```bash
export PATH="$HOME/.local/share/jdk/jdk-21.0.13+9/bin:$PATH"

# Verify deterministic double export and clean-source checks
java -Xmx1g census/lint-export/LintExport.java --test

# Write lint-knowledge 1 to an output path
java -Xmx1g census/lint-export/LintExport.java --out path/to/lint-knowledge-1.lk1
```

Pass `--commit <sha>` to pin a specific Worldline commit metadata line instead of reading `HEAD`.

## Format lint-knowledge 1

Schema: [`contracts/formats/lint-knowledge.format`](../../contracts/formats/lint-knowledge.format).

Lines use single ASCII space delimiters with `-` for absent values:

- `meta <key> <value>`: era (`b1.7.3`), `worldline-commit`, and SHA-256 digests of the five input archives (`client-jar-sha256`, `server-jar-sha256`, `calamus-sha256`, `feather-sha256`, `babric-sha256`).
- `c <side> <client_obf> <server_obf> <calamus> <babric> <feather> <super_client> <super_server> <interfaces> <flags>`: one class entry (`side` is `both`, `client`, or `server`).
- `f <side> <owner> <client_obf> <server_obf> <desc> <calamus> <babric> <feather> <flags>`: one field declaration correlated across client and server official JARs.
- `m <side> <owner> <client_obf> <server_obf> <desc> <calamus> <babric> <feather> <flags>`: one method declaration, walking superclasses and interfaces so overrides resolve to inherited intermediary names.
- `hook <kind> <name> <ret>`: neutral `event`, `call`, or `behavior` hook from `surface.idl`.
- `unreach <side> <kind> <target> <calamus> <dead_methods> <dead_branches> <proof>`: RTA or constant-folded unreachable `class`, `method`, or `handler`.
- `ref <case_id> <domain> <evidence> <summary>`: verified Worldline evidence case identifier.
