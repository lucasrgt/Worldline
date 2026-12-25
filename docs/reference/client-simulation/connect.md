---
title: Client simulation connect mode
description: Cases that join the official server: connection, timing, script, trace and evidence.
status: stable
since: 2.0
---

# Client simulation connect mode

Part of [Client simulation](../client-simulation.md).

## Connect mode

A script with `world connect` joins the official Beta 1.7.3 dedicated server instead of loading a
save. Everything a client does only while connected runs: `GuiConnecting` with its
`ThreadConnectToServer`, `NetClientHandler` and every S2C handler the server's packets reach,
`WorldClient` and its entity interpolation, `EntityClientPlayerMP` movement packets,
`PlayerControllerMP` with its block-break and place prediction, `GuiDownloadTerrain`, `GuiChat` and
the chat key, `GuiEditSign`'s `Packet130`, `GuiSleepMP` and Leave Bed, the multiplayer branch of
`GuiIngameMenu`, and `stat.joinMultiplayer`.

```text
java oracles/client-simulation/ClientLockstep.java connect-verify            # evidence/connect, 4 pairs each
java oracles/client-simulation/ClientLockstep.java connect-freeze[:NAME]
java oracles/client-simulation/ClientLockstep.java connect-verify:NAME
java oracles/client-simulation/ClientLockstep.java connect:NAME              # one script, unchecked
CLIENTSTEP_KEEP=1 ...                                                       # keep the run directories (server.log)
WORLDLINE_CONNECT_CANDIDATE=/path/to/server java oracles/client-simulation/ClientLockstep.java connect-candidate:NAME
```

`connect-candidate:NAME` runs the official client once against the executable named by
`WORLDLINE_CONNECT_CANDIDATE`, started with `--step-port PORT --connect-script FILE` in the run's
server directory, and compares the trace with the frozen hash. `WORLDLINE_CANDIDATE_STARTUP_SECONDS`
(180 to 3600, default 180) bounds the candidate's startup.

### Connection

Each run is one server process and one client process on loopback, so a pair is two game
processes, and the four runs of a script go one pair at a time.

- **Server** (`server/ClientstepServer.java`): the untouched official server JAR inside the wire
  oracle's `WireLauncher`, whose rewriter seeds every game `new Random()` by role through the wire
  server's `WireRandom`; `-Dwire.seeds` passes the script's `seed`, `rand-seed`, `dist-seed`,
  `math-seed` (also `Math.random()`), `entity-seed` and `container-seed`. The runner writes
  `server.properties` (`online-mode=false`, `view-distance=3`, `allow-nether=false`, no monsters,
  animals on, `pvp=true`) and an empty `ops.txt`: the recorded player is not an op, so the spawn
  protection (16 blocks around the world spawn) applies to it. As in the server lockstep's
  version-2 setup, `spawn X,Y,Z` (and `time T`) is a `level.dat` written through the save handler
  before `startServer` builds the worlds. `WireTickServer` then runs `startServer` (the real
  `NetworkListenThread` and accept thread) and ticks the server only on the client's `STEP`.
- **Client**: the headless boot, then `displayGuiScreen(new GuiConnecting(mc, "127.0.0.1", port))`,
  as `Minecraft.startGame` does when it is started with a server address. In connect mode the
  rewriter makes three more changes, all at call sites: the `Thread.start()` of
  `GuiConnecting.<init>` becomes `run()`, so `ThreadConnectToServer` opens the socket and queues
  `Packet2Handshake` on the main thread before tick 1 (a loopback connect finishes before the next
  frame); every return of `NetworkManager.<init>` first calls `ClientstepConnect.created`, which
  attaches the wire oracle's `WireNetCounter` (and with it `WireWriterModel`) before anything is
  queued, and asks the server to attach its own (`ACCEPT`); and the two timer threads
  `NetworkManager` starts later are not started. `ThreadCloseConnection` (the quit) becomes a
  40-tick countdown after which `WireNetCounter.closeTimer` does what its `run()` does (wake the
  writer, `networkShutdown`), as the wire oracle's quit does; `NetworkMasterThread` (5 s after a
  shutdown it stops the reader and writer threads if they are still alive) is dropped, because both
  have ended by then. The reader and writer threads are the only extra threads; the trace's
  `threads` line lists them while the connection is open.

`WireNetNames` gives the barrier the member names of each `NetworkManager`: the official ones, and
the RetroMCP names the mapped twin's client uses.

### Timing

Every tick ends at the wire oracle's barrier: after tick N's observation the client's writer
reports how many packets reached the socket, the peer client (below) ticks, the server runs tick N
once it has read them (`STEP`), and the client waits until its reader thread has read every packet
the server's writer delivered. Tick N + 1's `processReadPackets` (in `WorldClient.tick`, or
`GuiConnecting.updateScreen` before the login) handles them. Both writers follow
`WireWriterModel`, the schedule of the game's `NetworkWriterThread`: a packet the client queues
before a wake is taken at that wake and reaches the socket at the next one, and the server's
replies reach the socket at the end of the tick after the one that handled the request. Input is
the same LWJGL event queue as in singleplayer, read by `runTick` where the real client reads it,
so a click's packet is queued before the tick's wake.

### Twins

The mapped twin and the official twin both play against the official server JAR. The subject is
the client: with the server fixed, the four traces can only differ through the client, and the
mapped twin proves the driver's names map to the same official members. The mapped server is the
server lockstep's twin.

### Peer

`peer connect NAME` adds a second client: the wire oracle's 2-client peer
(`OfficialClientMultiSession`, the official JAR with the wire headless boundaries) in its own
`WireLauncher` class loader inside the twin's JVM, on slot 1 of the same barrier. It is the same
official client in both twins; opening it reseeds `Math.random()` with the wire client's seed, as
the wire oracle does. It plays to the end of the script (its own quit would start a real 2 s timer
thread).

### Script

Connect scripts use the `client-script 1` header with `world connect` and these keys:
`spawn X,Y,Z` and `time T` (the server's level.dat), `player NAME` (the session name, default
`Worldline`), optional `nether true|false` (`allow-nether`, default `false`), optional
`monsters true|false` (`spawn-monsters`, default `false`) and `fixture wire` (the wire oracle's
fixture world with the wire's `server.properties` and op instead of a new world). Coordinates are
absolute (`origin 0 0 0`). Additional ops:

| Op | Effect |
| --- | --- |
| `server set x y z ID META` / `server fill x1 y1 z1 x2 y2 z2 ID META` | `setBlockAndMetadataWithNotify` in the server's overworld |
| `server give NAME SLOT ID COUNT DAMAGE` | the player's main inventory slot; the container sync sends the SetSlot |
| `server armor NAME SLOT ID COUNT DAMAGE` | the player's armor slot (`0..3`); the server broadcasts `Packet5PlayerInventory` |
| `server spawn NAME x y z` | `EntityList.createEntityInWorld` at the cell centre |
| `server item x y z ID COUNT DAMAGE` | spawns an `EntityItem` drop (`Packet21PickupSpawn`) |
| `server tp NAME x y z` | `NetServerHandler.teleportTo` (a Packet13 the client echoes) |
| `server time T` | `World.setWorldTime` |
| `server weather clear\|rain\|thunder [TICKS]` | sets `WorldInfo` weather flags on the server (`Packet70Bed` rain events) |
| `server lightning x y z` | adds a server `EntityLightningBolt` (`Packet71Weather`) |
| `server fling NAME x y z mx my mz` | an entity that starts in flight with this motion (`Egg` and `FallingSand` are made directly) |
| `server wolf OWNER x y z` | a tamed wolf that belongs to `OWNER` |
| `server kick NAME [REASON...]` | kicks the player via `NetServerHandler.kickPlayer` (`Packet255KickDisconnect` / `GuiConnectFailed`) |
| `server kick-login REASON...` | arms the next `NetLoginHandler` handshake to disconnect mid-login with `Packet255KickDisconnect` and `REASON` |
| `server drop eof\|rst\|bad-packet\|bad-dir\|bad-str-neg\|bad-str-long [login\|play]` | terminates the TCP connection cleanly (EOF), abruptly (`SO_LINGER=0` RST), or injects a malformed packet header/direction/string bound on the wire mid-login or mid-play |
| `server access ban\|unban\|ban-ip\|unban-ip\|whitelist-on\|whitelist-off\|max-players\|online-on\|online-off [ARG]` | toggles vanilla server access controls (player/IP bans, whitelist, `maxPlayers`, `onlineMode`) to exercise real mid-login rejection kicks and online-mode auth handshakes |
| `server s2c-edge KIND` | sends targeted S2C edge packet bundles (15 kinds: `vehicle-edges`, `entity-look`, `bad-entity-ids`, `duplicate-entity`, `open-window-bad`, `set-slot-edges`, `window-items-edges`, `sign-bad`, `map-bad`, `bed-edges`, `stat-bad`, `respawn-nether`, `weather-edges`, `keepalive`, `explosion-zero`) |
| `hold TICKS [PACKET]` | a slow line: for `TICKS` ticks (1..1000) the packets the client has read wait in its queue, from now on or from the moment the game handles a packet of number `PACKET` |
| `reconnect [PLAYER]` | opens a fresh `GuiConnecting` to the connect-mode server after a drop or kick (optionally overriding session username) |
| `type TEXT...` | each character as the key press and release that types it on a US layout, inside Shift when shifted |
| `peer connect NAME` / `peer walk YAW on\|off` / `peer aim YAW PITCH` / `peer dig on\|off` / `peer slot N` / `peer hit NAME` / `peer place x y z FACE` | the second client |

Server ops of tick N run before the server's tick N, which follows the client's tick N; tick 0 and
1 ops run once `startServer` has returned. `set`, `give`, `tp`, `spawn` and the other singleplayer
world ops act on the client's copy of the world only and are not used.

### Trace

The `client-trace` format is unchanged, plus:

- ticks before the login and after a disconnect are written as for `rejoin` (`-` world fields);
  the screens `connecting`, `terrain` and `connectfailed` and the entity name `OtherPlayerMP` are
  new;
- `c= cx cz <hash>`: a loaded chunk that a `Packet51MapChunk` handled this tick wrote, instead of
  one `b` line per cell;
- `ei id serverX serverY serverZ inc=N` for every traced entity: its last server position (1/32
  block) and the interpolation steps left (`newPosRotationIncrements`, the minecart's and boat's
  own counters);
- `mp x y z damage=.. prev=.. step=.. delay=.. hitting=.. item=..`: the `PlayerControllerMP` dig
  state, when it changes;
- `peer x=.. z=.. hp=..`: the peer's own position and health;
- `net < 0xID SIZE` for every packet `processReadPackets` takes from the read queue, and
  `net > 0xID SIZE` for every packet the writer takes from the send queues, in that order
  (`SIZE` is `Packet.getPacketSize`). A script with `# clientstep: publish-net` also publishes
  these lines as `NAME.net`, checked on every verify. That file is the `client-net 1` format: the
  first line is `client-net 1`, then one `TICK DIR ID SIZE` line per `net` line, `TICK` being the
  client tick it was written in (0 before tick 1).

The generated terrain under the scripts' stone platform is a new world: its lava and gravel settle
for the whole session, and those `Packet53`/`Packet52` changes reach the client as `b` lines.

### Frozen connect evidence

`evidence/b1.7.3/vanilla/client-simulation/connect/`. Every script shares the seeds, the spawn `0,100,0`,
time 1000 (14000 for the bed) and a stone platform at y 99 from x -12 to 44 and z -12 to 12; the
player spawns at (-3.5, 100, 8.5) and works east of x 16, outside the spawn protection, unless a
step is about the protection.

| Script | Ticks | Content | Trace SHA-256 |
| --- | --- | --- | --- |
| `mp-bed` | 200 | bed at night: Packet17, GuiSleepMP, chat from bed, Leave Bed (Packet19 action 3, Packet18 animation 3) | `e3a0aba633df1581a3b6dd4a72c54478448ef9ced59dc0e790c3d676abc8a49d` |
| `mp-chat` | 120 | the chat key opens GuiChat; a typed line and `/me` sent and echoed; Escape without sending | `6fd4b4fc6ee67e4a9ed7129c58c11ca00ef6d9c35bf3e676f82324ad13639a2f` |
| `mp-death` | 240 | `/kill` after the login invulnerability, GuiGameOver, Respawn (Packet9 both ways), the dropped stack | `14f7fbbe144e22e921423e51137eae5f4eff26d1b282bba9f8fe60b9bcb2861b` |
| `mp-dig` | 230 | predicted hand dig of dirt and the drop picked up; a protected block the server puts back (Packet53); bedrock that never breaks | `91b90475c329df7f1bc065f333451af1785669d957643f13c205adf44e9c8394` |
| `mp-inventory` | 170 | 2x2 crafting in window 0 with Packet102/106; a click the server rejects (Transaction false, WindowItems, the client's ack); a chest window | `1ff195b79030b25af9d928b856d01576c18e62b46a18de16b90b67fc54b03f47` |
| `mp-login` | 240 | GuiConnecting, handshake, login (`stat.joinMultiplayer`), terrain, idle, Disconnect from the pause menu (`leaveGame`, Packet255, the 40-tick close timer) | `87db738953b57550d491b478281cce35f67bb05e1eee9a9d6c00073a0b27c48d` |
| `mp-mob` | 300 | a fenced pig: tracker moves and EntityLiving interpolation (`ei`), a hit (Packet7, Packet38, velocity) | `a774dd9c38f69aa0213700466cc02b626b81d1f57d9c8f0ee996b3106d4ea79b` |
| `mp-move` | 320 | walking and jumping, a server teleport, a rubber band (a wall built ahead of the client; "moved wrongly" and its Packet13), a 4-block fall with server fall damage | `41c63bfff464ee3ce2b173438ee481d8abfa4df3206e7c8ba06b83f41043ffe3` |
| `mp-peer` | 260 | the wire peer as a second client: Packet20, its walk interpolated, PvP both ways | `dca87441c845e8e04f27a69ad68ce620db2304c403a7b843fba9bfb46fb872fd` |
| `mp-place` | 160 | two predicted placements; a protected placement the server reverts with Packet53 and a SetSlot | `52a96a7d5e7421761f8080a137cb9804fe608a4cec0a607eb1f98cf1fd281aad` |
| `mp-sign` | 160 | sign placed (client prediction opens GuiEditSign), three lines typed, Done sends Packet130, the server echoes it | `853469ed2b5769aff26c4e7ca57ca916a7c3a42ecf5ce8665b171ac9f4e0e792` |
| `mp-vehicles` | 340 | minecart: use, Packet39, steering Packet13s, dismount; boat on a pool: ride, steer, dismount | `0621e8f401a2955ec9930a458d63d0ec6a30d8760fda9dd7ead6790e27ed747b` |
| `mp-wire-login` | 111 | the start of the wire single-client session (wire fixture and seeds, `WirePlayer`) through its walk, dig, place and 2x2 craft clicks; packet sequence published | `3274ca2703bff5887b07664ffe9a637b468b6e678bc88b2c48aacfda3fc93c68` |
| `mp-packets-entities` | 340 | `Packet23VehicleSpawn` (arrow, snowball, egg, fish, chest/furnace minecarts, TNT, sand, gravel), `Packet25EntityPainting`, `Packet40EntityMetadata`, `Packet38EntityStatus` (wolf taming, sheep hurt/death), `Packet5PlayerInventory` (armor + held), `Packet60Explosion`, `Packet52MultiBlockChange`, `Packet21`/`22`, `GuiChat` | `24632d4b7c0b6aa5a0671342870e87ea92007472eb27368b551996ae5fa86a30` |
| `mp-world-windows` | 460 | all 4 `Packet100OpenWindow` types (double chest, workbench, furnace + `Packet105UpdateProgressbar`, dispenser), `Packet101`/`104`, `Packet54PlayNoteBlock`, `Packet61DoorChange`, `Packet131MapData` (`ItemMap.func_28013_a`), `Packet70Bed`, `Packet71Weather`, `Packet9Respawn` dim `-1` (`nether true`), middle-click pick, `Packet255KickDisconnect` (`GuiConnectFailed`) | `f71a510eb15dd166232c7cb1596a3b2767bffe4434a079175dbbff46363c4da1` |
| `mp-tail-callbacks` | 420 | peer sleeping in all 4 bed orientations (`Packet17Sleep`, `RenderPlayer` -> `EntityPlayer.getBedOrientationInDegrees`, `Packet18Animation(3)` wake), `GuiSleepMP` Leave Bed, `PlayerControllerMP` dig-abort & finish, sneak/drop/eat, `EntityOtherPlayerMP` walk/dig, `GuiChat` click, MP Nether Map | `a9c7ea2d468c93d5900c984dfd21e0b5824d70621ffa28845dae745c713ca19b` |
| `mp-monsters-vehicles` | 340 | `monsters true`: Ghast fireball (`Packet23` type 63), Creeper/Skeleton/Spider/Slime MP combat & explosion, Boat (`Packet23` type 1) & empty Minecart (`Packet23` type 10) spawn + mount/dismount (`Packet39AttachEntity`) | `672396e7a7c8994cf90a6f72c7e7cfb9682979c68f2e95641016414f32141c7f` |
| `mp-fault-drops` | 235 | `GuiConnecting` Cancel, `ThreadConnectToServer` catches (`ConnectException`, `UnknownHostException`, bad port), `GuiMultiplayer` IPv6/port parsing, mid-login EOF & RST drops, online-mode auth handshake (deny, HTTP 500 error, OK), mid-play EOF, RST, `bad-packet`, `bad-dir`, `bad-str-neg`, `bad-str-long`, `timeout`, `overflow` | `d29e29b50a81c4e364787c5724c558de5fab05247471f45a8d54ab16de53fe35` |
| `mp-fault-kicks` | 240 | `Packet255KickDisconnect` -> `GuiConnectFailed` for every vanilla Beta 1.7.3 kick reason, mid-login (real ban, IP-ban, whitelist, server-full, outdated client/server, protocol error, login timeout, verify failure, internal error) and mid-play (another location, illegal stance/position, moved too quickly, flying, unexpected packet, chat length/chars, admin ban/kick) | `9eecd75dfb2bdc27004bf1e4459780b4fd999be1a790d7564d10d0849421fc91` |
| `mp-rare-tail` | 200 | all 15 `NetClientHandler`/`WorldClient` S2C edge packet bundles (`Packet9Respawn` dim switch, unknown entity IDs, bad map/bed/window/sign/vehicle/stat/weather packets, duplicate entity replacement), `PlayerControllerMP` instant-break/vanished-block/target-switch/tool-break/use-air, `EntityClientPlayerMP` riding motion, `GuiSleepMP` Escape, `GuiGameOver` Title Menu in MP | `d7d2dc46f69e601ffd9653243e925f6c855be64e8ab5bba1392a136fca79c057` |
| `mp-use-blocks-tail` | 552 | every block that answers a right click or breaks in one hit, on the client's side of a session: the client predicts or waits, the server decides | `d32049d2a6e049c13cbbe0705dcab98b2ccaed0b2a1294da674cc5aec99e2f09` |
| `mp-use-items-tail` | 626 | every placeable or usable item on a floor, on the client's side of a session | `ce01c5412b1a65dfbcd5c205f8c820e3dc433922b8bb38d3b507f476bc2ba158` |
| `mp-use-mobs-tail` | 785 | items on floors and plants that change them, items on mobs and vehicles, plates and blocks whose support the server takes away | `fdb3c0d80b7e23322cd0c8fc8f97f8963f01f3d273db4584654976254763ae0d` |

Every hash was frozen from four matching runs (two pairs per twin) and verified again by a second
`connect-verify` run. `mp-peer` and `mp-wire-login` were refrozen when the wire
client's scripted clicks moved to the vanilla input point: the peer's hit at tick 200 reaches this
client one tick earlier (`4c32e8db` -> `97914efd`), and `mp-wire-login` now replays the wire
client's first actions (`56969b73` -> `9f89c8d9`).

### Crosscheck with the wire oracle

`mp-wire-login` replays the start of the wire oracle's b1.7.3 single-client session with this
client: the wire fixture world, the wire's seeds and `server.properties`, the player `WirePlayer`,
and for 111 ticks the wire client's inputs through the LWJGL queue: the walk east (its tick 62),
the dig (pitch 62, the attack button held), the walk over the drop, hotbar slot 2, the Cobblestone
placed on top of (12, 69, 8) (pitch 36, one use click) and, in the inventory screen, the five clicks
of the 2x2 craft. `CrossCheckClientWire` (default gate, cross-oracle step) compares its published
packet sequence with the frozen wire transcript `evidence/b1.7.3/vanilla/wire/session.trace`: a
server-to-client packet of wire tick T is handled in client tick T + 1, a client-to-server packet
taken in client tick K is covered by wire tick K + 1, and the wire's N5 and N6 normalizations
(consecutive Flying packets, non-player tracker motion) are applied to the client side. All 138
server-to-client and 72 client-to-server packets agree in id and tick, the Place, the Animation
and the five WindowClicks among them.

The wire client's scripted actions (`OfficialClientOps.input`: slot clicks, place and attack
clicks) run where `PlayerControllerMP.updateController` ends, the point after which a real
client's `runTick` handles screen, mouse and keyboard input, before `updateEntities` and the
writer wake in `WorldClient.tick`. Its clicks are taken at the wake of their own tick, as a real
client's are. The window ends before the wire client's walk to the workbench: the wire clicks
window 0 without opening `GuiInventory`, so it never sends the `Packet101` that a real client sends
when it closes that screen (`EntityClientPlayerMP.closeScreen`).
