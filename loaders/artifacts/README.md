# Loader artifacts

One `.properties` descriptor per loader archive or loader library: ModLoader, ModLoaderMP, Forge,
StationAPI, Fabric Loader, intermediary mappings and the libraries they pull in (ASM, Mixin, Guava ...).
Each names the `id`, era, side, expected size and SHA-256, source URL and license. Mod JARs go in
`loaders/mods/`; game JARs go in `games/<game>/artifacts/`. The archives themselves stay in `local/`.
