# Toolchain artifacts

One `.properties` descriptor per build tool Worldline fetches or builds: RetroMCP, the patched
Fernflower and the game JDK. Each names the repository or download, the pinned revision or hash and
the `local.path` it lands in. Loader archives go in `loaders/artifacts/`; game JARs go in
`games/<game>/artifacts/`.
