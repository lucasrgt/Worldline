# evidence

Frozen twin output: `manifest.properties` and one PIN per (game, variant, domain) under
`evidence/<game>/<variant>/<domain>/`, binding the evidence hash to the official JAR hashes. Files
here are recorded data only; the code that produces them lives in `oracles/`. See the
[evidence reference](../docs/reference/evidence.md).
