<!-- worldline-map-schema=1 -->
<!-- boundary=cross-lane-seed-matrix -->
<!-- nonclaims=arbitrary-seeds,distant-chunks,biome-names,structures,mutable-entities,client-rendering,particles,gui-portability,other-releases -->
<!-- frozen-trace=e7e55219d0ff2afc770f220ab309cf77ad0b0ed92928b5dd5342ed7494e79576 -->

# M634 behavior map

## Boundary

M634 maps `atlas.scenario.fixed-seed-terrain` to a permanent bounded
cross-lane matrix over three explicit seeds and four explicit neighboring
chunks. The public observation boundary remains
`worldline.api.RemoteChunkSnapshot#blockAt`.

## Frozen trace

The official dedicated-server oracle produces twelve ordered case censuses.
Each census binds the chunk coordinates, non-air count, and complete solid
occupancy hash. Their aggregate SHA-256 is the equatable matrix observation
compared by the Windows/Linux lane seal. Mutable surface decoration is outside
the contract because the discovery replicas proved it can vary independently
of solid occupancy.

The frozen trace signature is
`e7e55219d0ff2afc770f220ab309cf77ad0b0ed92928b5dd5342ed7494e79576`.
The frozen semantic signal is
`seeds=3,chunks=4,cases=12,matrix=039f511b488c31222763131a9d01ba5bf4e93b2269cfce25990725432f6251d0,clients=3,disconnect=clean`.

## Non-claims

This matrix does not claim arbitrary seeds, distant chunks, biome names,
structures, mutable entities, client rendering, particles, GUI portability,
or equivalence outside the official Beta 1.7.3 dedicated-server lane.

Determinism: each case hashes only cells that no tick changes. It leaves out
fluids, logs, leaves, plants, fire, snow, ice, cactus and reeds, projects sand
and gravel to the cell where they would land, and takes the occupancy only after
two equal snapshots 15 ticks apart. The nonair count is the count of those tick-
stable solid cells. This is the Prompt 30 resolution, frozen from two identical
official runs. The Prompt 52 version was rejected: it swapped in other chunks
and still hashed ice and logs, which water freezing and lava fire change.
