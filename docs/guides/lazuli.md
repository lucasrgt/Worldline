---
title: How Lazuli consumes the evidence
description: Where Lazuli finds Worldline, what it reads and what to check before changing it.
status: stable
since: 2.0
---

# How Lazuli consumes the evidence

Lazuli, the Rust reimplementation, finds Worldline through `LAZULI_WORLDLINE` or a sibling
checkout that contains `evidence/b1.7.3/vanilla/protocol/smokes/`. Its `lazuli_oracle` crate reads:

- `evidence/b1.7.3/vanilla/protocol/smokes/<id>/smoke.properties` through `Smoke::load(id)`, mostly `expected.signal` fields;
- published files beside a descriptor, such as `evidence/b1.7.3/vanilla/protocol/smokes/m176-sign/MAP.md`;
- lockstep scripts, hashes and traces in `evidence/b1.7.3/vanilla/server-simulation/`;
- census claims in `behavior/functional-census/` through `census:` citations.

Every Lazuli test that claims Beta 1.7.3 behavior cites its evidence as
`Evidence: worldline:<smoke-id>`, and Lazuli's provenance check fails if the cited file is missing.

Before removing or renaming anything a consumer may read, check
`docs/architecture/oracle-consumers.properties`. The gate fails when a listed item disappears.
A change to that file needs a paired change in Lazuli; see the
[oracle interface](../reference/oracle-interface.md).
