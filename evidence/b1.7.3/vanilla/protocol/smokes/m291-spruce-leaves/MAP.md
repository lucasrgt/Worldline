<!-- worldline-map-schema=1 -->
<!-- boundary=m291-spruce-leaves -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=56398ce42609441cae78c44ed7ac32e6272509d857a39efeda1a082241550053 -->

# M291 behavior map

Packet15 places spruce log item `17` damage `1` on the east face of a
raised stone column, then Packet15 places leaves item `18` damage `1` on
the top face. The official server writes spruce leaf `18:9` beside spruce
log `17:1`. That exact leaf cell is in the saved region file, and a fresh login
reads it back.

This map is distinct from M209 oak leaves `18:8`. It does not claim
decay-without-log as the hashed success path, birch leaves, or shear
drops.

Determinism: `BlockLeaves.updateTick` takes the 8 from a leaf that has a log in
reach, and random ticks run only in the chunks around a player. The state
`18:9` is therefore asked where no tick can come before it: of the server's
answer to a first leaf on the log, and of the region file for the second leaf,
placed last by a player who leaves with the placement. The fresh login, whose
player brings the ticks back, checks the leaf and its wood type.

Frozen trace:

```text
v1|server=official-b1.7.3|seed=17320110707|fixture=raised-stone+spruce17:1+leaves18:1|cause=packet15-item18:1|wire=packet53-leaves18:9|oracle=live-block18:9+saved-chunk18:9+fresh-login|column=17,support=4:71:4:1:0,log=5:71:4:17:1,leaves=4:72:4:18:9,answer=5:72:4:18:9,persisted=true,clients=2,disconnect=clean
```

Frozen semantic SHA-256:
`56398ce42609441cae78c44ed7ac32e6272509d857a39efeda1a082241550053`.
