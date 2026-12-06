<!-- worldline-map-schema=1 -->
<!-- boundary=m131-dual-dimension-session -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=4fbbe9be7e3cd6ab8fbfddd920b11392711702505cfd14044e93128570b457cd -->

# M131 behavior map

One official server hosts two simultaneous clients seeded into dimensions `0`
and `-1`. Packet1's signed dimension byte is retained as typed session state.
Both clients decode chunk `(0,0)`; Overworld skylight is positive while Nether
skylight is zero and its structural terrain (excluding fluids, mushrooms, and
fire) matches M130.

A production-path byte fixture feeds Packet9 `0→-1` to an inbound channel with
one decoded chunk and requires the old-dimension cache to fall from one to zero.

Determinism: the structural hash leaves out fluids (10, 11), mushrooms (39, 40)
and fire (51), whose cells change with ticks (fire age metadata changes every
tick). Reading chunk (0,0) by coordinates and leaving out gravel was tried and
rejected: it changes the frozen hash, which covers the first chunk the server
sends.

The Nether chunk's structural cells still followed the unseeded first spawn: one qualify saw
netherrack 17300 instead of 17301 (one netherrack cell replaced by a lava spring), as in m130,
because `ChunkProviderHell.populate` does not reseed `hellRNG` and the spawn area loaded first
shifts from run to run. `B173LevelDatSpawn.seed` pins `world/level.dat` spawn to `(24, 64, 0)`
before boot, as in m130, m133 and m134; the frozen signal is reproduced unchanged.

Frozen semantic SHA-256:
`4fbbe9be7e3cd6ab8fbfddd920b11392711702505cfd14044e93128570b457cd`.
