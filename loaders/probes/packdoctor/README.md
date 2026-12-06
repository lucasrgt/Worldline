# Pack Doctor probe mod family

`loaders/probes/packdoctor/` builds 109 first-party probe archives reproducing 12 failure and runtime
behavior classes, plus the optimization lab's TileEntity pair, detected by Pack Doctor across Beta 1.7.3 ModLoader (`mods/` folder and `jar-mod`),
Beta 1.7.3 ModLoaderMP, Beta 1.7.3 StationAPI, and Minecraft 1.2.5 Forge 3.3.8.152.

Every archive builds deterministically on pinned Eclipse Temurin JDK 21.0.13+9 using a fixed DOS
timestamp (`2020-01-01T00:00:00`), sorted `TreeMap` ZIP entries, default Deflater compression, and
fixed classfile targets (Java 8 major 52 except Java 17 probes and StationAPI probes at major 61).
Descriptors live in `loaders/mods/worldline-probe-pd-*.properties` and binaries stay under
`local/mods/<sha256>/`.

## Loader families and IDs

| Family flag (`--loader`) | Era | Entrypoint / format | Descriptor prefix | Count |
| --- | --- | --- | --- | ---: |
| `modloader` | Beta 1.7.3 | `BaseMod`, `mods/` ZIP/JAR (`server`, `client`) | `worldline-probe-pd-ml-` | 23 |
| `ml-jarmod` | Beta 1.7.3 | `BaseMod`, `jar-mod` overlay (`server`, `client` for base override) | `worldline-probe-pd-ml-jarmod-` | 20 |
| `modloadermp` | Beta 1.7.3 | `BaseModMp`, ModLoaderMP server/client (`server`, `client`) | `worldline-probe-pd-mlmp-` | 26 |
| `stationapi` | Beta 1.7.3 | Babric Intermediary + `fabric.mod.json` (`universal`, `server`, `client`) | `worldline-probe-pd-stationapi-` | 20 |
| `forge125` | 1.2.5 | `BaseMod` + FML `mcmod.info` (`server`, `client`) | `worldline-probe-pd-forge125-` | 20 |

## Problem class matrix

Suffix key in `worldline-probe-pd-<prefix><case>`:

- ModLoader `mods/` uses prefix `ml-`, ModLoader jar-mod uses `ml-jarmod-`, ModLoaderMP uses `mlmp-`,
  StationAPI uses `stationapi-`, and Forge 1.2.5 uses `forge125-`.
- Legacy families append `-server` or `-client` to every per-side descriptor; StationAPI uses bare
  names for `universal` jars and `-server`/`-client` only for `mismatch`.

| Problem class | Fixture suffixes (`<prefix>...`) | Loader coverage | What each fixture triggers |
| --- | --- | --- | --- |
| Block / Item ID collision | `collision-a-*`, `collision-b-*`, `collision-item-b-*` | `ml`, `ml-jarmod`, `mlmp`, `stationapi`, `forge125` | `collision-a` registers block ID `211` and shifted item ID `12110` (StationAPI: `worldline_pd_stapi_coll:shared_block` and `shared_item`); `collision-b` collides on block ID `211` / `shared_block`; `collision-item-b` collides on item ID `12110` / `shared_item`. Note: `ml-jarmod` provides server-only builds; `mlmp` drops `collision-item-b-client` because its item collision shares the `server` class design. |
| Base class & duplicate class overlap | `base-a-*`, `base-b-*` (`ml-jarmod`); `jarmod-base-a-server`, `jarmod-base-b-server` (`mlmp`, `forge125`); `dupclass-a-server`, `dupclass-b-server` (`forge125`) | `ml-jarmod`, `mlmp`, `forge125` | Replaces an obfuscated vanilla class with mismatched bytes (`cx`/`eo` in `ml-jarmod`, `dd` in `mlmp`, `fn` in `forge125`). `forge125` `dupclass-a/b` both ship differing `WorldlinePdF125DupShared.class` helper classes inside mods. |
| Mixin target collision | `mixin-a`, `mixin-b`, `mixin-inject-a`, `mixin-inject-b` | `stationapi` | `mixin-a` and `mixin-b` both `@Overwrite` `class_21.method_1601` (stone drop ID: `10` vs `20`; Sponge Mixin 0.17.3 lets `mixin-a` win and drops `mixin-b`). `mixin-inject-a` and `mixin-inject-b` stack `@Inject(HEAD)` on `class_17.method_1565`. |
| Missing dependency | `missing-dep-*` | `ml`, `ml-jarmod`, `mlmp`, `stationapi`, `forge125` | Legacy probes check `ModLoader.isModLoaded("<Tag>MissingCore")` and throw if absent; `stationapi` declares `"worldline-pd-stapi-missing-core": ">=1.0.0"` in `fabric.mod.json`; `forge125` sets `dependencies` in `mcmod.info`, `getPriorities()` `"required-after:WorldlinePdF125MissingCore"`, and `ModLoader.isModLoaded(...)`. |
| Wrong load order | `order-core-*`, `order-dep-*` | `ml`, `ml-jarmod`, `mlmp`, `stationapi`, `forge125` | Legacy `OrderADep` looks up `OrderZCore` alphabetically earlier during init and crashes if placed before `OrderZCore`; placing `order-core` in `mods/` and `order-dep` after it (or `order-core` via `jar-mod` overlay / `mods/` ordering) resolves startup. `stationapi` and `forge125` also declare dependency metadata while `OrderADep` omits ordering hints for static `dependencies.order` detection. |
| Wrong Java level (Java 17 on Java 8) | `java17-*` | `ml`, `ml-jarmod`, `mlmp`, `stationapi`, `forge125` | Compiled with `--release 17` (classfile major version `61`), failing on JRE 8 with `java.lang.UnsupportedClassVersionError` while passing static inspection on JDK 21. |
| Recipe conflict | `recipe-a-*`, `recipe-b-*` | `ml`, `ml-jarmod`, `mlmp`, `stationapi`, `forge125` | Both register an identical cobblestone + redstone shaped recipe (`" # ", "#X#", " # "`) and cobblestone smelting output for different item IDs (`12120` vs `12121`, or `worldline_pd_stapi_recipe_a:item_a` vs `recipe_b:item_b`). |
| Broken TileEntity NBT save | `bad-tile-server`, `bad-tile` | `ml`, `ml-jarmod`, `mlmp`, `stationapi`, `forge125` | Block ID `215` (StationAPI `worldline_pd_stapi_bad_tile:block`) binds a TileEntity/BlockEntity whose `writeToNBT` writes `"probeCounter"` (`42`) while `readFromNBT` reads `"missingCounterKey"` (`0`), corrupting state across save/reload. |
| Slow per-tick hook | `slow-tick-server`, `slow-tick` | `ml`, `ml-jarmod`, `mlmp`, `stationapi`, `forge125` | Hooks server tick (`ModLoader.SetInGameHook` / `onTickInGame` / `GameTickEvent.End`) and runs a deterministic 12,000,000-step 64-bit LCG loop feeding `deterministicSink`, adding >5 ms/tick without RNG or clock non-determinism. |
| Worldgen modification | `worldgen-server`, `worldgen` | `ml`, `ml-jarmod`, `mlmp`, `stationapi`, `forge125` | `GenerateSurface` / `generateSurface` / `WorldGenEvent.ChunkDecoration` replaces stone at `(chunkX+7, 32+floorMod(chunkX*31+chunkZ*17,16), chunkZ+7)` with custom ore block ID `217` (StationAPI `worldline_pd_stapi_worldgen:ore`). |
| Client / server registry mismatch | `mismatch-server`, `mismatch-client` | `ml`, `ml-jarmod`, `mlmp`, `stationapi`, `forge125` | Same mod class / identifier pair registering diverging block and item IDs between client and server (`218`/`12180` server vs `219`/`12190` client; StationAPI `mismatch:client_pad` + `client_pad_item` shifts client-only IDs). |
| Optimization lab TileEntity pair | `lab-te-slow-server`, `lab-te-fast-server` | `mlmp` | Two builds of `mod_WorldlinePdLab`: block `224` with a TileEntity that writes the top bits of a 400,000-step position hash, mixed with the world time, into its metadata every 20 ticks; the slow build recomputes the hash every tick, the fixed build caches it (`ModLoaderPdLabSources.java`). |
| ID shift across versions (world healing) | `shift-v1-*`, `shift-v2-*` | `ml`, `ml-jarmod`, `mlmp`, `stationapi`, `forge125` | Same mod and TileEntity (`*ShiftTE`) / entity registration moving block `220 -> 230` and item `12200 -> 12300` (StationAPI inserts `v2_pad_block` and `v2_pad_item` before `shift_block` / `shift_item`) between `1.0.0` and `2.0.0`. |

## Runtime notes on loaders

- **Beta 1.7.3 ModLoader loading order**: `ModLoader.init()` calls `readFromModFolder()` (`mods/*.jar`)
  before `readFromClassPath()` (entries in `server.jar`). Placing `order-dep` inside `mods/` and
  `order-core` inside `server.jar` triggers a startup `NullPointerException`; loading `order-core`
  ahead of `order-dep` boots cleanly.
- **StationAPI Mixin overwrite shadowing**: Sponge Mixin `0.17.3` does not crash when two equal-priority
  (`1000`) `@Overwrite` mixins target `class_21.method_1601`; the second overwrite is shadowed while the
  first emits `bipush 10` in the exported transformed class.
- **Forge 1.2.5 server vs client obfuscation**: Forge 1.2.5 server probes compile against official
  server names (`vz` Block, `id` Item, `qj` TileEntity, `ge` World), while client mismatch compiles
  against official 1.2.5 client names (`pb`, `yr`, `abs`).
- **Frozen runtime-outcome evidence**: Deterministic server-lockstep outcomes for the safe runtime subset
  (`bad-tile`, `mismatch-server`, `recipe-a`, `recipe-b`, `shift-v1`, `slow-tick`, `worldgen`) are
  frozen in `evidence/b1.7.3/modloadermp+packdoctor/server-simulation/`,
  `evidence/b1.7.3/stationapi+packdoctor/server-simulation/`, and
  `evidence/1.2.5/forge-1.2.5+packdoctor/server-simulation/`.

## Build and verify

```bash
export PATH="$HOME/.local/share/jdk/jdk-21.0.13+9/bin:$PATH"

# Build all 109 descriptors reproducibly (double build + byte compare) and install to local/mods/
java -Xmx1g loaders/probes/packdoctor/BuildPackDoctorProbes.java \
  --loader all --install --verify-reproducible

# Build a single probe id and refresh its loaders/mods/<id>.properties descriptor
java -Xmx1g loaders/probes/packdoctor/BuildPackDoctorProbes.java \
  --id worldline-probe-pd-mlmp-slow-tick-server --install --write-descriptors --verify-reproducible

# Verify all artifacts under loaders/mods/ and loaders/artifacts/
java -Xmx1g loaders/probes/VerifyArtifacts.java

# Run offline checks (classfile versions, Mixin targets, base class overlaps, descriptor digests)
java -Xmx1g loaders/probes/packdoctor/SmokePackDoctorProbes.java --mode offline

# Run full real-loader boot, crash, and Mixin shadow checks (execute on wl-g1)
java -Xmx1g loaders/probes/packdoctor/SmokePackDoctorProbes.java --mode runtime
```
