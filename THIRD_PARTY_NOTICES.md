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
| Modified Fernflower lines (three patch files) | `toolchains/fernflower-fp-nan.patch`, `toolchains/fernflower-fp-assoc.patch`, `toolchains/fernflower-finally-loop.patch` | Apache-2.0; notice and statement of changes in [`toolchains/NOTICE`](toolchains/NOTICE) |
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

## Pinned descriptor URL index

Every external `http://` and `https://` URL referenced in tracked descriptors under
`games/*/artifacts`, `toolchains/`, `games/*/mappings`, `loaders/artifacts`, and
`loaders/mods`.

### Game artifacts and version manifests

| Descriptor | License | Pinned URL |
| --- | --- | --- |
| `games/1.2.5/artifacts/minecraft-1.2.5-client.properties` | Proprietary (Mojang AB / Microsoft, Minecraft EULA) | `https://launcher.mojang.com/v1/objects/4a2fac7504182a97dcbcd7560c6392d7c8139928/client.jar` |
| `games/1.2.5/artifacts/minecraft-1.2.5-client.properties` | Proprietary (Mojang AB / Microsoft, Minecraft EULA) | `https://piston-meta.mojang.com/v1/packages/5158765caf1ca14958cb6c45d52c8e09ed9b046c/1.2.5.json` |
| `games/1.2.5/artifacts/minecraft-1.2.5-server.properties` | Proprietary (Mojang AB / Microsoft, Minecraft EULA) | `https://launcher.mojang.com/v1/objects/d8321edc9470e56b8ad5c67bbd16beba25843336/server.jar` |
| `games/1.2.5/artifacts/minecraft-1.2.5-server.properties` | Proprietary (Mojang AB / Microsoft, Minecraft EULA) | `https://piston-meta.mojang.com/v1/packages/5158765caf1ca14958cb6c45d52c8e09ed9b046c/1.2.5.json` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Not stated upstream (ARM/Apple Silicon native fork) | `https://github.com/MinecraftMachina/lwjgl/releases/download/2.9.4-20150209-mmachina.2/lwjgl-platform-2.9.4-nightly-20150209-natives-osx.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Not stated upstream (ARM/Apple Silicon native fork) | `https://github.com/r58Playz/jinput-m1/raw/main/plugins/OSX/bin/jinput-platform-2.0.5.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Not stated upstream (ARM/Apple Silicon native fork) | `https://github.com/theofficialgman/lwjgl3-binaries-arm32/raw/lwjgl-2.9.4/jinput-platform-2.0.5-natives-linux.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Not stated upstream (ARM/Apple Silicon native fork) | `https://github.com/theofficialgman/lwjgl3-binaries-arm32/raw/lwjgl-2.9.4/lwjgl-platform-2.9.4-nightly-20150209-natives-linux.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Not stated upstream (ARM/Apple Silicon native fork) | `https://github.com/theofficialgman/lwjgl3-binaries-arm64/raw/lwjgl-2.9.4/jinput-platform-2.0.5-natives-linux.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Not stated upstream (ARM/Apple Silicon native fork) | `https://github.com/theofficialgman/lwjgl3-binaries-arm64/raw/lwjgl-2.9.4/lwjgl-platform-2.9.4-nightly-20150209-natives-linux.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Proprietary (Mojang AB / Microsoft, Minecraft EULA) | `https://launcher.mojang.com/v1/objects/4a2fac7504182a97dcbcd7560c6392d7c8139928/client.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Proprietary (Mojang AB / Microsoft, Minecraft EULA) | `https://launcher.mojang.com/v1/objects/8eaf5909489d9b54fd9748ddbbb4b6870a1d3de6/windows_server.exe` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Proprietary (Mojang AB / Microsoft, Minecraft EULA) | `https://launcher.mojang.com/v1/objects/d8321edc9470e56b8ad5c67bbd16beba25843336/server.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/codecwav/20101023/codecwav-20101023-sources.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/codecwav/20101023/codecwav-20101023.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/libraryjavasound/20101123/libraryjavasound-20101123-sources.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/libraryjavasound/20101123/libraryjavasound-20101123.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/librarylwjglopenal/20100824/librarylwjglopenal-20100824-sources.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/librarylwjglopenal/20100824/librarylwjglopenal-20100824.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/soundsystem/20120107/soundsystem-20120107-sources.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/soundsystem/20120107/soundsystem-20120107.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/net/java/jinput/jinput-platform/2.0.5/jinput-platform-2.0.5-natives-linux.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/net/java/jinput/jinput-platform/2.0.5/jinput-platform-2.0.5-natives-osx.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/net/java/jinput/jinput-platform/2.0.5/jinput-platform-2.0.5-natives-windows.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/net/java/jinput/jinput/2.0.5/jinput-2.0.5.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/net/java/jutils/jutils/1.0.0/jutils-1.0.0.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/org/lwjgl/lwjgl/lwjgl-platform/2.9.4-nightly-20150209/lwjgl-platform-2.9.4-nightly-20150209-natives-linux.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/org/lwjgl/lwjgl/lwjgl-platform/2.9.4-nightly-20150209/lwjgl-platform-2.9.4-nightly-20150209-natives-osx.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/org/lwjgl/lwjgl/lwjgl-platform/2.9.4-nightly-20150209/lwjgl-platform-2.9.4-nightly-20150209-natives-windows.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/org/lwjgl/lwjgl/lwjgl-platform/2.9.4-nightly-20150209/lwjgl-platform-2.9.4-nightly-20150209.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/org/lwjgl/lwjgl/lwjgl/2.9.4-nightly-20150209/lwjgl-2.9.4-nightly-20150209.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/org/lwjgl/lwjgl/lwjgl_util/2.9.4-nightly-20150209/lwjgl_util-2.9.4-nightly-20150209.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (OW2 ASM) / FabricMC Maven | `https://maven.fabricmc.net/` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (OW2 ASM) / FabricMC Maven | `https://maven.fabricmc.net/org/ow2/asm/asm-commons/9.10.1/asm-commons-9.10.1.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (OW2 ASM) / FabricMC Maven | `https://maven.fabricmc.net/org/ow2/asm/asm-tree/9.10.1/asm-tree-9.10.1.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | BSD-3-Clause (OW2 ASM) / FabricMC Maven | `https://maven.fabricmc.net/org/ow2/asm/asm/9.10.1/asm-9.10.1.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | MIT (LaunchWrapper) / Glass Launcher Maven | `https://maven.glass-launcher.net/releases/` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Not stated upstream (MCPHackers BetterJSONs) | `https://maven.glass-launcher.net/releases/org/mcphackers/launchwrapper/1.3.0/launchwrapper-1.3.0.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | LGPL-2.0-or-later (JOrbis) + SoundSystem License | `https://mcphackers.github.io/libraries/com/paulscode/codecjorbis/20230120/codecjorbis-20230120-sources.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | LGPL-2.0-or-later (JOrbis) + SoundSystem License | `https://mcphackers.github.io/libraries/com/paulscode/codecjorbis/20230120/codecjorbis-20230120.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Not stated upstream (MCPHackers BetterJSONs) | `https://mcphackers.org/BetterJSONs/jsons/assets/1.2.json` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Not stated upstream (MCPHackers BetterJSONs) | `https://mcphackers.org/libraries/` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Public domain (JSON-java) | `https://mcphackers.org/libraries/org/json/json/20230311/json-20230311.jar` |
| `games/1.2.5/artifacts/retromcp-1.2.5-version.json` | Minecraft EULA (binary) / Not stated (schema host) | `https://meta.omniarchive.uk/schemas/v1/client.schema.json` |
| `games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties` | Proprietary (Mojang AB / Microsoft, Minecraft EULA) | `https://launcher.mojang.com/v1/objects/43db9b498cb67058d2e12d394e6507722e71bb45/client.jar` |
| `games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties` | Proprietary (Mojang AB / Microsoft, Minecraft EULA) | `https://piston-meta.mojang.com/v1/packages/44f6969326bd45aa00dcd3c4ca3a7c05ebb24c04/b1.7.3.json` |
| `games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties` | Minecraft EULA (binary) / Not stated (schema host) | `https://vault.omniarchive.uk/archive/java/server-beta/b1.7/b1.7.3.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Not stated upstream (ARM/Apple Silicon native fork) | `https://github.com/MinecraftMachina/lwjgl/releases/download/2.9.4-20150209-mmachina.2/lwjgl-platform-2.9.4-nightly-20150209-natives-osx.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Not stated upstream (ARM/Apple Silicon native fork) | `https://github.com/r58Playz/jinput-m1/raw/main/plugins/OSX/bin/jinput-platform-2.0.5.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Not stated upstream (ARM/Apple Silicon native fork) | `https://github.com/theofficialgman/lwjgl3-binaries-arm32/raw/lwjgl-2.9.4/jinput-platform-2.0.5-natives-linux.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Not stated upstream (ARM/Apple Silicon native fork) | `https://github.com/theofficialgman/lwjgl3-binaries-arm32/raw/lwjgl-2.9.4/lwjgl-platform-2.9.4-nightly-20150209-natives-linux.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Not stated upstream (ARM/Apple Silicon native fork) | `https://github.com/theofficialgman/lwjgl3-binaries-arm64/raw/lwjgl-2.9.4/jinput-platform-2.0.5-natives-linux.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Not stated upstream (ARM/Apple Silicon native fork) | `https://github.com/theofficialgman/lwjgl3-binaries-arm64/raw/lwjgl-2.9.4/lwjgl-platform-2.9.4-nightly-20150209-natives-linux.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Proprietary (Mojang AB / Microsoft, Minecraft EULA) | `https://launcher.mojang.com/v1/objects/43db9b498cb67058d2e12d394e6507722e71bb45/client.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/codecwav/20101023/codecwav-20101023-sources.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/codecwav/20101023/codecwav-20101023.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/libraryjavasound/20101123/libraryjavasound-20101123-sources.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/libraryjavasound/20101123/libraryjavasound-20101123.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/librarylwjglopenal/20100824/librarylwjglopenal-20100824-sources.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/librarylwjglopenal/20100824/librarylwjglopenal-20100824.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/soundsystem/20120107/soundsystem-20120107-sources.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | SoundSystem License (LibraryLWJGLOpenAL also carries LWJGL BSD-3-Clause) | `https://libraries.minecraft.net/com/paulscode/soundsystem/20120107/soundsystem-20120107.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/net/java/jinput/jinput-platform/2.0.5/jinput-platform-2.0.5-natives-linux.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/net/java/jinput/jinput-platform/2.0.5/jinput-platform-2.0.5-natives-osx.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/net/java/jinput/jinput-platform/2.0.5/jinput-platform-2.0.5-natives-windows.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/net/java/jinput/jinput/2.0.5/jinput-2.0.5.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/net/java/jutils/jutils/1.0.0/jutils-1.0.0.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/org/lwjgl/lwjgl/lwjgl-platform/2.9.4-nightly-20150209/lwjgl-platform-2.9.4-nightly-20150209-natives-linux.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/org/lwjgl/lwjgl/lwjgl-platform/2.9.4-nightly-20150209/lwjgl-platform-2.9.4-nightly-20150209-natives-osx.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/org/lwjgl/lwjgl/lwjgl-platform/2.9.4-nightly-20150209/lwjgl-platform-2.9.4-nightly-20150209-natives-windows.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/org/lwjgl/lwjgl/lwjgl-platform/2.9.4-nightly-20150209/lwjgl-platform-2.9.4-nightly-20150209.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/org/lwjgl/lwjgl/lwjgl/2.9.4-nightly-20150209/lwjgl-2.9.4-nightly-20150209.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (natives include OpenAL Soft LGPL-2.0-or-later) | `https://libraries.minecraft.net/org/lwjgl/lwjgl/lwjgl_util/2.9.4-nightly-20150209/lwjgl_util-2.9.4-nightly-20150209.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (OW2 ASM) / FabricMC Maven | `https://maven.fabricmc.net/` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (OW2 ASM) / FabricMC Maven | `https://maven.fabricmc.net/org/ow2/asm/asm-commons/9.10.1/asm-commons-9.10.1.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (OW2 ASM) / FabricMC Maven | `https://maven.fabricmc.net/org/ow2/asm/asm-tree/9.10.1/asm-tree-9.10.1.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | BSD-3-Clause (OW2 ASM) / FabricMC Maven | `https://maven.fabricmc.net/org/ow2/asm/asm/9.10.1/asm-9.10.1.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | MIT (LaunchWrapper) / Glass Launcher Maven | `https://maven.glass-launcher.net/releases/` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Not stated upstream (MCPHackers BetterJSONs) | `https://maven.glass-launcher.net/releases/org/mcphackers/launchwrapper/1.3.0/launchwrapper-1.3.0.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | LGPL-2.0-or-later (JOrbis) + SoundSystem License | `https://mcphackers.github.io/libraries/com/paulscode/codecjorbis/20230120/codecjorbis-20230120-sources.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | LGPL-2.0-or-later (JOrbis) + SoundSystem License | `https://mcphackers.github.io/libraries/com/paulscode/codecjorbis/20230120/codecjorbis-20230120.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Not stated upstream (MCPHackers BetterJSONs) | `https://mcphackers.org/BetterJSONs/jsons/assets/b1.7.json` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Not stated upstream (MCPHackers BetterJSONs) | `https://mcphackers.org/libraries/` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Public domain (JSON-java) | `https://mcphackers.org/libraries/org/json/json/20230311/json-20230311.jar` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Minecraft EULA (binary) / Not stated (schema host) | `https://meta.omniarchive.uk/schemas/v1/client.schema.json` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Minecraft EULA (binary) / Not stated (schema host) | `https://vault.omniarchive.uk/archive/java/server-beta/b1.7/b1.7.3.exe` |
| `games/b1.7.3/artifacts/retromcp-b1.7.3-version.json` | Minecraft EULA (binary) / Not stated (schema host) | `https://vault.omniarchive.uk/archive/java/server-beta/b1.7/b1.7.3.jar` |

### Toolchain descriptors

| Descriptor | License | Pinned URL |
| --- | --- | --- |
| `toolchains/artifacts/fernflower.properties` | Apache-2.0 (per-file headers) | `https://github.com/lassebq/fernflower.git` |
| `toolchains/artifacts/game-jdk.properties` | GPL-2.0-only WITH Classpath-exception-2.0 (Temurin JDK 8) | `https://github.com/adoptium/temurin8-binaries/releases/download/jdk8u514-b01/OpenJDK8U-jdk_x64_linux_hotspot_8u514b01.tar.gz` |
| `toolchains/artifacts/retromcp.properties` | MIT | `https://github.com/MCPHackers/RetroMCP-Java.git` |

### Mapping descriptors

| Descriptor | License | Pinned URL |
| --- | --- | --- |
| `games/1.2.5/mappings/calamus-intermediary-gen2.properties` | CC0-1.0 | `https://github.com/OrnitheMC/calamus` |
| `games/1.2.5/mappings/calamus-intermediary-gen2.properties` | CC0-1.0 | `https://github.com/OrnitheMC/calamus/blob/gen2/LICENSE` |
| `games/1.2.5/mappings/calamus-intermediary-gen2.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/calamus-intermediary-gen2/1.2.5/calamus-intermediary-gen2-1.2.5-v2.jar` |
| `games/1.2.5/mappings/feather-gen2.properties` | CC0-1.0 | `https://github.com/OrnitheMC/feather` |
| `games/1.2.5/mappings/feather-gen2.properties` | CC0-1.0 | `https://github.com/OrnitheMC/feather/blob/gen2/LICENSE` |
| `games/1.2.5/mappings/feather-gen2.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/feather-gen2/1.2.5%2Bbuild.2/feather-gen2-1.2.5%2Bbuild.2-v2.jar` |
| `games/1.2.5/mappings/nests-client.properties` | CC0-1.0 | `https://github.com/OrnitheMC/nests` |
| `games/1.2.5/mappings/nests-client.properties` | CC0-1.0 | `https://github.com/OrnitheMC/nests/blob/main/LICENSE` |
| `games/1.2.5/mappings/nests-client.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/nests/1.2.5-client%2Bbuild.10/nests-1.2.5-client%2Bbuild.10.jar` |
| `games/1.2.5/mappings/nests-server.properties` | CC0-1.0 | `https://github.com/OrnitheMC/nests` |
| `games/1.2.5/mappings/nests-server.properties` | CC0-1.0 | `https://github.com/OrnitheMC/nests/blob/main/LICENSE` |
| `games/1.2.5/mappings/nests-server.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/nests/1.2.5-server%2Bbuild.4/nests-1.2.5-server%2Bbuild.4.jar` |
| `games/1.2.5/mappings/raven-client.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven` |
| `games/1.2.5/mappings/raven-client.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven/blob/main/LICENSE` |
| `games/1.2.5/mappings/raven-client.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/raven/1.2.5-client%2Bbuild.3/raven-1.2.5-client%2Bbuild.3.jar` |
| `games/1.2.5/mappings/raven-server.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven` |
| `games/1.2.5/mappings/raven-server.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven/blob/main/LICENSE` |
| `games/1.2.5/mappings/raven-server.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/raven/1.2.5-server%2Bbuild.1/raven-1.2.5-server%2Bbuild.1.jar` |
| `games/1.2.5/mappings/sparrow-client.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven` |
| `games/1.2.5/mappings/sparrow-client.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven/blob/main/LICENSE` |
| `games/1.2.5/mappings/sparrow-client.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/sparrow/1.2.5-client%2Bbuild.1/sparrow-1.2.5-client%2Bbuild.1.jar` |
| `games/1.2.5/mappings/sparrow-server.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven` |
| `games/1.2.5/mappings/sparrow-server.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven/blob/main/LICENSE` |
| `games/1.2.5/mappings/sparrow-server.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/sparrow/1.2.5-server%2Bbuild.1/sparrow-1.2.5-server%2Bbuild.1.jar` |
| `games/b1.7.3/mappings/calamus-intermediary-gen2.properties` | CC0-1.0 (see upstream LICENSE) | `https://github.com/OrnitheMC/calamus-intermediary-gen2` |
| `games/b1.7.3/mappings/calamus-intermediary-gen2.properties` | CC0-1.0 (see upstream LICENSE) | `https://github.com/OrnitheMC/calamus-intermediary-gen2/blob/main/LICENSE` |
| `games/b1.7.3/mappings/calamus-intermediary-gen2.properties` | CC0-1.0 (see upstream LICENSE) | `https://maven.ornithemc.net/releases/net/ornithemc/calamus-intermediary-gen2/b1.7.3/calamus-intermediary-gen2-b1.7.3-v2.jar` |
| `games/b1.7.3/mappings/feather-gen2-build.2.properties` | CC0-1.0 | `https://github.com/OrnitheMC/feather` |
| `games/b1.7.3/mappings/feather-gen2-build.2.properties` | CC0-1.0 | `https://github.com/OrnitheMC/feather/blob/gen2/LICENSE` |
| `games/b1.7.3/mappings/feather-gen2-build.2.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/feather-gen2/b1.7.3%2Bbuild.2/feather-gen2-b1.7.3%2Bbuild.2-v2.jar` |
| `games/b1.7.3/mappings/feather-gen2.properties` | CC0-1.0 | `https://github.com/OrnitheMC/feather` |
| `games/b1.7.3/mappings/feather-gen2.properties` | CC0-1.0 | `https://github.com/OrnitheMC/feather/blob/main/LICENSE` |
| `games/b1.7.3/mappings/feather-gen2.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/feather-gen2/b1.7.3+build.1/feather-gen2-b1.7.3+build.1-v2.jar` |
| `games/b1.7.3/mappings/nests-client.properties` | CC0-1.0 | `https://github.com/OrnitheMC/nests` |
| `games/b1.7.3/mappings/nests-client.properties` | CC0-1.0 | `https://github.com/OrnitheMC/nests/blob/main/LICENSE` |
| `games/b1.7.3/mappings/nests-client.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/nests/b1.7.3-client%2Bbuild.7/nests-b1.7.3-client%2Bbuild.7.jar` |
| `games/b1.7.3/mappings/nests-server.properties` | CC0-1.0 | `https://github.com/OrnitheMC/nests` |
| `games/b1.7.3/mappings/nests-server.properties` | CC0-1.0 | `https://github.com/OrnitheMC/nests/blob/main/LICENSE` |
| `games/b1.7.3/mappings/nests-server.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/nests/b1.7.3-server%2Bbuild.4/nests-b1.7.3-server%2Bbuild.4.jar` |
| `games/b1.7.3/mappings/nostalgia.properties` | CC0-1.0 | `https://github.com/AlphaMode/Nostalgia` |
| `games/b1.7.3/mappings/nostalgia.properties` | CC0-1.0 | `https://github.com/AlphaMode/Nostalgia/blob/7e60ac33973c21553b5e40e94ad2773453b9153d/LICENSE` |
| `games/b1.7.3/mappings/nostalgia.properties` | CC0-1.0 | `https://mvn.devos.one/releases/me/alphamode/nostalgia/b1.7.3+build.60/nostalgia-b1.7.3+build.60-v2.jar` |
| `games/b1.7.3/mappings/raven-client.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven` |
| `games/b1.7.3/mappings/raven-client.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven/blob/main/LICENSE` |
| `games/b1.7.3/mappings/raven-client.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/raven/b1.7.3-client%2Bbuild.2/raven-b1.7.3-client%2Bbuild.2.jar` |
| `games/b1.7.3/mappings/raven-server.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven` |
| `games/b1.7.3/mappings/raven-server.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven/blob/main/LICENSE` |
| `games/b1.7.3/mappings/raven-server.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/raven/b1.7.3-server%2Bbuild.2/raven-b1.7.3-server%2Bbuild.2.jar` |
| `games/b1.7.3/mappings/retromcp-generated.properties` | MIT (RetroMCP-Java repository; MCP names unstated) | `https://github.com/MCPHackers/RetroMCP-Java` |
| `games/b1.7.3/mappings/retromcp-generated.properties` | MIT (RetroMCP-Java repository; MCP names unstated) | `https://github.com/MCPHackers/RetroMCP-Java/blob/9ece383d9bfe993d763d75b503e913f0dfbd8852/LICENSE` |
| `games/b1.7.3/mappings/retromcp-generated.properties` | MIT (RetroMCP-Java repository; MCP names unstated) | `https://github.com/MCPHackers/RetroMCP-Java/blob/9ece383d9bfe993d763d75b503e913f0dfbd8852/MCP-CREDITS.TXT` |
| `games/b1.7.3/mappings/sparrow-client.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven` |
| `games/b1.7.3/mappings/sparrow-client.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven/blob/main/LICENSE` |
| `games/b1.7.3/mappings/sparrow-client.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/sparrow/b1.7.3-client%2Bbuild.2/sparrow-b1.7.3-client%2Bbuild.2.jar` |
| `games/b1.7.3/mappings/sparrow-server.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven` |
| `games/b1.7.3/mappings/sparrow-server.properties` | CC0-1.0 | `https://github.com/OrnitheMC/sparrow-and-raven/blob/main/LICENSE` |
| `games/b1.7.3/mappings/sparrow-server.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/sparrow/b1.7.3-server%2Bbuild.2/sparrow-b1.7.3-server%2Bbuild.2.jar` |

### Loader and library descriptors

| Descriptor | License | Pinned URL |
| --- | --- | --- |
| `loaders/artifacts/asm-9.10.1.properties` | BSD-3-Clause | `https://repo1.maven.org/maven2/org/ow2/asm/asm/9.10.1/asm-9.10.1.jar` |
| `loaders/artifacts/asm-analysis-9.10.1.properties` | BSD-3-Clause | `https://repo1.maven.org/maven2/org/ow2/asm/asm-analysis/9.10.1/asm-analysis-9.10.1.jar` |
| `loaders/artifacts/asm-commons-9.10.1.properties` | BSD-3-Clause | `https://repo1.maven.org/maven2/org/ow2/asm/asm-commons/9.10.1/asm-commons-9.10.1.jar` |
| `loaders/artifacts/asm-tree-9.10.1.properties` | BSD-3-Clause | `https://repo1.maven.org/maven2/org/ow2/asm/asm-tree/9.10.1/asm-tree-9.10.1.jar` |
| `loaders/artifacts/asm-util-9.10.1.properties` | BSD-3-Clause | `https://repo1.maven.org/maven2/org/ow2/asm/asm-util/9.10.1/asm-util-9.10.1.jar` |
| `loaders/artifacts/babric-intermediary-b1.7.3.properties` | CC0-1.0 | `https://maven.glass-launcher.net/babric/babric/intermediary-upstream/b1.7.3/intermediary-upstream-b1.7.3-v2.jar` |
| `loaders/artifacts/babric-loom-extension-1.17.4.properties` | MIT | `https://maven.glass-launcher.net/babric/babric/babric-loom-extension/1.17.4/babric-loom-extension-1.17.4.jar` |
| `loaders/artifacts/biny-b1.7.3-e1fe071.properties` | CC0-1.0 | `https://maven.glass-launcher.net/releases/net/glasslauncher/biny/b1.7.3+e1fe071/biny-b1.7.3+e1fe071-v2.jar` |
| `loaders/artifacts/calamus-intermediary-gen2-1.2.5.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/calamus-intermediary-gen2/1.2.5/calamus-intermediary-gen2-1.2.5-v2.jar` |
| `loaders/artifacts/calamus-intermediary-gen2-b1.7.3.properties` | CC0-1.0 | `https://maven.ornithemc.net/releases/net/ornithemc/calamus-intermediary-gen2/b1.7.3/calamus-intermediary-gen2-b1.7.3-v2.jar` |
| `loaders/artifacts/commons-io-2.11.0.properties` | Apache-2.0 | `https://repo1.maven.org/maven2/commons-io/commons-io/2.11.0/commons-io-2.11.0.jar` |
| `loaders/artifacts/commons-lang3-3.12.0.properties` | Apache-2.0 | `https://repo1.maven.org/maven2/org/apache/commons/commons-lang3/3.12.0/commons-lang3-3.12.0.jar` |
| `loaders/artifacts/fabric-loader-0.19.3.properties` | Apache-2.0 | `https://maven.fabricmc.net/net/fabricmc/fabric-loader/0.19.3/fabric-loader-0.19.3.jar` |
| `loaders/artifacts/failureaccess-1.0.2.properties` | Apache-2.0 | `https://repo1.maven.org/maven2/com/google/guava/failureaccess/1.0.2/failureaccess-1.0.2.jar` |
| `loaders/artifacts/forge-1.0.6-client-b1.7.3.properties` | Minecraft-Forge-Public-License-1.0 | `https://downloads.sourceforge.net/project/minecraftforge/1.0.6/minecraftforge-client-1.0.6.zip` |
| `loaders/artifacts/forge-3.3.8.152-client-1.2.5.properties` | Minecraft-Forge-Public-License-1.0 | `https://maven.minecraftforge.net/net/minecraftforge/forge/1.2.5-3.3.8.152/forge-1.2.5-3.3.8.152-client.zip` |
| `loaders/artifacts/forge-3.3.8.152-server-1.2.5.properties` | Minecraft-Forge-Public-License-1.0 | `https://maven.minecraftforge.net/net/minecraftforge/forge/1.2.5-3.3.8.152/forge-1.2.5-3.3.8.152-server.zip` |
| `loaders/artifacts/gson-2.10.1.properties` | Apache-2.0 | `https://repo1.maven.org/maven2/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar` |
| `loaders/artifacts/guava-33.2.1.properties` | Apache-2.0 | `https://repo1.maven.org/maven2/com/google/guava/guava/33.2.1-jre/guava-33.2.1-jre.jar` |
| `loaders/artifacts/log4j-api-2.17.2.properties` | Apache-2.0 | `https://repo1.maven.org/maven2/org/apache/logging/log4j/log4j-api/2.17.2/log4j-api-2.17.2.jar` |
| `loaders/artifacts/log4j-core-2.17.2.properties` | Apache-2.0 | `https://repo1.maven.org/maven2/org/apache/logging/log4j/log4j-core/2.17.2/log4j-core-2.17.2.jar` |
| `loaders/artifacts/log4j-slf4j18-impl-2.17.2.properties` | Apache-2.0 | `https://repo1.maven.org/maven2/org/apache/logging/log4j/log4j-slf4j18-impl/2.17.2/log4j-slf4j18-impl-2.17.2.jar` |
| `loaders/artifacts/modloader-b1.7.3.properties` | All-Rights-Reserved (Risugami) | `https://archive.org/download/minecraftbeta1.7.3modarchive/Minecraft%20Beta%201.7.3%20Mod%20Archive.zip/ModLoader_B1.7.3_b173.zip` |
| `loaders/artifacts/modloadermp-client-b1.7.3.properties` | All-Rights-Reserved (SDK/Jamioflan) | `https://mcarchive.net/mods/modloadermp?gvsn=b1.7.3` |
| `loaders/artifacts/modloadermp-server-b1.7.3.properties` | All-Rights-Reserved (SDK/Jamioflan) | `https://archive.org/download/minecraftbeta1.7.3modarchive/Minecraft%20Beta%201.7.3%20Mod%20Archive.zip/ModLoaderMp_1.7.3_Unofficial_Server_v2_b173.zip` |
| `loaders/artifacts/slf4j-api-2.0.9.properties` | MIT | `https://repo1.maven.org/maven2/org/slf4j/slf4j-api/2.0.9/slf4j-api-2.0.9.jar` |
| `loaders/artifacts/sponge-mixin-0.17.3.properties` | MIT | `https://maven.fabricmc.net/net/fabricmc/sponge-mixin/0.17.3+mixin.0.8.7/sponge-mixin-0.17.3+mixin.0.8.7.jar` |
| `loaders/artifacts/stationapi-2.0.0-alpha.6.5.properties` | MIT | `https://maven.glass-launcher.net/releases/net/modificationstation/StationAPI/2.0.0-alpha.6.5/StationAPI-2.0.0-alpha.6.5.jar` |

### Tracked third-party mod descriptors

| Descriptor | License | Pinned URL |
| --- | --- | --- |
| `loaders/mods/accessoryapi-0.9.1-b1.7.3.properties` | CC0-1.0 | `https://cdn.modrinth.com/data/K9k9gNxR/versions/jM7Qrpuf/accessoryapi-0.9.1%2Bmcb1.7.3-babric.jar` |
| `loaders/mods/aether-1.6.0-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/9XSScuqN/versions/zHL8yOyT/aether-1.6.0.jar` |
| `loaders/mods/animalbreeding-1.2.2-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/QM2ZiCZT/versions/jbEPJ3P4/animal_breeding-1.2.2.jar` |
| `loaders/mods/battletower-1.1-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/CSIAD7FR/versions/NliiD4Oc/stapi-battletower-1.1.jar` |
| `loaders/mods/betatweaks-server-1.0-b1.7.3.properties` | All-Rights-Reserved (rekadoodle) | `https://github.com/rekadoodle/BetaTweaks/releases/download/v1.2/b1.7.3.BetaTweaks.v1.SERVER.zip` |
| `loaders/mods/betterthanwolves-3.0.2-b1.7.3.properties` | CC-BY-4.0 | `https://cdn.modrinth.com/data/BYWGyRsH/versions/BgcH58Ix/fabric-betterthanwolves-3.0.2.jar` |
| `loaders/mods/bhcreative-0.4.9-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/MTea0HEh/versions/reBNQY2O/BHCreative-0.4.9.jar` |
| `loaders/mods/buildcraft-builders-client-3.1.5-1.2.5.properties` | MMPL-1.0 (SpaceToad) | `https://cdn.modrinth.com/data/UU9bGx2s/versions/5VZxmWah/buildcraft-client-B-builders-3.1.5.zip` |
| `loaders/mods/buildcraft-core-client-3.1.5-1.2.5.properties` | MMPL-1.0 (SpaceToad) | `https://cdn.modrinth.com/data/2YsMgHdw/versions/Q4FdXkdl/buildcraft-client-A-core-3.1.5.zip` |
| `loaders/mods/buildcraft-energy-client-3.1.5-1.2.5.properties` | MMPL-1.0 (SpaceToad) | `https://cdn.modrinth.com/data/dIwAzrx4/versions/nsH6fBVi/buildcraft-client-B-energy-3.1.5.zip` |
| `loaders/mods/buildcraft-factory-client-3.1.5-1.2.5.properties` | MMPL-1.0 (SpaceToad) | `https://cdn.modrinth.com/data/6ZxBsmnh/versions/F9wkKfpO/buildcraft-client-B-factory-3.1.5.zip` |
| `loaders/mods/buildcraft-silicon-client-3.1.5-1.2.5.properties` | MMPL-1.0 (SpaceToad) | `https://cdn.modrinth.com/data/ZV2Zwqln/versions/yEzHMFM6/buildcraft-client-C-silicon-3.1.5.zip` |
| `loaders/mods/buildcraft-transport-client-3.1.5-1.2.5.properties` | MMPL-1.0 (SpaceToad) | `https://cdn.modrinth.com/data/qhId80ii/versions/W7Gqgnwg/buildcraft-client-B-transport-3.1.5.zip` |
| `loaders/mods/campfire-2.0.1-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/txDuuimu/versions/OIYNJ2hU/CampFireBlock-2.0.1-babric.jar` |
| `loaders/mods/codechickencore-server-0.5.3-1.2.5.properties` | All-Rights-Reserved (ChickenBones) | `https://chickenbones.net/Files/Old_Versions/1.2.5/CodeChickenCore-Server%200.5.3.zip` |
| `loaders/mods/cosmeticarmor-1.0.1-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/Q7PMutRR/versions/honmc4iU/cosmetic-armor-1.0.1-b1.7.3.jar` |
| `loaders/mods/customplayermodels-0.6.27a-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/h1E7sQNL/versions/Lam1mD8D/CustomPlayerModels-b1.7.3-0.6.27a.jar` |
| `loaders/mods/dragonmount-client-0.83-1.2.5.properties` | All-Rights-Reserved | `https://cdn.modrinth.com/data/Yd8aqaKC/versions/U8FLUXik/dragonmount_v0.83_mc1.2.5.jar` |
| `loaders/mods/dungeonsdelight-1.0.0-b1.7.3.properties` | LicenseRef-AZURUNE-License | `https://cdn.modrinth.com/data/qPfNr476/versions/4aMGBBJy/dungeonsdelight-beta-1.0.0.jar` |
| `loaders/mods/ee2-client-1.4.6.7-1.2.5.properties` | All-Rights-Reserved | `https://cdn.modrinth.com/data/B7nASDS6/versions/PqhlxyfZ/EE2ClientV1.4.6.7.jar` |
| `loaders/mods/elementalarrows-1.2.0-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/zLoRiLFh/versions/WFRKKX59/elementalarrows-1.2.0.jar` |
| `loaders/mods/elementalcreepers-1.9.0-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/pspD5n3C/versions/6miYTmSY/elementalcreepers-1.9.0.jar` |
| `loaders/mods/elevators-1.1.1-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/OkNRCaLp/versions/lZB74ZRH/elevators-1.1.1.jar` |
| `loaders/mods/enderstorage-client-1.1.5-1.2.5.properties` | MIT | `https://cdn.modrinth.com/data/BbrHg80P/versions/gLlv1GPr/EnderStorage-Client%201.1.5.zip` |
| `loaders/mods/enderstorage-server-1.1.3-1.2.5.properties` | All-Rights-Reserved (ChickenBones) | `https://chickenbones.net/Files/Old_Versions/1.2.5/EnderStorage-Server%201.1.3.zip` |
| `loaders/mods/extrabees-client-1.3.2d-1.2.5.properties` | LGPL-3.0-only | `https://cdn.modrinth.com/data/jcZf13lh/versions/YQfb9dct/extrabees-1.3.2d_exp.jar` |
| `loaders/mods/farnutil-3.7.2-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/mHleZJCf/versions/p3aofkF2/FarnUtil-3.7.2-babric.jar` |
| `loaders/mods/finalbeta-3.0.0-b1.7.3.properties` | GPL-3.0-only | `https://cdn.modrinth.com/data/8FPGZ8ua/versions/GfHYBOlY/FinalBeta-3.0.0.jar` |
| `loaders/mods/forestry-client-1.4.8.6-1.2.5.properties` | All-Rights-Reserved (SirSengir) | `https://cdn.modrinth.com/data/MHni9gjy/versions/zbGklbl8/forestry-client-A-1.4.8.6.jar` |
| `loaders/mods/forestry-client-1.4.8.7-bc2.2-1.2.5.properties` | All-Rights-Reserved (SirSengir) | `https://cdn.modrinth.com/data/MHni9gjy/versions/bnJncEUr/forestry-client-A-1.4.8.7_bc2.2.jar` |
| `loaders/mods/honeybees-1.0.3-b1.7.3.properties` | LGPL-3.0-or-later | `https://cdn.modrinth.com/data/apyVxna8/versions/83Nkdt8k/honeybees-1.0.3.jar` |
| `loaders/mods/ic2-client-1.103-1.2.5.properties` | All-Rights-Reserved (IC2 Dev Team) | `http://wiki.industrial-craft.net/Downloadfiles/IndustrialCraft%C2%B2/industrialcraft-2-client_1.103.jar` |
| `loaders/mods/immibiscore-client-50.2.4-1.2.5.properties` | MIT | `https://cdn.modrinth.com/data/iwfxqPXL/versions/8Z6PBNVE/immibis-core_50.2.4_for_1.2.5-client.jar` |
| `loaders/mods/ironchests-server-3.8.0.40-1.2.5.properties` | GPL-3.0 (cpw) | `https://archive.org/download/minecraft-1.2.5-mods-archive-20221007-t-205836-z-001/Minecraft%201.2.5%20Mods%20Archive-20221007T205836Z-001.zip/Minecraft%201.2.5%20Mods%20Archive%2Fmod_ironchests-server-3.8.0.40.zip` |
| `loaders/mods/logisticspipes-client-bc3-0.2.5b-1.2.5.properties` | All-Rights-Reserved | `https://b2.mcarchive.net/file/mcarchive/f61fc5e2ad079a8821d74754a1479b9123092e7ec88b3ad5aa929fea010b7777/LogisticsPipes-BC3-0.2.5B.zip` |
| `loaders/mods/mapsandframes-0.3.0-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/4emckuTX/versions/rzMT9y1Y/maps-and-frames-0.3.0.jar` |
| `loaders/mods/mocreatures-1.0.7-b1.7.3.properties` | GPL-3.0-only | `https://cdn.modrinth.com/data/brNHDqQ2/versions/T6uXgx8K/stapi-mocreatures-1.0.7.jar` |
| `loaders/mods/oldandornate-1.3.0-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/UlmNW8EX/versions/El9IZLVj/OldAndOrnate-1.3.0.jar` |
| `loaders/mods/paxromana-1.0.2-b1.7.3.properties` | LGPL-3.0-or-later | `https://cdn.modrinth.com/data/EPCZyBP2/versions/xfPmqRA8/paxromana-1.0.2.jar` |
| `loaders/mods/railcraft-server-5.3.3-1.2.5.properties` | All-Rights-Reserved (CovertJaguar) | `https://b2.mcarchive.net/file/mcarchive/d10f0bcd96501d51e6ba9515fe9c64070e351cd7824aafca36d80df91400c7ce/Railcraft_Server_5.3.3.zip` |
| `loaders/mods/redpower-control-client-2.0pr5b2-1.2.5.properties` | All-Rights-Reserved | `https://cdn.modrinth.com/data/DOZx3646/versions/hi8LQP7o/RedPowerControl-2.0pr5b2.zip` |
| `loaders/mods/redpower-core-client-2.0pr5b2-1.2.5.properties` | All-Rights-Reserved | `https://cdn.modrinth.com/data/MOPtsKHD/versions/WUJy08Hy/RedPowerCore-2.0pr5b2.zip` |
| `loaders/mods/redpower-lighting-client-2.0pr5b2-1.2.5.properties` | All-Rights-Reserved | `https://cdn.modrinth.com/data/5WfAV8yL/versions/8RXXEoL6/RedPowerLighting-2.0pr5b2.zip` |
| `loaders/mods/redpower-logic-client-2.0pr5b2-1.2.5.properties` | All-Rights-Reserved | `https://cdn.modrinth.com/data/gZ5BXQmu/versions/pIz3Ex91/RedPowerLogic-2.0pr5b2.zip` |
| `loaders/mods/redpower-machine-client-2.0pr5b2-1.2.5.properties` | All-Rights-Reserved | `https://cdn.modrinth.com/data/9UjIHiNY/versions/S1D7pFhJ/RedPowerMachine-2.0pr5b2.zip` |
| `loaders/mods/redpower-wiring-client-2.0pr5b2-1.2.5.properties` | All-Rights-Reserved | `https://cdn.modrinth.com/data/suyT5PA6/versions/hiLkFFSB/RedPowerWiring-2.0pr5b2.zip` |
| `loaders/mods/redpower-world-client-2.0pr5b2-1.2.5.properties` | All-Rights-Reserved | `https://cdn.modrinth.com/data/3QhbRV3Y/versions/DdaIcAX6/RedPowerWorld-2.0pr5b2.zip` |
| `loaders/mods/retrotweaks-0.1.2-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/eNkKSCqt/versions/gOpMLh4j/retrotweaks-0.1.2-babric.jar` |
| `loaders/mods/sdk-0.4.4-b1.7.3.properties` | All-Rights-Reserved | `https://cdn.modrinth.com/data/EhszA3F4/versions/21gYNGDP/SDK-MOD-0.4.4.jar` |
| `loaders/mods/sdk-api-0.9.0-b1.7.3.properties` | All-Rights-Reserved | `https://cdn.modrinth.com/data/vOYueNHd/versions/daNSOAWO/sdk-api-0.9.0.jar` |
| `loaders/mods/snowgolem-1.1-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/UBNwGlxX/versions/MIiFsVyv/SnowGolemStationAPI-1.1.jar` |
| `loaders/mods/spookysquashlands-0.3.0-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/5ZkIYC9Z/versions/KHxHDOzX/spookysquashlands-0.3.0.jar` |
| `loaders/mods/tropicraft-0.13.4-b1.7.3.properties` | LicenseRef-MIT-MPL-2.0 | `https://cdn.modrinth.com/data/NyAJw76z/versions/oqx9d1PL/Tropicraft-0.13.4.jar` |
| `loaders/mods/tubestuff-client-50.1.4-1.2.5.properties` | MIT | `https://cdn.modrinth.com/data/LUTnCekN/versions/74fijYcb/tubestuff_50.1.4_for_1.2.5-client.jar` |
| `loaders/mods/uncraftingtable-1.3-b1.7.3.properties` | All-Rights-Reserved | `https://cdn.modrinth.com/data/tRtQjNO2/versions/TpTTwcEX/Arda%27s%20Uncrafting%20Table%201.3%20%5BBABRIC%5D%20%5BB1.7.3%5D.jar` |
| `loaders/mods/vbe-0.2.19-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/JaNNlkAd/versions/SgdcCBBu/vbe-0.2.19.jar` |
| `loaders/mods/zastavkaapi-1.1.2-b1.7.3.properties` | MIT | `https://cdn.modrinth.com/data/KOFg5p9n/versions/OQqQF9jG/ZastavkaAPI-1.1.2.jar` |
