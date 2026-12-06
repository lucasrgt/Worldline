# Playtest reports

Run with Python 3.11+, and a JDK on PATH for images. Open the generated `index.html` offline.
`junit.xml` publishes CI test cases. `report.json` contains Atlas records grouped by game, variant
and domain, including trace field differences and frame measurements.

```sh
python3 -B oracles/harness/replay/playtest_report.py --out .worldline/playtest \
  --verify .worldline/reports/verify.json \
  --receipt evidence/1.2.5/vanilla/protocol/receipts/verify.properties \
  --trace b1.7.3 vanilla server-simulation my-case 'Mapped control' 'Mutated mapped' control.trace candidate.trace \
  --baseline-pin b1.7.3 vanilla server-simulation my-case evidence/b1.7.3/vanilla/server-simulation/my-case.sha256
```

Each option can repeat. A baseline pin checks the SHA-256 of the supplied control trace. The receipt
records its own command, commit, evidence digest and case digests. A seal is recorded as a skipped
CI check. A mutated comparison and an unmodified full verify are separate records.

- `--coverage MOD XML` accepts the per-mod XML written by `ServerLockstepModCoverage`. Only aggregate
  counters enter the report. Supply the mod's own XML to attribute it to that mod.
- `--frame GAME VARIANT METHOD expected.png observed.png` embeds three PNGs in the HTML. Color
  marks changes to any RGBA channel, including differences due to frame dimensions. The JSON keeps
  dimensions, differing pixel count and peak channel difference. Use the method name for vanilla.
- `--contract FILE` reads a project declaration in the `playtest-contract.format` v1 schema.
  Declarations show subject, scenario and expected projections. They do not assert a run verdict.
- Exit 0 means all assessed observations passed. Exit 3 means the bundle was written with at least
  one failure. Exit 2 indicates invalid inputs. Keep mod inputs and generated mod reports in
  `local/`.

Run `python3 -B oracles/harness/replay/test_playtest_report.py` for format, failure-accounting and image tests.
