# Third-party notices

Worldline is MIT-licensed (see [LICENSE](LICENSE)). This file lists every outside component Worldline
downloads, builds, runs, links against, patches or uses as reference, with its license, where it
comes from and how Worldline uses it. The warmer version, with what each project made possible, is
the [credits page](docs/reference/credits.md).

Licenses were read from each upstream repository, POM or archive on 2026-12-01. "Not stated" means
no license file or metadata was found upstream.

## What Worldline redistributes

Worldline's tracked tree and its TestKit release JARs carry Worldline's own code, descriptors,
hashes and evidence. Third-party material in the tree is limited to:

| Material | Where | License and notice |
| --- | --- | --- |
| Modified Fernflower lines (two patch files) | `toolchains/fernflower-fp-nan.patch`, `toolchains/fernflower-fp-assoc.patch` | Apache-2.0; notice and statement of changes in [`toolchains/NOTICE`](toolchains/NOTICE) |
| Launcher version metadata (library names, URLs, SHA-1 hashes) | `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json`, `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Taken from the MCPHackers version JSONs; the upstream repository states no license. Factual metadata only, no code |
| API-compatible stand-ins for LWJGL 2, Paulscode SoundSystem and JUnit Jupiter class and constant names | `oracles/*/headless/`, `oracles/rendering/gl/`, `games/1.2.5/adapters/boot/gl/`, `games/b1.7.3/adapters/client/headless-src/`, `platform/engine-api/src/test/java/org/junit/` | Written for Worldline. They match the public names and constant values the game links against; no upstream code is copied |
| Class and member names from the RetroMCP and MCP mappings | Code, docs and evidence that name game classes | Identifiers only. No mapping files are committed; `mappings/` holds descriptors and hashes |

Worldline never commits or ships official Minecraft JARs, assets or decompiled sources, loader
archives, third-party mod archives, mapping files or toolchain binaries. The gate fails on any
tracked `.jar`, `.zip`, `.class` or `.litemod`. Everything below is fetched by the user into the
ignored `local/` tree.

## Minecraft

| Component | License | Upstream | How Worldline uses it |
| --- | --- | --- | --- |
| Minecraft Beta 1.7.3 and 1.2.5 client and server JARs, assets and libraries index | Proprietary, © Mojang AB / Microsoft. [Minecraft EULA](https://www.minecraft.net/en-us/eula), [usage guidelines](https://www.minecraft.net/en-us/usage-guidelines) | `launcher.mojang.com`, `piston-meta.mojang.com`; the b1.7.3 server JAR via [Omniarchive](https://omniarchive.uk/) | Executed as the oracle. Supplied by the user, verified by SHA-1 and SHA-256 against `artifacts/minecraft-*.properties`. Never redistributed |

Minecraft is a trademark of Mojang Synergies AB. Worldline is not affiliated with or endorsed by
Mojang or Microsoft.

## Decompile and build toolchain

| Component | License (SPDX) | Copyright | Upstream | How Worldline uses it |
| --- | --- | --- | --- | --- |
| RetroMCP-Java `9ece383` | MIT | © 2025 MCPHackers; MCP credits in [MCP-CREDITS.TXT](https://github.com/MCPHackers/RetroMCP-Java/blob/9ece383d9bfe993d763d75b503e913f0dfbd8852/MCP-CREDITS.TXT) | [github.com/MCPHackers/RetroMCP-Java](https://github.com/MCPHackers/RetroMCP-Java) ([LICENSE](https://github.com/MCPHackers/RetroMCP-Java/blob/9ece383d9bfe993d763d75b503e913f0dfbd8852/LICENSE)) | Cloned at a pinned revision and built locally (`toolchains/artifacts/retromcp.properties`); executed to build the mapped twin. Not redistributed |
| RetroDebugInjector (RDI) 1.1, bundled in RetroMCP | BSD-2-Clause | © 2021-2022 Geolykt | [github.com/MCPHackers/RetroDebugInjector](https://github.com/MCPHackers/RetroDebugInjector) | Executed inside RetroMCP (`RDInjector`). Not redistributed |
| DiffPatch, bundled in RetroMCP | MIT | MCPHackers | [github.com/MCPHackers/DiffPatch](https://github.com/MCPHackers/DiffPatch) | Executed inside RetroMCP. Not redistributed |
| mapping-io 0.9.1, bundled in RetroMCP | Apache-2.0 | FabricMC | [github.com/FabricMC/mapping-io](https://github.com/FabricMC/mapping-io) | Executed inside RetroMCP. Not redistributed |
| Jansi 2.4.2, bundled in the RetroMCP CLI | Apache-2.0 | FuseSource | [github.com/fusesource/jansi](https://github.com/fusesource/jansi) | Executed inside RetroMCP. Not redistributed |
| JSON-java (`org.json`), bundled in RetroMCP and on the game classpath | Public domain since 2022-08-24 | Sean Leary and contributors | [github.com/stleary/JSON-java](https://github.com/stleary/JSON-java) | Executed. The `20230311` build comes from the MCPHackers library mirror, which has no matching upstream tag. Not redistributed |
| Fernflower, Lassebq fork `3488141` (`io.github.lassebq:fernflower`) | Apache-2.0 (per-file headers; the fork has no LICENSE file) | © 2000-2015 JetBrains s.r.o. | [github.com/Lassebq/Fernflower](https://github.com/Lassebq/Fernflower), fork of [JetBrains/fernflower](https://github.com/JetBrains/fernflower) ([LICENSE](https://github.com/JetBrains/fernflower/blob/master/LICENSE.txt), [NOTICE](https://github.com/JetBrains/fernflower/blob/master/NOTICE.txt)) | Cloned at a pinned revision, **patched** with two Worldline patches, built and hash-verified (`toolchains/artifacts/fernflower.properties`); the patched JAR is placed ahead of RetroMCP's bundled copy. Patch lines are redistributed; see [`toolchains/NOTICE`](toolchains/NOTICE) |
| MCPHackers/Fernflower | Apache-2.0 (per-file headers; no LICENSE file) | JetBrains s.r.o., Lassebq, MCPHackers | [github.com/MCPHackers/Fernflower](https://github.com/MCPHackers/Fernflower) | Reference only: carries the upstream fix for the NaN defect Worldline reported |
| ASM 9.10.1 (`asm`, `-analysis`, `-commons`, `-tree`, `-util`) | BSD-3-Clause | © 2000-2011 INRIA, France Telecom | [asm.ow2.io](https://asm.ow2.io/) ([LICENSE](https://gitlab.ow2.org/asm/asm/-/blob/master/LICENSE.txt)) | Downloaded from Maven Central and SHA-256 verified (`loaders/artifacts/asm-*.properties`); executed inside RetroMCP and the Fabric loaders. Not redistributed |
| Eclipse Temurin JDK 21 (CI, `21.0.12+8`) and JRE/JDK 8 (local legacy loaders) | GPL-2.0-only WITH Classpath-exception-2.0 | Oracle and OpenJDK contributors; built by Eclipse Adoptium | [adoptium.net](https://adoptium.net/) | Executed. CI installs it with `actions/setup-java`; pins in `gate/quality/jdk-pins.properties`. Not redistributed |
| Gradle 9.5.1 (probe builds) and 8.14.4 (wrapper written by `worldline init`) | Apache-2.0 | Gradle Inc. | [github.com/gradle/gradle](https://github.com/gradle/gradle) | Downloaded at run time with pinned SHA-256 and executed. `worldline init` fetches the wrapper files from upstream into the user's project; Worldline does not ship them |
| Fabric Loom 1.17.20 | MIT | FabricMC | [github.com/FabricMC/fabric-loom](https://github.com/FabricMC/fabric-loom) | Gradle plugin for the StationAPI probe build. Not redistributed |
| Gradle Plugin Publish plugin 2.1.1 | Apache-2.0 | Gradle Inc. | [plugins.gradle.org](https://plugins.gradle.org/plugin/com.gradle.plugin-publish) | Build-time only, for the TestKit Gradle plugin |
| JUnit Jupiter 5.12.2 | EPL-2.0 | JUnit team | [github.com/junit-team/junit-framework](https://github.com/junit-team/junit-framework) | Test-time only, for the TestKit Gradle plugin |
| JaCoCo 0.8.12 | EPL-2.0 | © 2009 Mountainminds GmbH & Co. KG and contributors | [github.com/jacoco/jacoco](https://github.com/jacoco/jacoco) | Optional coverage runs; the user places the agent under `local/jacoco/`. Executed. Not redistributed |
| tokei 14.0.0 | MIT OR Apache-2.0 | Erin Power and contributors | [github.com/XAMPPRocky/tokei](https://github.com/XAMPPRocky/tokei) | Built from a pinned tag (`gate/quality/tokei-pins.properties`) and executed by the gate. Not redistributed |
| GitHub Actions `actions/checkout`, `actions/setup-java` | MIT | GitHub, Inc. | [github.com/actions](https://github.com/actions) | CI only |

## Game runtime libraries

These come from the launcher version JSONs and are downloaded by RetroMCP into the local workspace.
Worldline runs them with the game and never ships them.

| Component | License (SPDX) | Copyright | Upstream | How Worldline uses it |
| --- | --- | --- | --- | --- |
| LWJGL 2.9.4-nightly-20150209 (`lwjgl`, `lwjgl_util`, natives) | BSD-3-Clause | © 2002-2008 Lightweight Java Game Library Project | [github.com/LWJGL/lwjgl](https://github.com/LWJGL/lwjgl) ([LICENSE](https://github.com/LWJGL/lwjgl/blob/master/doc/LICENSE)) | Linked and executed by the game client |
| OpenAL Soft 1.15.1, shipped inside the LWJGL natives | LGPL-2.0-or-later | Chris Robinson and contributors | [github.com/kcat/openal-soft](https://github.com/kcat/openal-soft) | Executed as a native library by the client |
| JInput 2.0.5 and JUtils 1.0.0 | BSD-3-Clause (Sun BSD) | © 2003 Sun Microsystems, Inc. | [github.com/jinput/jinput](https://github.com/jinput/jinput) | Linked by the client |
| Paulscode SoundSystem 20120107, LibraryLWJGLOpenAL, LibraryJavaSound, CodecWav | SoundSystem License (custom, no SPDX id); LibraryLWJGLOpenAL also carries the LWJGL BSD notice | Paul Lamb | Archived on the Mojang and MCPHackers library mirrors | Linked by the client |
| CodecJOrbis 20230120 (MCPHackers build) with JOrbis | LGPL-2.0-or-later (JOrbis) plus the SoundSystem License (codec wrapper) | © 2000 ymnk, JCraft, Inc.; Paul Lamb | [github.com/ymnk/jorbis](https://github.com/ymnk/jorbis) | Linked by the client |
| LaunchWrapper 1.3.0 | MIT | MCPHackers | [github.com/MCPHackers/LaunchWrapper](https://github.com/MCPHackers/LaunchWrapper) | Launches the client in the mapped twin and loader runs |
| ARM and Apple-silicon native forks listed in the version JSONs | Not stated | theofficialgman, MinecraftMachina, r58Playz | Linked from the version JSONs | Not used on the Linux x86-64 hosts Worldline runs on |

## Mod loaders and their libraries

All are downloaded by the user, verified against `loaders/artifacts/*.properties` (bytes and
SHA-256, `redistributable=false`) and executed locally. None is redistributed.

| Component | License (SPDX) | Copyright | Upstream | Notes |
| --- | --- | --- | --- | --- |
| ModLoader for b1.7.3 | Not stated; treated as all rights reserved | Risugami | Preserved copy on the Internet Archive | No license in the archive. Fetched by the user only |
| ModLoaderMP client and server for b1.7.3 | Not stated; treated as all rights reserved | SDK; server port by community authors | Preserved copies on MCArchive and the Internet Archive | No license in the archives. Fetched by the user only |
| Minecraft Forge 1.0.6 client (b1.7.3) | Minecraft Forge Public Licence 1.0 (`LicenseRef-MFPL-1.0`) | Eloraam, FlowerChild, SpaceToad, LexManos and contributors | SourceForge `minecraftforge` project | The 1.0.6 archive ships a credits file but no license text |
| Minecraft Forge 3.3.8.152 server (1.2.5), including Forge Mod Loader | Forge: `LicenseRef-MFPL-1.0`. FML: LGPL-2.1-or-later | LexManos and contributors; FML by cpw | [maven.minecraftforge.net](https://maven.minecraftforge.net/), [github.com/MinecraftForge/MinecraftForge](https://github.com/MinecraftForge/MinecraftForge), [github.com/cpw/FML](https://github.com/cpw/FML) | Both license texts are inside the archive |
| Fabric Loader 0.19.3 | Apache-2.0 | FabricMC | [github.com/FabricMC/fabric-loader](https://github.com/FabricMC/fabric-loader) | Runs Babric/StationAPI and Ornithe twins |
| MixinExtras 0.5.4 (nested in Fabric Loader) | MIT | © 2022 LlamaLad7 | [github.com/LlamaLad7/MixinExtras](https://github.com/LlamaLad7/MixinExtras) | Loaded by Fabric Loader |
| Sponge Mixin 0.17.3+mixin.0.8.7 (Fabric fork) | MIT | SpongePowered and contributors; FabricMC | [github.com/FabricMC/Mixin](https://github.com/FabricMC/Mixin), [github.com/SpongePowered/Mixin](https://github.com/SpongePowered/Mixin) | Loaded by Fabric Loader |
| StationAPI 2.0.0-alpha.6.5 | MIT | © 2022 Modification Station | [github.com/ModificationStation/StationAPI](https://github.com/ModificationStation/StationAPI) | Its JAR nests DataFixerUpper (MIT, Mojang), fastutil (Apache-2.0), Caffeine (Apache-2.0) and other libraries; all stay in `local/` |
| babric-loom-extension 1.17.4 | Descriptor says MIT; upstream states no license | Babric | [github.com/babric/babric-loom-plugin](https://github.com/babric/babric-loom-plugin) | Gradle plugin for the StationAPI probe build |
| Guava 33.2.1-jre, failureaccess 1.0.2 | Apache-2.0 | Google LLC | [github.com/google/guava](https://github.com/google/guava) | Loader library |
| Gson 2.10.1 | Apache-2.0 | Google LLC | [github.com/google/gson](https://github.com/google/gson) | Loader library |
| Apache Commons IO 2.11.0, Commons Lang 3.12.0 | Apache-2.0 | The Apache Software Foundation | [commons.apache.org](https://commons.apache.org/) | Loader library |
| Apache Log4j 2.17.2 (`api`, `core`, `slf4j18-impl`) | Apache-2.0 | The Apache Software Foundation | [github.com/apache/logging-log4j2](https://github.com/apache/logging-log4j2) | Loader library |
| SLF4J API 2.0.9 | MIT | QOS.ch | [github.com/qos-ch/slf4j](https://github.com/qos-ch/slf4j) | Loader library |

## Mappings

Worldline downloads these with pinned SHA-256 into `local/mappings/` and reads them as data. No
mapping file is committed.

| Component | License (SPDX) | Copyright | Upstream | How Worldline uses it |
| --- | --- | --- | --- | --- |
| RetroMCP mappings for b1.7.3 and 1.2.5 (`versionsV2/*.zip`) | Repository: MIT (© 2022 MCPHackers). The names descend from MCP, whose terms are not stated in the data | MCPHackers; MCP team (Searge, ProfMobius, Fesh0r, IngisKahn and others) | [github.com/MCPHackers/MCPHackers.github.io](https://github.com/MCPHackers/MCPHackers.github.io) | Data read by RetroMCP; Worldline pins the generated tiny file by hash (`games/b1.7.3/mappings/retromcp-generated.properties`) |
| Original Minecraft Coder Pack (MCP) | Not stated in a form Worldline can cite | Searge, ProfMobius, Fesh0r, IngisKahn and the MCP team | Credited in RetroMCP's MCP-CREDITS.TXT | Reference only, through RetroMCP |
| Calamus intermediary gen2, b1.7.3 and 1.2.5 | CC0-1.0 | OrnitheMC | [github.com/OrnitheMC/calamus](https://github.com/OrnitheMC/calamus) | Data for the Ornithe twin, the symbol graph and the era-delta correspondence (`mappings/*/calamus-intermediary-gen2.properties`) |
| Feather gen2 b1.7.3+build.1, b1.7.3+build.2 and 1.2.5+build.2 | CC0-1.0 | OrnitheMC | [github.com/OrnitheMC/feather](https://github.com/OrnitheMC/feather) | Data for the symbol graph (build.1) and readable era-delta names (build.2) |
| Nests b1.7.3 (client build.7, server build.4) and 1.2.5 (client build.10, server build.4) | CC0-1.0 | OrnitheMC | [github.com/OrnitheMC/nests](https://github.com/OrnitheMC/nests) | Inner-class data, read as data (`mappings/*/nests-*.properties`) |
| Sparrow and Raven b1.7.3 (build.2) and 1.2.5 (Sparrow build.1, Raven client build.3, server build.1) | CC0-1.0 | OrnitheMC | [github.com/OrnitheMC/sparrow-and-raven](https://github.com/OrnitheMC/sparrow-and-raven) | Generic-signature and exception data, read as data (`mappings/*/{sparrow,raven}-*.properties`) |
| Babric intermediary b1.7.3 | CC0-1.0 | Babric | [github.com/babric/intermediary](https://github.com/babric/intermediary) | Data for the Babric twin |
| Biny b1.7.3+e1fe071 | CC0-1.0 | calmilamsy and contributors | [github.com/calmilamsy/biny-mappings](https://github.com/calmilamsy/biny-mappings) | Data for the StationAPI probe build |
| Nostalgia b1.7.3+build.60 | CC0-1.0 | AlphaMode and contributors | [github.com/McHistory/nostalgia](https://github.com/McHistory/nostalgia) | Data for the symbol graph |

## Projects Worldline integrates

| Project | License | Upstream | How Worldline uses it |
| --- | --- | --- | --- |
| Butter | Not stated (no LICENSE file upstream) | [github.com/lucasrgt/Butter](https://github.com/lucasrgt/Butter) | Reference consumer of the foreign UI contract: the b1.7.3 client adapter binds Butter's `butter.testing.HostUi` test surface by reflection. No Butter code is in the tree; `games/b1.7.3/adapters/client/contract-src/foreignui/testing/` holds a neutral test host |
| BetaVault | MIT | [github.com/lucasrgt/BetaVault](https://github.com/lucasrgt/BetaVault) | Item-reference extension studied in the 1.x archive; reference only |
| Lazuli | Private repository | [github.com/lucasrgt/lazuli-mc](https://github.com/lucasrgt/lazuli-mc) | Consumer of Worldline's evidence; nothing flows back |

## Third-party mods

Worldline records mods only on the user's machine. Mod archives, descriptors that name them, their
scripts and their traces stay in the ignored `local/` tree and are never redistributed; the template
is `loaders/mods/TEMPLATE.properties.example`. Each mod keeps its own author's license, which
Worldline records in the local descriptor's `license=` field. Worldline's own probe mods under
`loaders/probes/` are MIT.

## System tools used locally

Used on the maintainer's workstation for windowed and rendering runs. Worldline does not download,
pin or distribute them.

| Tool | License | Upstream |
| --- | --- | --- |
| Mesa (llvmpipe, EGL) | MIT | [mesa3d.org](https://www.mesa3d.org/) |
| Xwayland, Xvfb | MIT (X11) | [gitlab.freedesktop.org/xorg/xserver](https://gitlab.freedesktop.org/xorg/xserver) |
| KWin | GPL-2.0-or-later | [invent.kde.org/plasma/kwin](https://invent.kde.org/plasma/kwin) |

## Archives and preservation sources

Worldline's descriptors fetch from these hosts. They preserve files; they do not license them.

- [Omniarchive](https://omniarchive.uk/): the b1.7.3 server JAR and version metadata schema.
- [Internet Archive](https://archive.org/) and [MCArchive](https://mcarchive.net/): preserved loader
  and mod archives.
- [MCPHackers library mirror](https://mcphackers.org/libraries/) and
  [BetterJSONs](https://github.com/MCPHackers/BetterJSONs) (no license stated): version JSONs and
  rebuilt libraries.
- Mojang's [libraries.minecraft.net](https://libraries.minecraft.net/).

## Provenance check (proposed)

A gate check, not yet implemented, would fail when any `*.properties` descriptor under `artifacts/`
lacks a non-empty `license=` or `upstream=` key. `license=` takes an SPDX expression or a
`LicenseRef-` id; `upstream=` takes the project's home URL, distinct from `source.url`, which is
where the bytes come from. `TEMPLATE.properties.example` would gain both keys with placeholder
values that the check rejects in a real descriptor. The check would run in the default gate next to
the runtime input descriptor check.

Today no descriptor declares `upstream=`, and these also lack `license=`:
`games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties`, `games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties`,
`games/1.2.5/artifacts/minecraft-1.2.5-client.properties`, `games/1.2.5/artifacts/minecraft-1.2.5-server.properties`,
`toolchains/artifacts/fernflower.properties`, `toolchains/artifacts/retromcp.properties`.
Outside `artifacts/`, `games/b1.7.3/mappings/calamus-intermediary-gen2.properties` and
`games/b1.7.3/mappings/retromcp-generated.properties` carry `license.url=` but no `license=`.
