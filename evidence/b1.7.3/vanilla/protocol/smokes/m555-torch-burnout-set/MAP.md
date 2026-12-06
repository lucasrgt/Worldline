<!-- worldline-map-schema=1 -->
<!-- boundary=m555-torch-burnout-set -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=6f22ed418d5edf9529dcb0cc0d172587cd975b54648d18b8148146ad8ba03e5c -->

# M555 torch burnout set behavior map

Packet15 places redstone torch item `76` on the north face of an unpowered
raised stone block as lit wall torch `76:4`. Empty-hand Packet15 then inverts
that cell to unlit `75:4` and a neighbor-block update restores lit `76:4`,
proving the Packet53 `76:4 <-> 75:4` family. After that invert has aged past
100 server ticks (Packet4 time), sixteen lever activations power the support
eight times; the client sees exactly eight lit-to-unlit turns. The torch then
holds unlit `75:4` on every tick while the support is unpowered, before and
after a wool neighbor update. After a 400-tick wait, a later neighbor update recovers lit
`76:4`. The recovered cell survives a clean save plus fresh login.

This map is distinct from M312's single invert that remains `75:4` while the
support stays powered, and from M182 floor torch `76:5`.

Determinism: `BlockRedstoneTorch` burns out on the eighth powered turn-off
inside 100 ticks and relights at the next neighbor update once fewer remain.
The earlier fixture left the first invert inside that window, so the window
ended near the wool poke and vanilla relit the torch; the lossy Packet51 cache
hid the relight. A poll that accepted the first unlit sample was rejected as a
weakening. The fixture now clears the first invert, counts the eight turn-offs
and checks the unlit state on every tick, with about 55 ticks of window left
at the poke. It does not claim a generic redstone model. Final serialized qualification reproduced the trace below.

Expected trace shape:

```text
v1|server=official-b1.7.3|seed=17320110707|fixture=raised-stone+inverter+torch76-burnout|cause=packet15-item76-then-rapid-lever-toggles|wire=packet53-torch76:4<->torch75:4|oracle=live-on+burnout-off-unpowered+recover-on+fresh-login|column=17,support=4:71:4:1:0,torch=3:72:3:76:4->75:4->76:4,burnout=75:4,recovered=76:4,rapidActivations=16,recoveryWait=400,persisted=76:4,clients=2,disconnect=clean
```

Frozen semantic SHA-256:
`6f22ed418d5edf9529dcb0cc0d172587cd975b54648d18b8148146ad8ba03e5c`.
