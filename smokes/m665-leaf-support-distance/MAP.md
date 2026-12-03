<!-- worldline-map-schema=1 -->
<!-- boundary=leaf-decay -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=1afb135081ed25def02f54e2e1c6154c10a987e0bda4a9c56c144373bc138c3c -->

# M665 leaf support distance behavior map

The official fixture starts from a raised stone pad and rejects nearby
natural logs or leaves before adding test blocks. One oak log `17:0` is
placed at the origin. Four connected oak leaves `18:8` extend east to axis
distance four (`near`), and five connected oak leaves extend south to axis
distance five (`far`). In Beta 1.7.3 `BlockLeaves.updateTick` propagates
support exclusively across adjacent leaf blocks up to Manhattan distance
four from `wood` (stone and air do not conduct support).

The bounded random-tick wait (at least 8,489 ticks, configured 8 x 1,200 =
9,600 ticks) observes the distance-four leaf survive and the distance-five
leaf become air `0:0`. The supported leaf may clear its transient decay-check
bit from `18:8` to `18:0`; the stable oracle is the surviving oak leaf
identity. The log and both stone support cells remain unchanged. A clean
save and fresh Packet51 login repeat the near-leaf and far-leaf observations.

This map refines M385's all-support-removed decay oracle. It does not claim
species differences, shear drops, sapling rates, or an emulated decay
algorithm. Headless `B173WireClient` only. No GUI.

Determinism: BlockLeaves carries support only through adjacent leaves, so
isolated leaves (the earlier fixture) decay at any distance; the arms are now
connected chains. The distance-five leaf decays within 8 x 1200 = 9600 polls
(failure 6.6e-11), and the distance-four leaf of both the east and the south arm
must survive, live and after a fresh login.

Frozen signal:

```text
column=17,log=17:0,near=18:8@distance4->leaf,far=18:8@distance5->0:0,support-radius=4,persisted=true,clients=2,disconnect=clean
```

Frozen trace:

```text
v1|server=official-b1.7.3|seed=17320110707|fixture=raised-stone+oak17+leaf-chain-distance4+distance5|cause=packet15-item17+packet15-item18+random-ticks|wire=packet53-leaves18:8->0:0+packet51-leaves18:8+packet51-log17:0|oracle=official-leaf-support-radius4+fresh-login|column=17,log=17:0,near=18:8@distance4->leaf,far=18:8@distance5->0:0,support-radius=4,persisted=true,clients=2,disconnect=clean
```

Frozen semantic SHA-256:
`1afb135081ed25def02f54e2e1c6154c10a987e0bda4a9c56c144373bc138c3c`.
