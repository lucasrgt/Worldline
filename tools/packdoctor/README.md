# Pack Doctor

Pack Doctor finds the smallest set of changes between two local mod packs that reproduces a change you can see in a saved world. Give it the old pack, the new pack, a world, a scripted action and an observer.

## Try the first-party pack

Use JDK 21 and a local Beta 1.7.3 world containing `level.dat`. The example uses the Worldline ModLoaderMP probe variant and builds a second, dependent probe from source. Run from the repository root with the variant's local inputs installed.

```sh
java -Xmx1g tools/harness/Gate.java
python3 tools/packdoctor/demo_probe.py /path/to/beta-world
```

The action places a marker. Its dependent mod places the base mod's block above it. Among three changed settings, `probeBlockId` changes the observed block from 210 to 211. Open `playtest/index.html` beside the printed `result.json` to see each trial. Each trial also has its own HTML, JUnit XML and JSON under `trial-*/playtest/`.

## Compare your packs

```sh
python3 tools/packdoctor/doctor.py old.json new.json WORLD ACTION \
  --observer /absolute/path/to/observer
```

Each manifest names the local archives, their load order and configuration. Archive paths are relative to the manifest. A mod can declare prerequisite IDs in `requires` and an expected `sha256`. The optional `order` array overrides the order of the `mods` array.

```json
{
  "mods": [{"id": "example", "archive": "mods/example.jar"}],
  "config": {"example.cfg": {"properties": {"blockId": "210"}}}
}
```

Use `{"file":"config/example.cfg"}` for settings that should be compared as a whole file. Pack Doctor tries dependency-valid combinations of archive, setting and order changes. It checks smaller combinations to prove minimum cardinality. For a large pack, put `--one-minimal` before `--observer` to stop when removing any single remaining change loses the result. Inputs, copies of the world, process logs and reports stay local. [Observer protocol](OBSERVER.md)
