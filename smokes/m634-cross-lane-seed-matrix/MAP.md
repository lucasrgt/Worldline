<!-- worldline-map-schema=1 -->
<!-- boundary=cross-lane-seed-matrix -->
<!-- nonclaims=arbitrary-seeds,distant-chunks,biome-names,structures,mutable-entities,client-rendering,particles,gui-portability,other-releases -->
<!-- frozen-trace=4fe01cba3dc2b856d005c3e75216930ceeb4084dda85037b666477458e1ebdc3 -->

# M634 behavior map

## Boundary

M634 maps `atlas.scenario.fixed-seed-terrain` to a permanent bounded
cross-lane matrix over three explicit seeds and four explicit nearby
chunks (`0:0`, `-1:0`, `1:1`, `2:-1`). The public observation boundary remains
`worldline.api.RemoteChunkSnapshot#blockAt`.

## Frozen trace

The official dedicated-server oracle produces twelve ordered case censuses.
Each census binds the chunk coordinates, static structural block count, and
complete structural occupancy hash. Fluids, saplings, leaves, flora, fire, and
snow (`6, 8-11, 18, 31, 37-40, 51, 78, 81, 83`) are excluded so merged
Packet51 fluid updates and surface ticks do not affect live snapshots, and
the selected chunks have zero overhanging sand/gravel caves across the three
seeds so startup spawn placement cannot trigger cross-border cascades.

The frozen trace signature is
`4fe01cba3dc2b856d005c3e75216930ceeb4084dda85037b666477458e1ebdc3`.
The frozen semantic signal is
`seeds=3,chunks=4,cases=12,matrix=2f45d0ef0f71e189cceebeed158c5fb4954e1a24867d58dee60490c7eaaacdc4,clients=3,disconnect=clean`.

## Non-claims

This matrix does not claim arbitrary seeds, distant chunks, biome names,
structures, mutable entities, client rendering, particles, GUI portability,
or equivalence outside the official Beta 1.7.3 dedicated-server lane.
