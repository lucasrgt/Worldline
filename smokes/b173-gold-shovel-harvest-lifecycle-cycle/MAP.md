<!-- worldline-map-schema=1 -->
<!-- boundary=b173-gold-shovel-harvest-lifecycle-cycle -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=d3da631465fba098529e22cc816fe6486afa21e331b47dfd677938a92b900060 -->

# Beta 1.7.3 gold-shovel harvest lifecycle family

This independently signed family binds six complete public TestKit lifecycles to the unmodified
official Beta 1.7.3 server.

| Row | Subject | Placement/reload/break | Exact drop matrix | Tool state |
| --- | --- | --- | --- | --- |
| sand | `block/012` | `12:0 -> air` across two fresh logins | `12:1:0` | gold shovel `284:1:1` |
| gravel | `block/013` | `13:0 -> air` across two fresh logins | `13:1:0` or `318:1:0` (any-of) | gold shovel `284:1:1` |
| snow layer | `block/078` | `78:0 -> air` across two fresh logins | `332:1:0` | gold shovel `284:1:1` |
| snow block | `block/080` | `80:0 -> air` across two fresh logins | four `332:1:0` entities | gold shovel `284:1:1` |
| clay | `block/082` | `82:0 -> air` across two fresh logins | four `337:1:0` entities | gold shovel `284:1:1` |
| soul sand | `block/088` | `88:0 -> air` across two fresh logins | `88:1:0` | gold shovel `284:1:1` |

The family does not claim minimum hardness, gravel/flint probabilities, snow accumulation,
gravity after unsupported placement, soul-sand collision, or any client render behavior.

Frozen signal:
`provider=b1.7.3-server-lifecycle,family=gold-shovel-harvest,rows=6,passed=6,layers=U-U-U-A+U-U-U-A+U-U-U-A+U-U-U-A+U-U-U-A+U-U-U-A,reload=FRESH_LOGINx12,evidence=dfea85739bca18d6d4b9637e43f5947c7d7c4d83dde573fcb5cb5ce86ef2ee2f,isolation=6-fresh-worlds`.
