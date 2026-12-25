<!-- worldline-map-schema=1 -->
<!-- boundary=m364-light-opacity-set -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=8a25bf4bd6d232a9116cd2e953a2b62d9521cf8cd5bc6f25d2eb9940aad242ef -->

# M364 behavior map

The M196 raised stone column hosts three official translucent cells in
one session. Packet15 places glass item `20` on a west pad, ice item
`79` on an east pad, and oak log item `17` on the north face so leaves
item `18` persist as `18:8` on that log. A first leaf hangs from the west
pad. A clean save plus fresh login
decodes Packet51 sky-light and block-light nibbles at those three cells.

The three sky-light samples must be pairwise distinct. That compound is
not M112's untouched planes and not M196, M193, or M209 place-only.

This map does not re-qualify glass placement without light (M196), ice
placement without light (M193), or leaves placement without light
(M209). Headless `B173WireClient` only.

Determinism: `BlockLeaves.updateTick` takes the 8 from a leaf that has a log in
reach, and random ticks run only in the chunks around a player. The state
`18:8` is therefore asked where no tick can come before it: of the server's
answer to a first leaf on the west pad, and of the region file for the second leaf,
placed last by a player who leaves with the placement. The fresh login, whose
player brings the ticks back, checks the leaf and its wood type.

Frozen trace:

```text
v1|server=official-b1.7.3|seed=17320110707|fixture=raised-stone+glass20+oak17+leaves18+ice79|cause=packet15-item20+packet15-item18+packet15-item79|wire=packet53-glass20:0+packet53-leaves18:8+packet53-ice79:0|oracle=saved-chunk-leaves18:8+fresh-login-packet51-distinct-sky-light|column=17,support=4:71:4:1:0,west=3:71:4:1:0,glass=3:72:4:20:0:sky15:block0,east=5:71:4:1:0,ice=5:72:4:79:0:sky12:block0,log=4:71:3:17:0,leaves=4:72:3:18:8:sky14:block0,answer=2:71:4:18:8,persisted=true,clients=2,disconnect=clean
```

Frozen semantic SHA-256:
`8a25bf4bd6d232a9116cd2e953a2b62d9521cf8cd5bc6f25d2eb9940aad242ef`.
