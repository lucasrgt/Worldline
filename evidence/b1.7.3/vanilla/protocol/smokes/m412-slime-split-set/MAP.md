<!-- worldline-map-schema=1 -->
<!-- boundary=m412-slime-split-set -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=a0783da981b9e2b715f900e0a1a95358fbe15053f0d62d79b7d832fb2fca4502 -->

# M412 behavior map

Seed `17320110707` slime chunk `-2,-2` is entered below `y=16`. A default
mob spawner `52:0` is placed in that cave and the saved MobSpawner
`EntityId` is rewritten from `Pig` to `Slime`. Official `spawn-monsters=true`
lets EntitySlime `getCanSpawnHere` succeed at `y<16`. A Packet24 type `55`
parent is killed with Packet7 wooden sword `268`. The SET is the parent
Packet38 status 3 plus Packet29 destroy together with at least one child
Packet24 type `55`, not a single spawn. Tiny slimes may drop slimeball
`341`; that drop is not frozen. Full diamond armor is seeded through player
NBT so repeated bounded kills cannot terminate the actor between health checks.

This map does not claim M363 zombie/skeleton identities, M388 hostile drops,
XP, or other hostile types.

Determinism: a spawner slime has size 1, 2 or 4 (1 << nextInt(3)) and health
size x size. EntitySlime.setEntityDead spawns four half-size children only when
a slime larger than size 1 dies at exactly zero health, so the weapon decides
whether a split can happen: a diamond sword (10 damage) overkills every size and
never splits, and the earlier passes counted spawner slimes that appeared near
the death. The wooden sword deals 4, which takes size 2 (4 health) and size 4
(16 health, four hits past the hurt window) to exactly zero. Size 1 parents are
the only vanilla variation left, so the cap counts completed kills: 19 kills
miss a larger parent with (1/3)^19 = 8.6e-10. The first larger parent that dies
must give four child Packet24s; a missing split fails instead of being retried.
Hunts whose slime escapes before it dies use the separate 64-hunt budget. The
carved 9x9 chamber lines its floor with translucent glass below the y=16 gravel
pocket to prevent wall/floor suffocation, grounds mining and sword hits so
negative motionY crits do not overkill, and rejects pre-damaged parents before
striking. The scout phase that builds the room runs at Peaceful; the split phase
keeps spawn-monsters=true (Easy), because the official getCanSpawnHere refuses
slimes larger than size 1 at Peaceful.

Frozen trace:

```text
v2|server=official-b1.7.3|seed=17320110707|fixture=slime-chunk-y<16-spawner52|cause=nbt-entityid-slime+wooden-sword-packet7|safety=player-nbt-diamond-armor310+311+312+313|wire=packet24-type55+packet38-status3+packet29+child-packet24-type55|oracle=slime-parent-death-plus-child-spawns|chunk=-2:-2,room=-29:13:-27,spawner=-29:13:-27:52:0,entityid=Slime,lowy=true,mobs=type55,split=parent-death+child-packet24-type55,sword=268,armor=diamond310+311+312+313,kills<=19,clients=3,disconnect=clean
```

Frozen semantic SHA-256:
`a0783da981b9e2b715f900e0a1a95358fbe15053f0d62d79b7d832fb2fca4502`.
