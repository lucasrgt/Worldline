---
title: Mods
description: How mods are evidenced as variants of each domain, and what may be claimed about them.
status: stable
since: 2.0
---

# Mods

Mods are a variant axis, not a domain. Every domain can be evidenced for `vanilla` and for a
loader plus mod set such as `modloadermp+probe`.

## Native-era evidence

A mod is evidenced the way the official game ran it: the official JAR, the mod's real loader and
the mod JAR, recorded by the domain's recorder. Lazuli runs the same input through its bridge and
compares against that trace. A loader with no content mods is evidenced first; its evidence must
equal vanilla (*loader-neutral*).

## Crossplay

The protocol domain extends to mod packets: ModLoaderMP `0xE6` and StationAPI `0xFE` are
recorded from the real loaders. Lazuli's `0xFA` extension is Lazuli-only and must never be sent to
a peer that did not negotiate it.

## Cross-era combinations

A mod on a loader or game version it never shipped for has no original truth. Such a combination
rests on the native-era evidence of each mod plus a written bridge contract on the consumer's side.
It is never called identical, exact or at parity.

## Pins and binaries

A variant PIN lists the official JAR hash, each loader archive hash, each mod JAR hash and the
hash of the mod configuration. Both sides refuse to compare when a local hash differs. Mod and
loader binaries are supplied by the user, verified by descriptors, and never committed.
First-party probe mods are the exception: their source is committed and built reproducibly.

The [mods plan of 2.0](../history/2.0/mods-plan.md) keeps the decisions and the steps that were left.
