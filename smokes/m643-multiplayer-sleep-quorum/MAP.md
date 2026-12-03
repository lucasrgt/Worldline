<!-- worldline-map-schema=1 -->
<!-- boundary=multiplayer-sleep-quorum -->
<!-- nonclaims=monster-interruption,nether-bed-explosion,bed-spawn-respawn,exact-skip-tick,more-than-two-players,dimension-edges -->
<!-- frozen-trace=a2e754cd061f9b52685efba694a160cb172e23ef5aeb7c5e5374d84d54ee2406 -->

# M643 multiplayer sleep quorum behavior map

The reusable boundary is `worldline.testkit.SleepQuorumFixture#await`. It requires at least two declared sleepers, probes that a solo sleeper keeps the open quorum intact at every bounded tick probe of the hold window, and accepts completion only when the completing action wakes exactly the declared sleeper count. The evidence is equatable over sleeper count, hold window, probe interval, and woken count; wall-clock latency and exact skip ticks are excluded.

On the official Beta 1.7.3 dedicated server the fixture surface raises two deterministic ocean-floor dirt pillars in chunk zero-zero from scanned dirt-under-water foundations at least three blocks apart, then places one valid bed per pillar with an orientation avoiding the other pillar. The action surface sets console night 18000, lets the first player occupy its bed through an empty-hand activation confirmed by Packet17, holds four hundred ticks across fifty-tick probes, and lets the second player occupy the other bed. The observation surface retains Packet17 occupancy coordinates on each sleeper's own channel, the peer's broadcast copy of the first Packet17, occupied-versus-cleared head-half metadata per sleeper's own client, live and fresh-login Overworld Packet4 morning time in the day range (`>= 24000`, `% 24000 < 12000`), and the vanilla `allow-nether=false` `save-all` quirk where `level.dat` `Time` is overwritten last from the unticked Nether `WorldInfo` copy (`18000`); it removes absolute clock values, entity identifiers, orientation metadata, and precise positions. Peer clients observe sleep through the Packet17 broadcast, not bed-block metadata.

The proof uses two fresh official dedicated-server replicas with monsters disabled and no decompiled source, inserted packets, or controlled-runtime replacement. Bounded nonclaims: monster interruption of sleep, bed respawn setting, Nether bed explosion, single-player instant skip, quorums beyond two players, and dimension edge cases are not claimed.

Determinism: the frozen persisted-morning check was wrong for vanilla. With
allow-nether=false the Nether world keeps its own WorldInfo copy at the time-set
value and save-all writes level.dat from it last, so level.dat always holds
18000. Morning is therefore checked on the Packet4 time both sleepers receive
after the wake and the time a fresh login receives, and the smoke requires
level.dat to hold exactly 18000. This takes the Prompt 30 resolution, which is
stricter than the fresh-login-only check of Prompt 52.

Frozen signal: `players=2,beds=2,night=18000,hold<=400ticks,open-quorum=no-skip,completed-quorum=morning,wake=both,morning=packet4-day-range,saved-level-dat=18000,disconnect=clean`.

Frozen SHA-256: `a2e754cd061f9b52685efba694a160cb172e23ef5aeb7c5e5374d84d54ee2406`.
