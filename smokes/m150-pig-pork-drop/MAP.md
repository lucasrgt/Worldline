<!-- worldline-map-schema=1 -->
<!-- boundary=m150-pig-pork-drop -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=ca69eaf97d2488e0b371cb77e5bf3012883de9ae272057cf19d7206e3fcd01b3 -->

# M150 behavior map

One official default spawner creates a pig identity shared by two peers. After
the adapter-owned identity records a nonzero horizontal Packet31/33/34
transition, the actor sends Packet7 without a caller-supplied entity id. Both
peers observe Packet38 status 3, Packet29 destroy and at least one Packet21
raw porkchop `319`.

Determinism: the drop count is vanilla RNG (EntityLiving.dropFewItems rolls
nextInt(3), so a kill drops nothing with p = 1/3). The cap is a retry budget,
not a measured value: each completed kill is checked exactly (Packet38 status 3
for the tracked entity, then Packet21 of the expected item), and 19 kills is the
smallest bound with (1/3)^19 = 8.6e-10 below 1e-9. The actor follows the mob
from its movement packets instead of its spawn position. `B173PigBehavior.keepAlive`
sends zero-op Packet0 keepalives on `observer` during the multi-kill loop so
`TileEntityMobSpawner` cooldowns above 30s (`600..800` ticks) cannot hit
`SocketTimeoutException` while `observer` waits on `actor`.

Frozen trace:

```text
v1|server=official-b1.7.3|seed=17320110707|fixture=raised-7x7-grass-platform+default-spawner52|cause=official-diamond-sword-packet7|wire=packet38-status3+packet29+packet21-pork319|oracle=two-peer-identical-observed-pork-drop|column=17,platform=7x7-48grass,spawner=52:0,mob=type90+shared-id,movement=observed-horizontal,death=observed-packet7+packet38-status3+packet29,drop=pork319+packet21+shared-id,kills<=19,clients=2,disconnect=clean
```

Frozen semantic SHA-256:
`ca69eaf97d2488e0b371cb77e5bf3012883de9ae272057cf19d7206e3fcd01b3`.
