<!-- worldline-map-schema=1 -->
<!-- boundary=m444-remaining-mob-drops-rest -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=ce04cd284361f07c03f745683492de3c9fbe008fbebf6ba8eaa27d2b048e12cf -->

# M444 behavior map

The fixture raises an isolated `7×7` grass platform and places two default
mob spawners `52:0`. After a clean save the first region NBT `EntityId` is
rewritten from `Pig` to `Sheep`; the second stays `Pig`. Packet7 with
diamond sword `276` kills Packet24 type `90` and type `91`. Packet21 must
include pork item `319` and undyed wool `35:0`. A bounded retry covers
vanilla `nextInt(3)` zero-drop outcomes without freezing drop count or
coordinates.

This map does not re-qualify M149 pig death, M150 pork `319` as a single
drop, M316/M406 living-sheep shears, M388 zombie feather `288` / skeleton
arrow `262`, M389 cow leather `334` / chicken feather `288`, M409 spider
string `287`, or M411 pigman cooked pork `320`. Zombie loot in Beta 1.7.3
is feather `288`, not rotten flesh. It does not claim cooked drops, XP,
breeding, or remaining creeper/ghast/slime loot.

Determinism: the drop count is vanilla RNG (EntityLiving.dropFewItems rolls
nextInt(3), so a kill drops nothing with p = 1/3). The cap is a retry budget,
not a measured value: each completed kill is checked exactly (Packet38 status 3
for the tracked entity, then Packet21 of the expected item), and 19 kills is the
smallest bound with (1/3)^19 = 8.6e-10 below 1e-9. An unsheared sheep always
drops one wool, so only the pork loop can repeat; the earlier proposal of 20 was
one more than needed.

Frozen trace:

```text
v1|server=official-b1.7.3|seed=17320110707|fixture=raised-7x7-grass-platform+sheep-spawner52+pig-spawner52|cause=nbt-entityid-sheep+default-pig+official-diamond-sword-packet7|wire=packet24-type90+packet24-type91+packet38-status3+packet29+packet21-pork319+packet21-wool35:0|oracle=pig-pork-and-sheep-wool-death-drops-not-m388-zombie-feather|column=17,platform=7x7-48grass,sheep=4:72:4:52:0,pig=5:72:4:52:0,mobs=type90+type91,death=packet7-sword276+packet38-status3+packet29,drops=packet21-319+packet21-35:0,kills<=19,clients=1,disconnect=clean
```

Frozen semantic SHA-256:
`ce04cd284361f07c03f745683492de3c9fbe008fbebf6ba8eaa27d2b048e12cf`.
