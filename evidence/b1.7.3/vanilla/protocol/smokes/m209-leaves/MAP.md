<!-- worldline-map-schema=1 -->
<!-- boundary=m209-leaves -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=53ed799cfc0a16499256a3634e58e05b39ad1fb6673d5fbd555d698c14a51db8 -->

# M209 behavior map

Packet15 places oak log item `17` on the east face of a raised stone
column, then Packet15 places leaves item `18` on the top face. The
official server writes leaf `18:8` beside log `17:0`. That exact leaf
cell is in the saved region file, and a fresh login reads it back.

This map does not claim decay-without-log as the hashed success path or
shear drops.

Determinism: `BlockLeaves.updateTick` takes the 8 from a leaf that has a log in
reach, and random ticks run only in the chunks around a player. The state
`18:8` is therefore asked where no tick can come before it: of the server's
answer to a first leaf on the log, and of the region file for the second leaf,
placed last by a player who leaves with the placement. The fresh login, whose
player brings the ticks back, checks the leaf and its wood type.

Frozen trace:

```text
v1|server=official-b1.7.3|seed=17320110707|fixture=raised-stone+oak17+leaves18|cause=packet15-item18|wire=packet53-leaves18:8|oracle=live-block18:8+saved-chunk18:8+fresh-login|column=17,support=4:71:4:1:0,log=5:71:4:17:0,leaves=4:72:4:18:8,answer=5:72:4:18:8,persisted=true,clients=2,disconnect=clean
```

Frozen semantic SHA-256:
`53ed799cfc0a16499256a3634e58e05b39ad1fb6673d5fbd555d698c14a51db8`.
