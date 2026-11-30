# TestKit examples

## TestKit 2.0 scenarios (`worldline-scenario 2`)

Three worked plain-text scenarios target Worldline's evidence domains and first-party probe mods:

| Directory | Domain | Variant | What it verifies |
| --- | --- | --- | --- |
| [`vanilla-redstone-clock/`](vanilla-redstone-clock/scenario.wlscenario) | `server-simulation` | `vanilla` | 4-repeater redstone clock oscillating over 60 ticks across official and mapped server twins |
| [`worldgen-seed-check/`](worldgen-seed-check/scenario.wlscenario) | `worldgen` | `vanilla` | 9x9 Overworld origin-halo generation, population, and lighting for seed `17320110707` |
| [`probe-mod-scenario/`](probe-mod-scenario/scenario.wlscenario) | `server-simulation` | `modloadermp+worldline-probe` | First-party ModLoaderMP server probe artifact verification, reproducible build, and deterministic headless boot |

Validate, compile, or execute any example with the packaged TestKit runner:

```text
java -Xmx1g -jar worldline-test-runner-0.3.1.jar testkit validate testkit/examples/vanilla-redstone-clock/scenario.wlscenario
java -Xmx1g -jar worldline-test-runner-0.3.1.jar testkit compile testkit/examples/vanilla-redstone-clock/scenario.wlscenario
java -Xmx1g -jar worldline-test-runner-0.3.1.jar testkit run testkit/examples/vanilla-redstone-clock/scenario.wlscenario
java -Xmx1g -jar worldline-test-runner-0.3.1.jar testkit run testkit/examples/worldgen-seed-check/scenario.wlscenario
java -Xmx1g -jar worldline-test-runner-0.3.1.jar testkit run testkit/examples/probe-mod-scenario/scenario.wlscenario
```

Compare an external reimplementation against the official twin output:

```text
java -Xmx1g -jar worldline-test-runner-0.3.1.jar testkit run testkit/examples/vanilla-redstone-clock/scenario.wlscenario \
  --candidate="./my-candidate {input} {output}"
```

See [`docs/reference/testkit.md`](../../docs/reference/testkit.md) for the full API, plain-text grammar, and diff report format.

## Legacy 1.x Java specs (`src/test/java/example/`)

The 1.x Java 8 specs in `src/test/java/example/` and [`ci/worldline-test.yml`](ci/worldline-test.yml) remain supported for backward compatibility:

```text
java -Xmx1g tools/harness/Gate.java
javac --release 8 -Xlint:all,-options -Werror \
  -classpath ".worldline/build/classes/api:.worldline/build/classes/testmodel:.worldline/build/classes/testapi" \
  -d .worldline/testkit/examples-classes testkit/examples/src/test/java/example/*.java
```

Generated classes, worlds, traces, and snapshots are scratch outputs under `.worldline/` and are never committed.
