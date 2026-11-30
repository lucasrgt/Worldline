<!-- worldline-map-schema=1 -->
<!-- boundary=client-runtime-equivalence -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=9ecdb53bc59dc9af999a1a60f486efcc8407f46537bc8144518188275a919d43 -->

# M317 behavior map

Frozen expected signature SHA-256: 9ecdb53bc59dc9af999a1a60f486efcc8407f46537bc8144518188275a919d43

The server half sends Packet15 for cobweb item `30` and soul sand item `88`,
observes the resulting Packet53 cells, saves, and verifies `30:0` plus `88:0`
through a fresh login. Its trace explicitly claims placement and persistence
only.

The slowdown half belongs to the controlled client differential.
`B173PhysicsProbe.slowBlocks` builds equivalent air, cobweb, and soul-sand
corridors and calls the mapped Beta 1.7.3 player movement root. The official
oracle calls the corresponding obfuscated root with the same fixture and tick
count. Two mapped and two official processes must produce the same trace.

No Packet13 displacement or Worldline slowdown equation is accepted as the
physics oracle. The four-process client differential freezes `air=1384`,
`web=269`, and `soul=767` after eight ticks in shared physics signature
`c2508b3dfff5f7852ce6b3155c5257ba781482031001cfdd38326b3363a5c014`.
