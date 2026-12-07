---
title: Credits
description: The projects and people whose work Worldline stands on, with links, licenses and the fixes Worldline sent back upstream.
status: stable
since: 2.0
---

# Credits

Worldline runs fifteen-year-old game JARs headless, records what they do and freezes it as
evidence. None of that would be possible without the people who decompiled, mapped, preserved,
loaded and documented Minecraft Beta and 1.2.5 long before Worldline existed. This page thanks them.

The full license inventory, with how Worldline uses each component, is in
[THIRD_PARTY_NOTICES.md](../../THIRD_PARTY_NOTICES.md). Nothing listed here is redistributed by
Worldline unless that file says so.

## Minecraft

[Minecraft](https://www.minecraft.net/) by Mojang Studios and Microsoft is the oracle every
Worldline twin is measured against. Worldline never ships the game: each user supplies their own
JARs, which Worldline checks by hash. Use of the game is governed by the
[Minecraft EULA](https://www.minecraft.net/en-us/eula).

## Decompiling and recompiling

- **[RetroMCP-Java](https://github.com/MCPHackers/RetroMCP-Java)** by MCPHackers (MIT). Builds the
  mapped twin: it downloads, deobfuscates, decompiles and recompiles each version. Its
  [MCP credits file](https://github.com/MCPHackers/RetroMCP-Java/blob/9ece383d9bfe993d763d75b503e913f0dfbd8852/MCP-CREDITS.TXT)
  carries the original MCP team's names forward.
- **[RetroDebugInjector](https://github.com/MCPHackers/RetroDebugInjector)** by Geolykt
  (BSD-2-Clause). The bytecode injector inside RetroMCP.
- **[Fernflower](https://github.com/JetBrains/fernflower)** by JetBrains (Apache-2.0), through the
  [Lassebq fork](https://github.com/Lassebq/Fernflower) and the
  [MCPHackers fork](https://github.com/MCPHackers/Fernflower). Turns the game's bytecode into Java
  that recompiles. Worldline builds it with two small patches; see
  [the notice](../../toolchains/NOTICE).
- **[ASM](https://asm.ow2.io/)** by OW2 (BSD-3-Clause). The bytecode library under RetroMCP and
  the Fabric loaders.
- **[DiffPatch](https://github.com/MCPHackers/DiffPatch)** (MIT),
  **[mapping-io](https://github.com/FabricMC/mapping-io)** (Apache-2.0),
  **[Jansi](https://github.com/fusesource/jansi)** (Apache-2.0) and
  **[JSON-java](https://github.com/stleary/JSON-java)** (public domain), all inside RetroMCP.

## Running the game

- **[LWJGL 2](https://github.com/LWJGL/lwjgl)** `2.9.4-nightly-20150209` (BSD-3-Clause). The display,
  input and OpenAL binding the client is written against (`artifacts/retromcp-*-version.json`).
  Headless client runs substitute small API-compatible stand-ins written for Worldline.
- **[OpenAL Soft](https://github.com/kcat/openal-soft)** `1.15.1` by Chris Robinson
  (LGPL-2.0-or-later). The audio library inside the LWJGL natives.
- **[JInput](https://github.com/jinput/jinput)** `2.0.5` and **JUtils** `1.0.0` (BSD-3-Clause).
  Controller input and platform helpers for the client.
- **Paulscode SoundSystem** `20120107` (`LibraryLWJGLOpenAL`, `LibraryJavaSound`, `CodecWav`, and
  MCPHackers' `CodecJOrbis 20230120`) by Paul Lamb, with **[JOrbis](https://github.com/ymnk/jorbis)**
  by JCraft (LGPL-2.0-or-later). The client's sound engine.
- **[LaunchWrapper](https://github.com/MCPHackers/LaunchWrapper)** `1.3.0` by MCPHackers (MIT).
  Starts the client in mapped and legacy loader runs.
- **[Eclipse Temurin](https://adoptium.net/)** by Eclipse Adoptium (GPL-2.0 with Classpath
  Exception). JDK 21 (`21.0.12+8` in `gate/quality/jdk-pins.properties`) runs the harness and CI; JDK 8
  (`1.8.0_514-b01`, canonical game JDK in `toolchains/artifacts/game-jdk.properties`) and JRE 8 run
  2011-2012 twins.

## Mod loaders

Loader descriptors live in `loaders/artifacts/*.properties`; every archive is verified by byte size
and SHA-256 under `local/mods/` and is never redistributed.

- **ModLoader** by Risugami, and **ModLoaderMP** Unofficial v2 by SDK and community authors. The
  Beta 1.7.3 loaders most Beta mods target (`loaders/artifacts/modloader-b1.7.3.properties`,
  `modloadermp-client-b1.7.3.properties`, `modloadermp-server-b1.7.3.properties`). Their archives
  state no license, so users supply them locally.
- **[Minecraft Forge](https://github.com/MinecraftForge/MinecraftForge)** by LexManos, Eloraam,
  SpaceToad, FlowerChild and contributors (`LicenseRef-MFPL-1.0`), with
  **[Forge Mod Loader](https://github.com/cpw/FML)** by cpw (LGPL-2.1-or-later). Client `1.0.6` for
  Beta 1.7.3 and server `3.3.8.152` for 1.2.5 (`loaders/artifacts/forge-*.properties`).
- **[Fabric Loader](https://github.com/FabricMC/fabric-loader)** `0.19.3` by FabricMC (Apache-2.0),
  **[Mixin](https://github.com/SpongePowered/Mixin)** by SpongePowered via its
  [Fabric fork](https://github.com/FabricMC/Mixin) `0.17.3+mixin.0.8.7` (MIT), and
  **[MixinExtras](https://github.com/LlamaLad7/MixinExtras)** `0.5.4` by LlamaLad7 (MIT). The
  runtime loader under both Babric/StationAPI and Ornithe twins.
- **[StationAPI](https://github.com/ModificationStation/StationAPI)** `2.0.0-alpha.6.5` by
  Modification Station (MIT), including `UnsafeEvents` and nested runtime dependencies kept under
  `local/`. Recorded as a Beta 1.7.3 loader variant (`loaders/artifacts/stationapi-2.0.0-alpha.6.5.properties`).
- **[Babric](https://babric.github.io/)**: `babric-intermediary` for Beta 1.7.3 (CC0-1.0) and
  `babric-loom-extension 1.17.4` (upstream states no license; `loaders/artifacts/babric-*.properties`).
- **[Ornithe](https://ornithemc.net/)**: Fabric Loader with Calamus intermediary gen2 and Ornithe's
  auxiliary metadata across both Beta 1.7.3 and Minecraft 1.2.5 (`ornithe` and `ornithe+probe`
  twins).
- **[Guava](https://github.com/google/guava)** `33.2.1-jre` (and `failureaccess 1.0.2`),
  **[Gson](https://github.com/google/gson)** `2.10.1`,
  **[Apache Commons](https://commons.apache.org/)** (`commons-io 2.11.0`, `commons-lang3 3.12.0`),
  **[Log4j](https://github.com/apache/logging-log4j2)** `2.17.2` and
  **[SLF4J](https://github.com/qos-ch/slf4j)** `2.0.9`. Pinned in `loaders/artifacts/*.properties`
  for the Fabric-based twins.

## Mappings

Descriptors in `games/b1.7.3/mappings/*.properties` and `games/1.2.5/mappings/*.properties` pin public
mappings downloaded into `local/mappings/`.

- **RetroMCP mappings** by MCPHackers, published through
  [mcphackers.org](https://github.com/MCPHackers/MCPHackers.github.io) (MIT repository; names
  descend from MCP). Provides the names for the Beta 1.7.3 and 1.2.5 mapped twins, pinned at
  `games/b1.7.3/mappings/retromcp-generated.properties`.
- **The original Minecraft Coder Pack** by Searge, ProfMobius, Fesh0r, IngisKahn and the MCP team.
  Shared Beta-era class and member names go back to their work.
- **[Calamus](https://github.com/OrnitheMC/calamus)** gen2 (`b1.7.3` and `1.2.5`) and
  **[Feather](https://github.com/OrnitheMC/feather)** gen2 (`b1.7.3+build.1`, `b1.7.3+build.2`,
  `1.2.5+build.2`) by OrnitheMC (CC0-1.0). Calamus gen2 shares intermediary IDs across versions, which
  lets [era-delta](era-delta.md) match 1.2.5 to Beta 1.7.3 mechanically.
- **[Nests](https://github.com/OrnitheMC/nests)** and
  **[Sparrow and Raven](https://github.com/OrnitheMC/sparrow-and-raven)** (`b1.7.3` and `1.2.5`,
  client and server) by OrnitheMC (CC0-1.0): inner-class, generic-signature and exception metadata.
- **[Babric intermediary](https://github.com/babric/intermediary)** `b1.7.3` (CC0-1.0) and
  **[Biny](https://github.com/calmilamsy/biny-mappings)** `b1.7.3+e1fe071` by calmilamsy and
  contributors (CC0-1.0).
- **[Nostalgia](https://github.com/McHistory/nostalgia)** `b1.7.3+build.60` by AlphaMode and
  contributors (CC0-1.0).

## Tooling

- **[Gradle](https://github.com/gradle/gradle)** (`9.5.1` for probe builds, `8.14.4` wrapper for
  `worldline init`; Apache-2.0), **[Gradle Plugin Publish](https://plugins.gradle.org/plugin/com.gradle.plugin-publish)**
  `2.1.1` (Apache-2.0, TestKit plugin build) and
  **[Fabric Loom](https://github.com/FabricMC/fabric-loom)** `1.17.20` (MIT).
- **[JaCoCo](https://github.com/jacoco/jacoco)** `0.8.12` by Mountainminds and contributors (EPL-2.0).
  Measures how much of each game or mod archive the recorders reach.
- **[tokei](https://github.com/XAMPPRocky/tokei)** `14.0.0` by Erin Power and contributors
  (MIT OR Apache-2.0). Counts code lines for the gate's size budgets (`gate/quality/tokei-pins.properties`).
- **[JUnit Jupiter](https://github.com/junit-team/junit-framework)** `5.12.2` (EPL-2.0). Tests the
  TestKit Gradle plugin (`playtest/gradle-plugin/`).
- **[Vitest](https://github.com/vitest-dev/vitest)** (MIT). The TestKit console reporter and spec
  style borrow its ideas; no code.
- **[Mesa](https://www.mesa3d.org/)**, Xwayland, Xvfb and KWin. Used locally for windowed,
  surfaceless EGL and software-rendered runs; not distributed.
- **[GitHub Actions](https://github.com/actions)** (`actions/checkout`, `actions/setup-java`, MIT).
  CI only.

## Sibling projects

- **[Butter](https://github.com/lucasrgt/Butter)**: declarative UI for Beta 1.7.3 and the reference
  consumer of the [foreign UI contract](../guides/foreign-ui.md): the client adapter drives Butter
  screens through its test surface.
- **[BetaVault](https://github.com/lucasrgt/BetaVault)** (MIT): persistent object infrastructure for
  Beta mods, which shaped Worldline's item-reference work.
- **[Lazuli](https://github.com/lucasrgt/lazuli-mc)**: the reimplementation that tests itself
  against Worldline's evidence.
- **[AeroModelLib](https://github.com/lucasrgt/AeroModelLib)**: its ablation matrix (counterbalanced
  A,B,B,A rounds per optimization switch) and its ten-phase camera journey are the prior art the
  Doctor's [optimization lab](pack-doctor.md#optimization-lab) generalises to any mod.

## Mod authors

Worldline records third-party mods on the user's machine to see how real mods behave on real
loaders. Those mods stay local and are never redistributed, and each keeps its author's license.
Thank you to every Beta and 1.2.5 mod author whose work still runs today and keeps the old loaders
honest.

## Honourable mentions

- **The MCP team.** Without MCP there would be no shared names for Minecraft's classes, and no
  community modding as it grew up.
- **MCPHackers and RetroMCP.** They kept a working decompile and recompile path alive for versions
  everyone else left behind, and fixed Worldline's NaN report the day it arrived.
- **The Babric and Ornithe teams.** Two independent routes for modern Fabric tooling into Beta, both
  under CC0 mappings.
- **Modification Station and StationAPI.** A living modding API for Beta 1.7.3.
- **The mapping projects**: Calamus, Feather, Nests, Sparrow and Raven, Biny, Nostalgia and the
  Babric intermediary, all given to the public domain.
- **The preservation community.** BetaCraft, [Omniarchive](https://omniarchive.uk/),
  [MCArchive](https://mcarchive.net/), the [Internet Archive](https://archive.org/) collections,
  [BetterJSONs](https://github.com/MCPHackers/BetterJSONs), the
  [MCPHackers library mirror](https://mcphackers.org/libraries/), and everyone who kept old
  launchers, JARs, version JSONs, loaders and mods downloadable. Several of Worldline's descriptors
  point at files that exist today only because they saved them.

## Fixes sent upstream

Comparing the official JAR against the recompiled twin bytecode by bytecode found two Fernflower
defects that changed game behaviour after a round trip. Worldline reported both to RetroMCP and
carries a patch for each until releases include the fixes.

| Defect | What went wrong | Upstream |
| --- | --- | --- |
| NaN comparison bias | Float and double comparisons lost their NaN bias, so `!(a <= b)` became `a > b`; 132 sites in b1.7.3 behaved differently when an operand was NaN | [RetroMCP-Java #263](https://github.com/MCPHackers/RetroMCP-Java/issues/263), fixed in [MCPHackers/Fernflower@1178fac](https://github.com/MCPHackers/Fernflower/commit/1178fac070aff96bf80c5d2009fe3a29620bef03) |
| Float reassociation | `a + (b + c)` and `a * (b * c)` lost their parentheses for float and double, changing results by one ULP | [RetroMCP-Java #264](https://github.com/MCPHackers/RetroMCP-Java/issues/264), open |

The details are in [recompile defects](../concepts/recompile-defects.md) and
[float and double recompile defects](recompile-fp-arithmetic.md).
