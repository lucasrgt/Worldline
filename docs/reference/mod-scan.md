---
title: Mod scan
description: The static mod scanner: nondeterminism report, mod inventory and conflict matrix for Beta 1.7.3 and 1.2.5 mod archives.
status: stable
since: 2.0
---

# Mod scan

`census/mod-surface/modscan/ModScan.java` is a standalone JDK 21 static bytecode analyzer for
Minecraft Beta 1.7.3 (ModLoader, ModLoaderMp, Forge 1.0.6, jar-mods, Fabric/Babric + StationAPI)
and Minecraft 1.2.5 (ModLoader + Forge) mod archives. It answers three questions before a mod is
admitted to a deterministic Worldline lockstep oracle (see `docs/reference/server-simulation.md`):

1. **What nondeterminism sources does the bytecode call?** (`scan` -> `modscan-report 1`)
2. **What does the archive contain, override, register, and depend on?** (`inventory` -> `mod-inventory 1`)
3. **Where do mods in a set collide on classes, mixins, or numeric IDs?** (`conflicts` -> `mod-conflicts 1`)

All outputs are pure deterministic UTF-8 TSV text
files. No mod binaries, loaders, extracted `.class` files, assets, or decompiled sources are
committed.

## Usage

`ModScan.java` runs directly via JEP 330 with zero extra JVM flags from the caller. It compiles
`census/mod-surface/modscan/tool/*.java` (plus `oracles/harness/HexDigest.java`) into
`.worldline/modscan/classes` using the JDK's internal ASM packages and launches `ModScanMain`:

```text
java census/mod-surface/modscan/ModScan.java scan [--out FILE] [--skip-libs] <path...>
java census/mod-surface/modscan/ModScan.java inventory [--out FILE] [--skip-libs] <path...>
java census/mod-surface/modscan/ModScan.java conflicts [--out FILE] [--skip-libs] <path...>
java census/mod-surface/modscan/ModScan.java all --out-dir DIR [--prefix NAME] [--skip-libs] <path...>
```

- `<path...>` accepts `.jar`/`.zip` files or directories (walked recursively in sorted order).
- Nested archives (MultiMC `jarmods/*.jar`, `.minecraft/mods/*.zip|jar`, `.minecraft/agent/*.jar`,
  and Fabric Jar-in-Jar `META-INF/jars/*.jar`) are descended recursively up to depth 6.
- MultiMC `mmc-pack.json` and `patches/*.json` files are parsed automatically to resolve UUID
  jarmod filenames to their human-readable display names and exact install order.
- Official Beta 1.7.3 vanilla client/server JARs are discovered automatically from
  `games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties` and `games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties`
  (overridable via `--vanilla-client` and `--vanilla-server`).
- `--skip-libs` omits `runtime-lib`, `bundled-lib`, and `resource-pack` archives; the committed
  reference reports omit `--skip-libs` so every `.class` inside nested archives is audited, with
  the `role` column distinguishing mods/loaders from bundled third-party libraries.

## Nondeterminism Categories and Severities

Worldline's server lockstep (`docs/reference/server-simulation.md`) achieves byte-identical traces by running
with no wall clock, no worker threads, no network sockets, pinned JDK 21 hash-table behavior, and
ASM bytecode rewriting (`LockstepRewriter`) for `new java.util.Random()` plus reseeding of
`Math.random()`. Each bytecode call site (`class#method:descriptor`) is classified into one of
seven categories and three severities:

| Category | Targets detected | Severity | Lockstep impact |
| --- | --- | --- | --- |
| `RNG` | `Math.random`, `Random.<init>()V`, clock-seeded `Random.<init>(J)V`, `ThreadLocalRandom.current`, `SplittableRandom.<init>()V` | `NEUTRALIZABLE` | Seeded directly (`Math.random`) or rewritable by `LockstepRewriter` |
| `RNG` | `java.security.SecureRandom` (`<init>`, `getInstance*`, `generateSeed`) | `BLOCKING` | OS-entropy RNG; cannot be made deterministic by simple seeding |
| `CONCURRENCY` | `Thread.<init>` / `Thread.start`, `java.util.Timer`, `Executors.new*`, `ExecutorService`/`ForkJoinPool`/`ThreadPoolExecutor` dispatch, `CompletableFuture.*Async`, `parallelStream` / `Stream.parallel` | `BLOCKING` | Background threads or async tasks introduce scheduling races |
| `CONCURRENCY` | `Thread.sleep` | `NEEDS-REVIEW` | Often inside retry/polling loops; check call context |
| `TIME` | `System.currentTimeMillis`, `System.nanoTime`, `java.util.Date`, `Calendar.getInstance`, `GregorianCalendar`, `java.time.*` (`now`/`system*`/`millis`) | `NEEDS-REVIEW` | Benign in render/UI animations or metrics; breaks determinism if used in gameplay cooldowns or world state |
| `HASH_ORDER` | `IdentityHashMap` / `WeakHashMap` iteration (`entrySet`, `keySet`, `values`, `iterator`, `forEach`, `spliterator`) | `BLOCKING` | Depends on object identity address or GC timing |
| `HASH_ORDER` | `System.identityHashCode`, `Object.hashCode()`, and iteration over `HashMap`, `HashSet`, `ConcurrentHashMap` (or `Map`/`Set` backed by them) whose key type is non-value-based or type-erased | `NEEDS-REVIEW` | Deterministic on pinned JDK 21 only when keys hash strictly by value (`String`, boxed primitives, coordinate value objects) |
| `REFLECTION` | `sun.misc.Unsafe` / `jdk.internal.misc.Unsafe` | `BLOCKING` | Direct memory/anonymous-class mutation outside normal classloading |
| `REFLECTION` | `java.lang.reflect.*`, `Class.forName`/`getDeclared*`/`getMethod*`/`newInstance`, `MethodHandles.lookup*`, `ModLoader.getPrivateValue`/`setPrivateValue`, `ReflectionHelper`/`ReflectionManager` | `NEEDS-REVIEW` | Often benign one-time init hooks; breaks under obfuscation/renaming or if mutating private simulation state |
| `FILE_IO` | `File`, `FileInputStream`/`OutputStream`/`Reader`/`Writer`, `RandomAccessFile`, `Files.*`, `Paths.get`, `Path.of`, `FileChannel.open` | `BLOCKING` on tick paths (`io-tick`); `NEEDS-REVIEW` on init/runtime/render paths | Init/config file reads are benign; mid-tick filesystem access couples simulation to host I/O |
| `NETWORK` | `Socket`, `ServerSocket`, `DatagramSocket`, `MulticastSocket`, `HttpURLConnection`, `HttpsURLConnection`, `HttpClient`, `InetAddress`, `*SocketChannel`, `DatagramChannel`, `Selector` | `BLOCKING` | Live network I/O breaks offline replay |
| `NETWORK` | `URL.openStream`, `URL.openConnection`, `URL.getContent`, `URLConnection` | `NEEDS-REVIEW` | May read local `jar:`/`file:` resources (e.g., themes/class bytes) or remote HTTP |

## Report Formats

All reports are LF-terminated UTF-8 TSV files sorted deterministically (independent of filesystem
or ZIP entry order) with `# <format> 1` on line 1 and column headers on line 2.

### `modscan-report 1` (`*-scan.tsv`)

Columns: `archive`, `display_name`, `role`, `call_site`, `category`, `severity`, `target`, `hits`, `detail`.

- `archive`: canonical nested path from the root archive basename (e.g.,
  `mango-pack-vol2.zip!jarmods/<uuid>.jar`, `StationAPI-2.0.0-alpha.6.5.jar!META-INF/jars/<mod>.jar`).
- `call_site`: exact JVM location `internal/ClassName#methodName:descriptor`.
- `hits`: exact count of bytecode instructions matching `(archive, call_site, category, severity, target, detail)`.
- `detail`: human-readable classification note (e.g., `hash-iter:HashMap:key=erased`, `clock:tick`,
  `io-init`, `unseeded-random;lockstep-rewritable`).

### `mod-inventory 1` (`*-inventory.tsv`)

Columns: `archive`, `display_name`, `role`, `order`, `sha256`, `bytes`, `classes`, `format`,
`loader`, `target_version`, `mod_version`, `vanilla_overrides_count`, `vanilla_overrides`,
`mixin_targets_count`, `mixin_targets`, `blocks_count`, `items_count`, `entities_count`,
`tile_entities_count`, `configs`, `id_claims_count`, `packets`, `dependencies`.

- `role`: `mod`, `jar-mod`, `loader`, `loader-module`, `agent`, `pack-config`, `asset-patch`,
  `bundled-lib`, `runtime-lib`, or `resource-pack`.
- `order`: MultiMC jarmod install index (`1..113`) for `jarmods/*.jar`, `0` for `pack-config`, `-` otherwise.
- `vanilla_overrides`: exact matches against official Beta 1.7.3 client/server JAR class names,
  annotated with `(client)`, `(server)`, or `(both)`.
- `mixin_targets`: target internal class names extracted from Sponge `@Mixin` annotations.
- `packets`: detected vanilla `Packet.addIdClassMapping` (`ki.a`) IDs, ModLoaderMp `0xE6`
  (`Packet230ModLoader`), MC 1.2.5 `0xFA` (`Packet250CustomPayload` / `PacketCustom` channels),
  and StationAPI `ManagedPacket` / `MessagePacket` / `PacketTypeRegistry` identifiers.

### `mod-conflicts 1` (`*-conflicts.tsv`)

Columns: `kind`, `severity`, `conflict_key`, `mod_count`, `archives`, `detail`.

- `VANILLA_CLASS_OVERRIDE` (`HIGH`): two or more non-library archives override the same official
  vanilla class. `archives` are ordered by MultiMC install order so `detail` identifies `last-writer-wins=...`.
- `NON_VANILLA_CLASS_COLLISION` (`HIGH`, or `MEDIUM` for `/api/` packages): two or more archives
  ship identical non-vanilla class names (grouped by archive set).
- `MIXIN_TARGET_OVERLAP` (`MEDIUM`): two or more StationAPI archives declare `@Mixin` targeting
  the same vanilla or API class.
- `DEFAULT_ID_CONFLICT` (`MEDIUM`): multiple mods claim the same numeric block/item/entity/packet
  default ID (from `@MLProp`, `forge/Configuration` defaults, `RegisterEntityID`, `ki.a`, or
  `IDResolverknownIDs.properties` original defaults).
- `CONFIG_ID_CONFLICT` (`HIGH`): multiple per-mod config files (`*.cfg`, `*.props`, `BTWConfig.txt`)
  claim the same numeric ID prior to runtime remapping.
- `RESOLVED_ID_CONFLICT` (`HIGH`): multiple mods still share an ID after `IDResolver` remapping.

## Heuristics and Limits

- **Hash-iteration key-type heuristic (`HashOrderCheck`):** When a field or local variable carries
  generic signature metadata (`FieldNode.signature` / `LocalVariableNode.signature`), keys proven
  to be value-based JDK types (`String`, `Integer`, `Long`, `Short`, `Byte`, `Character`,
  `Boolean`) are suppressed as deterministic on pinned JDK 21. Keys that are non-value-based
  (including `Enum`, whose `hashCode()` delegates to `Object.hashCode()`), custom objects whose
  `hashCode()` is not statically verified, or type-erased raw `HashMap`/`HashSet` references
  (common in Java 5/6 Beta 1.7.3 mods) are flagged as `NEEDS-REVIEW` with the exact key status in
  `detail`. `Map`/`Set` interface calls are only flagged when backed by a field initialized to an
  unordered hash collection in the same class or when the class instantiates an unordered hash
  collection; `LinkedHashMap`, `TreeMap`, `LinkedHashSet`, `TreeSet`, `EnumMap`, and `EnumSet`
  are excluded when statically resolved.
- **Static vs. dynamic registrations:** Block/item/entity/tile-entity counts reflect statically
  visible subclasses (resolved through the official Beta 1.7.3 class hierarchy for b1.7.3 mods and
  known base classes `pb`/`agy`/`yr`/`vd`/`nn`/`acq`/`kw` for MC 1.2.5) plus explicit `ModLoader`
  / `ModLoaderMp` / StationAPI `setTranslationKey` and event registration calls. Mods that create
  many anonymous instances of a single `Block`/`Item` class in loops or via data files will
  under-report instance counts relative to runtime registration counts (e.g., `IDResolver` tracks
  all runtime-instantiated block/item IDs, which is captured in `pack-config` `id_claims_count`).
- **MC 1.2.5 vanilla baseline:** Worldline pins only official Beta 1.7.3 JARs in `local/artifacts/`.
  MC 1.2.5 archives are therefore checked for root-level obfuscated override candidates rather than
  an official 1.2.5 JAR diff (none of the 5 MC 1.2.5 reference ZIPs ship root obfuscated classes).
- **Mixin target overlaps vs. real conflicts:** Two StationAPI `@Mixin` classes targeting the same
  Minecraft class (e.g., `class_17` Block or `class_471` WorldRenderer) often inject into different
  methods and compose cleanly; `MIXIN_TARGET_OVERLAP` marks review surfaces rather than guaranteed
  load failures.
- **Tick-context classification:** `FILE_IO` severity elevates to `BLOCKING` only when called from
  recognized tick methods (`onTickInGame`, `updateEntity`, `onUpdate`, `updateTick`, `b_`, `g_`,
  `m_`, `w_`, or `a(...Ljava/util/Random;)`). Helper methods invoked indirectly from a tick loop
  appear as `NEEDS-REVIEW` (`io-runtime`) and still require review.
- **Bundled third-party libraries:** StationAPI bundles `fastutil-8.5.8.jar`, `caffeine-3.0.5.jar`,
  `datafixerupper-9.1.20.jar`, `typetools-0.8.3.jar`, and two mods bundle `Simple-Yaml-1.8.4.jar`.
  MangoPack bundles `lwjgl`, `jinput`, `asm-all`, `jopt-simple`, and `launchwrapper`. These are
  tagged `bundled-lib` or `runtime-lib` so mod-only findings can be separated cleanly.

## Reports on third-party mods

Reports about mods Worldline does not own stay local (`local/modscan/`, ignored by git) until
their authors agree to publication. Run the scanner on your own copies to regenerate them.

## Reproducibility Verification

Running `all` and then running `scan`, `inventory`, and `conflicts` individually in a second
pass must produce byte-identical TSV outputs:

```text
java census/mod-surface/modscan/ModScan.java all --out-dir local/modscan/reports --prefix mangopack <path>/mango-pack-vol2.zip
java census/mod-surface/modscan/ModScan.java all --out-dir local/modscan/reports --prefix stationapi <path>/stationapi
java census/mod-surface/modscan/ModScan.java all --out-dir local/modscan/reports --prefix mc125 <path>/mc125
```
