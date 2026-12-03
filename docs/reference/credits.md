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
  [the notice](../../tools/toolchains/NOTICE).
- **[ASM](https://asm.ow2.io/)** by OW2 (BSD-3-Clause). The bytecode library under RetroMCP and
  the Fabric loaders.
- **[DiffPatch](https://github.com/MCPHackers/DiffPatch)** (MIT),
  **[mapping-io](https://github.com/FabricMC/mapping-io)** (Apache-2.0),
  **[Jansi](https://github.com/fusesource/jansi)** (Apache-2.0) and
  **[JSON-java](https://github.com/stleary/JSON-java)** (public domain), all inside RetroMCP.

## Running the game

- **[LWJGL 2](https://github.com/LWJGL/lwjgl)** (BSD-3-Clause). The display, input and OpenAL
  binding the client is written against. Some of Worldline's headless runs replace it
  with small API-compatible stand-ins.
- **[OpenAL Soft](https://github.com/kcat/openal-soft)** by Chris Robinson (LGPL-2.0-or-later).
  The audio library inside the LWJGL natives.
- **[JInput](https://github.com/jinput/jinput)** (BSD-3-Clause). Controller input for the client.
- **Paulscode SoundSystem** and its codecs by Paul Lamb, with
  **[JOrbis](https://github.com/ymnk/jorbis)** by JCraft (LGPL-2.0-or-later). The client's sound
  engine.
- **[LaunchWrapper](https://github.com/MCPHackers/LaunchWrapper)** by MCPHackers (MIT). Starts the
  client in the mapped twin.
- **[Eclipse Temurin](https://adoptium.net/)** by Eclipse Adoptium (GPL-2.0 with Classpath
  Exception). The JDKs for CI, the gate and the legacy loaders.

## Mod loaders

- **ModLoader** by Risugami, and **ModLoaderMP** by SDK and the server-port authors. The loaders
  most Beta mods were written for. Their releases carry no license, so Worldline only describes and
  verifies them; users fetch them themselves.
- **[Minecraft Forge](https://github.com/MinecraftForge/MinecraftForge)** by LexManos, Eloraam,
  SpaceToad, FlowerChild and contributors (Minecraft Forge Public Licence 1.0), with
  **[Forge Mod Loader](https://github.com/cpw/FML)** by cpw (LGPL-2.1-or-later). The 1.0.6 client
  for b1.7.3 and the 3.3.8.152 server for 1.2.5.
- **[Fabric Loader](https://github.com/FabricMC/fabric-loader)** by FabricMC (Apache-2.0),
  **[Mixin](https://github.com/SpongePowered/Mixin)** by SpongePowered and its
  [Fabric fork](https://github.com/FabricMC/Mixin) (MIT), and
  **[MixinExtras](https://github.com/LlamaLad7/MixinExtras)** by LlamaLad7 (MIT). The loader under
  both the Babric and the Ornithe twins.
- **[StationAPI](https://github.com/ModificationStation/StationAPI)** by Modification Station (MIT).
  The Babric-era modding API Worldline records as a loader variant.
- **[Babric](https://babric.github.io/)**: the intermediary, the Loom extension and the tooling that
  bring Fabric to Beta 1.7.3.
- **[Ornithe](https://ornithemc.net/)**: Calamus and Feather, the other Fabric path into old
  versions, which Worldline runs as the Ornithe twins.
- **[Guava](https://github.com/google/guava)**, **[Gson](https://github.com/google/gson)**,
  **[Apache Commons](https://commons.apache.org/)**, **[Log4j](https://github.com/apache/logging-log4j2)**
  and **[SLF4J](https://github.com/qos-ch/slf4j)**. The libraries the loaders stand on.

## Mappings

- **RetroMCP mappings** by MCPHackers, published through
  [mcphackers.org](https://github.com/MCPHackers/MCPHackers.github.io). The names the mapped twin
  and most of Worldline's documentation use.
- **The original Minecraft Coder Pack** by Searge, ProfMobius, Fesh0r, IngisKahn and the MCP team.
  Almost every Beta-era name anyone uses today goes back to their work.
- **[Calamus](https://github.com/OrnitheMC/calamus)** and **[Feather](https://github.com/OrnitheMC/feather)**
  by OrnitheMC (CC0-1.0). Calamus gen2 keeps one name for a class or member across versions, which
  lets the [era-delta](era-delta.md) match 1.2.5 to Beta 1.7.3 mechanically.
- **[Nests](https://github.com/OrnitheMC/nests)** and
  **[Sparrow and Raven](https://github.com/OrnitheMC/sparrow-and-raven)** by OrnitheMC (CC0-1.0):
  the inner-class, generic-signature and exception data Ornithe restores to the obfuscated JARs.
- **[Babric intermediary](https://github.com/babric/intermediary)** (CC0-1.0) and
  **[Biny](https://github.com/calmilamsy/biny-mappings)** by calmilamsy and contributors (CC0-1.0).
- **[Nostalgia](https://github.com/McHistory/nostalgia)** by AlphaMode and contributors (CC0-1.0).

## Tooling

- **[Gradle](https://github.com/gradle/gradle)** (Apache-2.0) and
  **[Fabric Loom](https://github.com/FabricMC/fabric-loom)** (MIT). Build the probe mods and the
  TestKit Gradle plugin.
- **[JaCoCo](https://github.com/jacoco/jacoco)** by Mountainminds and contributors (EPL-2.0).
  Measures how much of the game each recorder reaches.
- **[tokei](https://github.com/XAMPPRocky/tokei)** by Erin Power (MIT OR Apache-2.0). Counts code
  lines for the gate's size budgets.
- **[JUnit](https://github.com/junit-team/junit-framework)** (EPL-2.0). Tests the TestKit Gradle
  plugin.
- **[Vitest](https://github.com/vitest-dev/vitest)** (MIT). The TestKit console reporter and spec
  style borrow its ideas; no code.
- **[Mesa](https://www.mesa3d.org/)**, Xwayland, Xvfb and KWin. Used locally for windowed and
  software-rendered runs; not distributed.

## Sibling projects

- **[Butter](https://github.com/lucasrgt/Butter)**: declarative UI for Beta 1.7.3 and the reference
  consumer of the [foreign UI contract](../guides/foreign-ui.md): the client adapter drives Butter
  screens through its test surface.
- **[BetaVault](https://github.com/lucasrgt/BetaVault)** (MIT): persistent object infrastructure for
  Beta mods, which shaped Worldline's item-reference work.
- **[Lazuli](https://github.com/lucasrgt/lazuli-mc)**: the reimplementation that tests itself
  against Worldline's evidence.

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
- **The mapping projects**: Calamus, Feather, Biny, Nostalgia and the Babric intermediary, all
  given to the public domain.
- **The preservation community.** BetaCraft, [Omniarchive](https://omniarchive.uk/),
  [MCArchive](https://mcarchive.net/), the [Internet Archive](https://archive.org/) collections and
  everyone who kept old launchers, JARs, loaders and mods downloadable. Several of Worldline's
  descriptors point at files that exist today only because they saved them.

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
