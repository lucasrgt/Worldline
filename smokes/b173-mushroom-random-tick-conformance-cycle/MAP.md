<!-- worldline-map-schema=1 -->
<!-- boundary=b173-mushroom-random-tick-conformance-cycle -->
<!-- nonclaims=native-render,giant-mushroom-growth,bone-meal,stew,exact-rng-window,exact-spread-coordinate -->
<!-- frozen-trace=784715314f559b51eb4019e85414218428a178954aa95e683385c2047c68cb7d -->

# Beta 1.7.3 mushroom random-tick conformance

Brown mushroom `39` and red mushroom `40` execute the same public five-claim family in separate
fresh official-server worlds. Fifty-three gameplay-placed sources across four decks per species establish the singleton
metadata-zero domain, passable center-path collision, and unchanged block/sky light at a controlled
nonzero probe beneath a gameplay-authored roof.

The ordinary native scheduler then receives at most eighty 1150-tick observation windows. At least
one valid stone-backed target must transition from air to the same mushroom species, while air
above the glass control remains air. Equatable evidence records the bounded transition but excludes
the successful window and coordinate. Finally, breaking the exact stone beneath the controlled edge probe
must remove that source, and both the normalized spread result and final absence cross fresh login.

This boundary closes ten Functional Census claims as one coherent random-tick conformance
subsystem. It does not claim native rendering, giant mushrooms, bone meal, stew, or one RNG draw.

Determinism: mushroom spread is a vanilla random tick (BlockMushroom:
nextInt(100), then a 1/9 offset and dy = 0 with p = 1/2, about 1/1800 per same-
level source-target pair). The four decks give 181 valid pairs per row, a rate
of 2.455e-4 per server tick, so 80 windows of 1150 ticks miss with p = 1.6e-10
per row. The child budget is 7200 s so that both rows fit the combined wait; the
earlier 40x400 windows (p of about 0.12 per row) and the 80x600 proposal
(2.9e-6) were below that bound. The spread outcome checked per row is unchanged.

The place handler sends the clicked and target Packet53 before the Packet103 that replaces the
held stack, so a placement's block can be observed while the slot still shows the stack the
client sent. One qualify read slot 41 right after the last red mushroom appeared and saw the
stale stack, although the saved player held none. `B173BlockRandomTickSpreadDriver` now waits up
to 20 ticks for that Packet103 after each placement. The expected empty slot is unchanged.

Expected signal: `provider=b1.7.3-server-mushroom-random-tick,family=mushroom-random-tick-conformance,rows=2,passed=2,claims=10,bounded-windows=80x1150,winning-window=excluded,control=invalid-support-air,reload=FRESH_LOGINx2,evidence=2cd163c6a5f8b5dfc885283ec942d94e7ba9d1cd3f5ef57b35d24a565c1aa470,isolation=2-fresh-worlds`.

Expected trace: `v1|server=official-b1.7.3|seed=17320110707|provider=b1.7.3-server-mushroom-random-tick|family=mushroom-random-tick-conformance|rows=brown-mushroom-random-tick-conformance,red-mushroom-random-tick-conformance|actions=place+physical-probes+bounded-random-ticks+remove-support+reload|oracle=canonical-public-block-random-tick-spread-evidence|evidence=2cd163c6a5f8b5dfc885283ec942d94e7ba9d1cd3f5ef57b35d24a565c1aa470`.

Frozen semantic SHA-256: `784715314f559b51eb4019e85414218428a178954aa95e683385c2047c68cb7d`.
