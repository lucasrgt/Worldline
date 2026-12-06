<!-- worldline-map-schema=1 -->
<!-- boundary=protocol14-edge-packets -->
<!-- nonclaims=map-pixels,map-colors,sign-gui,rendering,keepalive-nonce,packet255-timeout,post-beta-packet-formats -->
<!-- frozen-trace=222d8c1c1f4e3a309412c8ee0a503bf578887f121efcad6faac35285c67f48bc -->

# M631 protocol-14 edge packets behavior map

The official Beta 1.7.3 dedicated server receives Packet130 text for a standing sign. After
observing that exact text, the same player selects first-map item `358:0` and moves one block
to request the map update. The play stream yields the sign observation before a bounded Packet131
envelope. The adapter records packet order while preserving the existing sign tracker, proving
that the two variable payloads do not desynchronize the stream.

The sign acknowledgement is a fixture barrier: selecting the map before it can consume the
initial map update too early. It does not relax the required Packet130-before-Packet131 order.

A second synchronized client deliberately sends no play traffic. Its read-only probe receives no
Packet0 before the server socket's 30-second read timeout. The stream closes at EOF after
`SocketTimeoutException: Read timed out`, and the official log records `disconnect.genericReason`.
Reading server packets never acknowledges them or emits Packet10.

Frozen signal:

```text
order=0x82>0x83,sign=packet130,map=packet131:358:0,payload=bounded,keepalive=not-emitted,timeout=socket-read-timeout,clients=2,disconnect=clean
```

This boundary does not claim Packet131 pixel contents or colors, sign-editor GUI behavior,
rendering, a keep-alive nonce, Packet255 on timeout, or any packet format after protocol 14.
FRONT-07 owns deterministic map contents by seed and position.

Frozen trace SHA-256: `222d8c1c1f4e3a309412c8ee0a503bf578887f121efcad6faac35285c67f48bc`.

Determinism: Beta 1.7.3's `PlayerInstance.onUpdate` sends a changed block's TileEntity only
when that block is the chunk's single change in the tick. With 2 to 9 changes its TileEntity
loop decodes the change count instead of each changed position, so the edited sign's Packet130
is never sent, although the saved sign holds the edited lines (1 of 577 rows in a qualify; 4 of
12 first edits in replays). The lost echoes all came from edits made right after the stone
column was built; after a 200-tick settle, 15 of 15 first edits were echoed. The smoke settles
for 200 ticks, waits 40 ticks for the echo, and, since the server accepts one edit per sign,
places a fresh sign one block east when vanilla drops the echo, up to 7 signs. The edited lines,
the Packet130-before-Packet131 order and the frozen signal are unchanged.
