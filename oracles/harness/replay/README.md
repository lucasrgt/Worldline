# Compare recorder output

From the repository root:

```sh
python3 oracles/harness/replay/trace_diff.py expected.trace observed.trace --context 3
python3 oracles/harness/replay/trace_diff.py expected.trace observed.trace --format json --output diff.json
```

The command reads the recorder formats documented in [the server](../../../docs/reference/server-simulation.md),
[client](../../../docs/reference/client-simulation.md), [wire](../../../docs/reference/wire.md),
[terrain](../../../docs/reference/worldgen.md) and [saves](../../../docs/reference/saves.md) references.
Both inputs must have the same format and version. Exit codes are 0 for a match, 3 for a difference,
and 2 for an input or command error.

The first difference uses physical, one-based lines, including line endings. Lockstep and client
rows take their tick from the enclosing observation. Client setup inputs belong to tick zero and
subsequent inputs belong to the upcoming tick. Wire packets carry their own server tick. Snapshot
formats have a null tick. The JSON gives both rows, differing fields, and context on both sides.

Propagation counts align observations by tick and subject before comparing fields. This keeps a
missing entity or packet from displacing an entire trace. Entity and block identities include
their dimension, save chunks include the region path, and packet identities include their stream
and sequence number. A changed aggregate hash identifies the changed field. Its content cannot
identify individual blocks. Section hashes let long matching sections pass without tokenizing them.

To run the tests, use `python3 -B oracles/harness/replay/test_trace_diff.py`. To include a published worldgen
hash in the tests, set `WORLDLINE_DIFF_TERRAIN` to a local full trace for the Beta m111 overworld
seed. The test checks its SHA-256 against the frozen digests before changing a copy.

Positional labels, supported versions and record shapes come from the five recorder contracts under `contracts/formats/`.
