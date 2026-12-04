<!-- worldline-map-schema=1 -->
<!-- boundary=m411-zombie-pigman-set -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=0f8b7ef5e22eddb772777c31709d2ac58ba8432edc95eab221753afc622683b3 -->

# M411 behavior map

Official server symbols:

- `ga` (`EntityList`) maps `pi` (`EntityPigZombie`) to name `PigZombie` and
  Packet24 type `57`.
- `pi.j` returns `ej.ap.bf`, the shifted index of `porkchopCooked`. Item
  constructor `bipush 64` is legacy id `320`. This is cooked porkchop, not
  later gold nuggets `371`.
- `pi.d` (`getCanSpawnHere`) requires difficulty `> 0`, a clear AABB, and no
  liquid. It does not require darkness, so a Nether spawner can emit type
  `57` without midnight.
- Region rewrite targets `world/DIM-1/region`, not Overworld `world/region`.

A dimension `-1` login places default spawner `52` on netherrack `87`. After
save, `EntityId Pig` becomes `PigZombie`. Packet7 diamond sword `276` kills
the Packet24 identity; Packet21 must include cooked pork `320`.

This map does not claim Overworld pigmen, gold-sword rare drops, anger
spread radius, XP, or M388 zombie/skeleton loot.

Determinism: the drop count is vanilla RNG (EntityLiving.dropFewItems rolls
nextInt(3), so a kill drops nothing with p = 1/3). The cap is a retry budget,
not a measured value: each completed kill is checked exactly (Packet38 status 3
for the tracked entity, then Packet21 of the expected item), and 19 kills is the
smallest bound with (1/3)^19 = 8.6e-10 below 1e-9. The actor follows the mob
from its movement packets instead of its spawn position.

Frozen trace:

```text
v1|server=official-b1.7.3|seed=17320110707|profile=allow-nether-true|entry=prelogin-player-nbt-dimension-minus-one+item52+item276|fixture=nether-netherrack87+spawner52|cause=nbt-entityid-pigzombie+diamond-sword-packet7|wire=packet24-type57+packet38-status3+packet29+packet21-320|oracle=nether-pigzombie57-cooked-pork-320-not-m388-zombie-feather|dimension=-1,netherrack=positive,spawner=8:9:3:52:0,entityid=PigZombie,mob=type57,sword=276,drop=packet21-320,kills<=19,clients=2,disconnect=clean
```

Frozen semantic SHA-256:
`0f8b7ef5e22eddb772777c31709d2ac58ba8432edc95eab221753afc622683b3`.
