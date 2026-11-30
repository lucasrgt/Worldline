---
title: Evidence policy
description: What counts as evidence, what may be claimed from it, and how it changes.
status: stable
since: 2.0
---

# Evidence policy

1. **The official JARs are the only truth.** Decompiled or mapped code explains behavior but never
   proves it.
2. **Evidence is frozen output.** A trace, digest, signal or schema produced by the official twin
   and matched by every twin. Hand-written expectations are not evidence.
3. **One PIN per entry.** Every (variant, domain) entry has one PIN binding the content hash of its
   evidence and the official JAR hashes. The gate fails on any drift.
4. **Changes are reviewed.** An evidence change is its own commit with an `Evidence-Change:`
   trailer that says why. Coverage floors only grow; the frozen scenario count only shrinks
   through a reviewed removal.
5. **No binaries.** Official JARs, mod JARs, loader archives and decompiled sources stay in the
   ignored `local/` tree. The gate fails on any tracked `.jar`, `.zip`, `.class` or `.litemod`.

## Claims vocabulary

| Word | Allowed when |
| --- | --- |
| *matches* | All twins produce the same output for this input |
| *covers* | A coverage metric in the PIN says how much of the JAR ran |
| *native-era* | A mod ran on its real loader inside the official JAR |
| *loader-neutral* | A loader with no content mods leaves vanilla evidence unchanged |

Never write *identical*, *exact* or *parity* about a combination the official game never ran,
such as a mod on a different loader or game version.
