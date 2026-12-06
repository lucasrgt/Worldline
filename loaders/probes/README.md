# First-party probe mods

Worldline keeps first-party probe sources under `loaders/probes/` and pins every generated archive by
length and SHA-256 under `loaders/mods/`. No compiled `.jar`, `.zip`, or `.class` binaries live in
git; build scripts compile deterministically against pinned artifacts in `local/` and install copies
into `local/mods/<sha256>/`.

See [docs/reference/probe-mods.md](../../docs/reference/probe-mods.md) for the surface-probe catalog
and harness verification details.

## Families

| Directory | Era | Loader coverage | Purpose |
| --- | --- | --- | --- |
| `loaders/probes/modloader/` | Beta 1.7.3 | ModLoaderMP (`jar-mod`, `server` and `client`) | Deterministic seven-surface probe mod (`worldline-probe-modloader-*`) |
| `loaders/probes/stationapi/` | Beta 1.7.3 | StationAPI / Babric Knot (`universal`) | Deterministic seven-surface probe mod (`worldline-probe-stationapi`) |
| `loaders/probes/ornithe/` | Beta 1.7.3 | Ornithe Calamus gen2 / Fabric Loader (`server` and `client`) | Deterministic surface probes (`worldline-probe-ornithe*`) |
| `loaders/probes/examplemod/` | Beta 1.7.3 | Worldline controlled client (`--mod`, `B173Mod`) | The `examplemod` of the Playtest docs: `examplemod:ruby_block` and `examplemod:ruby` |
| `loaders/probes/jarmod/` | Beta 1.7.3 | ModLoaderMP (`jar-mod` pair, `server`) | A jar-mod pair whose shared helper class decides what the mod does (`worldline-probe-jarmod-a`, `-b`, and `-merged`, A then B merged by hand) |
| `loaders/probes/lazuli-loader/` | Beta 1.7.3 | lazuli-loader on Ornithe | Fixed configuration only: `modloadermp-config/` turns the ModLoaderMP adapter on with no mod |
| `loaders/probes/packdoctor/` | Beta 1.7.3, 1.2.5 | ModLoader (`mods/` and `jar-mod`), ModLoaderMP, StationAPI, Forge 1.2.5 | Reproducible failure and behavior fixtures for Pack Doctor (107 archives); see [packdoctor/README.md](packdoctor/README.md) |

## Verification commands

```bash
# Verify every descriptor under loaders/artifacts/ and loaders/mods/ against local/mods/
java -Xmx1g loaders/probes/VerifyArtifacts.java

# Surface probe reproducible builds
java -Xmx512m loaders/probes/modloader/BuildModLoaderProbe.java --side all --install --verify-reproducible
java -Xmx512m loaders/probes/stationapi/BuildStationApiProbe.java --install --verify-reproducible
java -Xmx1g loaders/probes/ornithe/BuildOrnitheProbe.java --install --verify-reproducible
java -Xmx512m loaders/probes/jarmod/BuildJarModProbes.java --install --verify-reproducible

# Pack Doctor probe builds and offline smoke checks (plus runtime checks on wl-g1)
java -Xmx1g loaders/probes/packdoctor/BuildPackDoctorProbes.java --loader all --install --verify-reproducible
java -Xmx1g loaders/probes/packdoctor/SmokePackDoctorProbes.java --mode offline
```
