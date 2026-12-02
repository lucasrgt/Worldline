# Pack Doctor

Run a scripted action against two local mod sets and reduce the changes that reproduce its new observation. The default result proves minimum cardinality over the manifest edits. It first tries delta debugging, then checks smaller combinations. This search can be exponential. `--one-minimal` runs delta debugging alone.

```sh
python3 tools/packdoctor/doctor.py old.json new.json WORLD ACTION \
    --observer /absolute/path/to/observer
```

A pack lists its mods in load order. An explicit `order` array can override that order. Each mod has an `id`, `archive`, optional expected `sha256` and optional `requires` listing prerequisite IDs. Paths in each manifest are relative to that manifest. Configuration entries use a relative destination path and either `{"file":"archive-side/config.cfg"}` for a byte-exact replacement or `{"properties":{"key":"value"}}` to reduce individual settings. Source archive checksums bind the trial to its inputs. Changes include additions, removals, replacements, settings and inversions of individual mod pairs.

The observer receives the path to a JSON trial descriptor as its final argument. The descriptor supplies the resolved pack, a private copy of the input world, the absolute path and SHA-256 of the scripted action, and the path for its JSON observation. Run the action and record its selected state there. A repeat compares JSON values to the new pack's observation. Exit 77 identifies a load order the loader could not realize, while other process failures stop the search and preserve the diagnostic. Each distinct selection runs once. Logs, traces, manifests and outputs remain under `local/pack-doctor`.

The Beta official-server observer runs one JVM through the Worldline variant machinery. It inherits a chosen variant's loader, authenticates each candidate mod at its original local path and materializes the candidate configuration. With a legacy loader it checks the order of actual mod initializations recorded by ModLoader. It projects matching lines of the server trace, with capture groups selecting the observed fields. The JDK and slot configuration follow the Worldline harness. Run the repository gate once to compile the harness.

```sh
python3 tools/packdoctor/demo_probe.py /absolute/path/to/local/beta-world
python3 -m unittest discover -s tools/packdoctor -p 'test_*.py'
```

The demo uses two first-party mods. The script places a marker from the dependent mod at height 102. That marker places the block registered by the base mod immediately above itself. The observer reads the resulting block ID at height 103. The old and new configurations also vary packet type and ore height. The output records which changes reproduce the observed placement.
