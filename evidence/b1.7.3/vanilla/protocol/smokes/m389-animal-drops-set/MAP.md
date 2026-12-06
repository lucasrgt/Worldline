<!-- worldline-map-schema=1 -->
<!-- boundary=m389-animal-drops-set -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=5067337af7a11e0c12103e178a4918252972ddc05ab23c5d9de99121e698a92d -->

# M389 behavior map

The fixture raises an isolated `7×7` grass platform and places two default
mob spawners `52:0`. After a clean save the region NBT `EntityId` values are
rewritten from `Pig` to `Cow` then `Chicken`. Packet7 with diamond sword
`276` kills Packet24 type `92` and type `93`. Packet21 must include leather
item `334` and feather item `288`. A bounded retry covers vanilla
`nextInt(3)` zero-drop outcomes without freezing drop count or coordinates.

This map does not re-qualify M149 pig death or M150 pork `319`. It does not
claim cooked drops, XP, breeding, milk, or hostile loot.

Determinism: the drop counts are vanilla RNG (EntityLiving.dropFewItems rolls
nextInt(3), so a kill drops nothing with p = 1/3). The cap is a retry budget,
not a measured value: each completed kill is checked exactly (Packet38 status 3
for the tracked entity, then Packet21 of the expected item), and with two
species 20 kills each is the smallest bound with 2 x (1/3)^20 = 5.7e-10 below
1e-9. The actor follows the mob from its movement packets instead of its spawn
position.

Frozen trace:

```text
v1|server=official-b1.7.3|seed=17320110707|fixture=raised-7x7-grass-platform+cow-spawner52+chicken-spawner52|cause=official-diamond-sword-packet7|wire=packet24-type92+packet24-type93+packet38-status3+packet29+packet21-leather334+packet21-feather288|oracle=cow-leather-and-chicken-feather-drops|column=17,platform=7x7-48grass,cow=4:72:4:52:0,chicken=5:72:4:52:0,mobs=type92+type93,death=packet7-sword276+packet38-status3+packet29,drops=packet21-334+packet21-288,kills<=20,clients=1,disconnect=clean
```

Frozen semantic SHA-256:
`5067337af7a11e0c12103e178a4918252972ddc05ab23c5d9de99121e698a92d`.
