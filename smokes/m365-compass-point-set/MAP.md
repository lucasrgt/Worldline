<!-- worldline-map-schema=1 -->
<!-- boundary=client-runtime-equivalence -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=53d1356233b3081e488228ef51b724d849d2d5ba2e88ac336d1629bcd8835071 -->

# M365 behavior map

Frozen expected signature SHA-256: 53d1356233b3081e488228ef51b724d849d2d5ba2e88ac336d1629bcd8835071

The server half seeds compass item `345`, Packet16-selects it, reads
`level.dat` `SpawnX/Y/Z`, observes two distinct player cells, saves, and proves
the item plus fixture through a fresh login. Its trace claims only server spawn
data, held-item state, positions, and persistence.

The needle half uses a separate client differential through actual mapped and
official `TextureCompassFX` execution. Two fresh mapped and two fresh official
processes cross east/west spawn positions with yaw `0` and `180`; smoothing
state and the complete pixel digest agree for all four arms.

The client half is frozen by shared physics signature
`c2508b3dfff5f7852ce6b3155c5257ba781482031001cfdd38326b3363a5c014`.
Compass crafting, clock behavior, map use, GUI behavior, and Nether spin are
excluded.
