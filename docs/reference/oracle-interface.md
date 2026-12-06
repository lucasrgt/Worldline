---
title: Oracle interface
description: The paths, keys and formats external consumers may rely on, and how they change.
status: stable
since: 2.0
---

# Oracle interface

Consumers such as Lazuli read Worldline's evidence directly from a checkout. Everything on this
page is a contract: it changes only with a version bump of the format concerned and a paired change
in every known consumer. `docs/architecture/oracle-consumers.properties` lists the parts Lazuli uses
today, and the gate fails when any of them disappears.

## Repository root

A Worldline root is any directory that contains `evidence/b1.7.3/vanilla/protocol/smokes/`.

## Smoke descriptors

`evidence/b1.7.3/vanilla/protocol/smokes/<id>/smoke.properties` is a Java `.properties` file. These keys are frozen for every
listed smoke: `id`, `seed`, `expected.signal`, `expected.signature`, and for
`m111-fixed-seed-terrain` also `expected.solid`, `expected.nonair`, `expected.terrain.sha256` and
`expected.surface.sha256`. `expected.signal` is a comma-separated list of `field=value` pairs.

Published files, read by name next to the descriptor:

- `evidence/b1.7.3/vanilla/protocol/smokes/m176-sign/MAP.md`
- `evidence/b1.7.3/vanilla/protocol/smokes/controlled-client-tick/movement-trace.txt`

## Functional census

`behavior/functional-census/` keeps its layout. `claims.tsv` columns are `claim_id`, `layer`,
`subject_id`, `template_id`, `applicability`, `status`, `oracle`, `evidence_id`, `signature`,
`automation_surface`. Every `evidence_id` names an existing smoke.

## Lockstep

`evidence/b1.7.3/vanilla/server-simulation/<name>.script` and `<name>.sha256` stay at these paths, with
`<name>.trace` published beside them when committed. Scripts start with `lockstep-script 1` and
traces with `lockstep-trace 1`; the first line names the format version. Published names are
`m1-world` and `m2-inputs`.

Pending paired change: the manifest names these cases `server-simulation/world-only` and
`server-simulation/generated-inputs`. The files move under `evidence/` only after Lazuli's
`lockstep.rs` reads the manifest.

## Evidence manifest and PINs

`evidence/manifest.properties` and the PINs it names follow [evidence](evidence.md). Consumers
should compare `official.*.sha256` with their local JARs and refuse to compare on a mismatch.

## Official JARs

The JARs stay at `local/artifacts/minecraft-b1.7.3-client.jar` and
`local/artifacts/minecraft-b1.7.3-server.jar`, verified against
`artifacts/minecraft-b1.7.3-{client,server}.properties`. They are never committed.

## Provenance tokens

A consumer cites evidence as `Evidence: worldline:<smoke-id>` or `census:<path under
behavior/functional-census>`. Both must resolve to an existing file.
