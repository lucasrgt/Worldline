# Pack Doctor observer, version 1

Pack Doctor starts the observer executable with its fixed arguments followed by the absolute path of `trial.json`. Its working directory is a fresh trial directory. Relative executable arguments must be resolved by the caller. Each distinct selection runs once.

| Descriptor field | Meaning |
| --- | --- |
| `version` | Integer 1 |
| `pack.mods` | Map of mod ID to absolute archive path, SHA-256 and required mod IDs |
| `pack.order` | Effective ordered list of mod IDs |
| `pack.config` | Relative destination names mapped to string properties or an absolute source file and its SHA-256 |
| `world` | Absolute path to the writable private copy of the input world |
| `script`, `script_sha256` | Absolute source path and digest of the action |
| `observation` | Absolute destination for one UTF-8 JSON value |

Run the action against the supplied world and record the selected observation. Use the same projection for both endpoints and every trial. Timestamps, paths and other incidental state belong in the process log unless they are the subject of the comparison. Object key order and JSON whitespace are immaterial; array order is significant.

- Exit 0 after writing a finite JSON value. Playtest records a successful measurement, and the report states whether it reproduced the new pack.
- Exit 77 if the loader cannot run the requested set or realize the declared order. The trial is skipped.
- Any other exit code, a missing result or invalid JSON fails the trial and stops reduction. Standard output and standard error are retained in `process.log`. Reports for completed trials survive failures.

The supplied Beta observer accepts the variant ID and a full-line regular expression. Capture groups select values from the official server's trace. It authenticates the archives, starts the server through Worldline's shared JVM slots and checks initialization order for the legacy loader. The first-party example passes these arguments in `demo_probe.py`.
