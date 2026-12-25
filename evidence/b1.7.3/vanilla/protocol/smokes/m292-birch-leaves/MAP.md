<!-- worldline-map-schema=1 -->
<!-- boundary=m292-birch-leaves -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=c34ee13cbb9d2832d6358a000badfb0adb3fbfe0740fa511edae2e3425a9a20c -->

# M292 behavior map

Packet15 places oak log item `17` on the east face of a raised stone
column, then Packet15 places birch leaves item `18` damage `2` on the
top face. The official server writes leaf `18:10` beside log `17:0`.
That exact birch leaf cell is in the saved region file, and a fresh login
reads it back.

This map is distinct from oak `18:8` and spruce `18:9`. It does not
claim decay-without-log as the hashed success path or shear drops.

Determinism: `BlockLeaves.updateTick` takes the 8 from a leaf that has a log in
reach, and random ticks run only in the chunks around a player. The state
`18:10` is therefore asked where no tick can come before it: of the server's
answer to a first leaf on the log, and of the region file for the second leaf,
placed last by a player who leaves with the placement. The fresh login, whose
player brings the ticks back, checks the leaf and its wood type.

Frozen trace:

```text
v1|server=official-b1.7.3|seed=17320110707|fixture=raised-stone+oak17+leaves18:2|cause=packet15-item18:2|wire=packet53-leaves18:10|oracle=live-block18:10+saved-chunk18:10+fresh-login|column=17,support=4:71:4:1:0,log=5:71:4:17:0,leaves=4:72:4:18:10,answer=5:72:4:18:10,persisted=true,clients=2,disconnect=clean
```

Frozen semantic SHA-256:
`c34ee13cbb9d2832d6358a000badfb0adb3fbfe0740fa511edae2e3425a9a20c`.
