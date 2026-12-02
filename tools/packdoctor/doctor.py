"""Find the smallest valid subset of pack changes reproducing a selected observation on official Java."""

import argparse
from dataclasses import asdict
from itertools import combinations
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

from pack_model import InvalidPack, Model, file_hash, load_manifest


def minimize(size, reproduces, prove_smallest=True):
    answer = tuple(range(size))
    partitions = 2
    while len(answer) >= 2:
        groups = [
            answer[
                start
                * len(answer)
                // partitions : (start + 1)
                * len(answer)
                // partitions
            ]
            for start in range(partitions)
        ]
        candidates = groups + [
            tuple(i for i in answer if i not in group) for group in groups
        ]
        reduced = next((c for c in candidates if reproduces(c)), None)
        if reduced is not None:
            answer = reduced
            partitions = max(2, partitions - 1)
        elif partitions == len(answer):
            break
        else:
            partitions = min(len(answer), partitions * 2)
    if prove_smallest:
        for count in range(1, len(answer)):
            for trial in combinations(range(size), count):
                if reproduces(trial):
                    return trial
    return answer


def json_file(path, data):
    path.write_text(
        json.dumps(data, indent=2, sort_keys=True, ensure_ascii=True, allow_nan=False)
        + "\n"
    )


class Session:
    def __init__(self, model, directory, world, script, observer):
        self.model, self.directory, self.world, self.script, self.observer = (
            model,
            directory,
            world,
            script,
            observer,
        )
        self.trials = {}

    def evaluate(self, indices):
        key = tuple(sorted(indices))
        if key in self.trials:
            return self.trials[key]
        try:
            pack = self.model.resolve(key)
        except InvalidPack as error:
            result = {"status": "invalid", "reason": str(error)}
        else:
            target = Path(tempfile.mkdtemp(prefix="trial-", dir=self.directory))
            world = target / "world"
            shutil.copytree(self.world, world, symlinks=False)
            descriptor = target / "trial.json"
            json_file(
                descriptor,
                {
                    "version": 1,
                    "pack": pack,
                    "world": str(world),
                    "script": str(self.script),
                    "script_sha256": file_hash(self.script),
                    "observation": str(target / "observation.json"),
                },
            )
            env = {
                k: v
                for k, v in os.environ.items()
                if k not in ("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY")
            }
            with (target / "process.log").open("wb") as log:
                process = subprocess.run(
                    [*self.observer, str(descriptor)],
                    env=env,
                    cwd=target,
                    stdout=log,
                    stderr=subprocess.STDOUT,
                )
            if process.returncode == 77:
                result = {
                    "status": "invalid",
                    "reason": "the loader could not realize this candidate order",
                    "directory": target.name,
                }
                self.trials[key] = result
                return result
            if process.returncode or not (target / "observation.json").is_file():
                raise RuntimeError(f"observer failed; inspect {target}/process.log")
            observation = json.loads(
                (target / "observation.json").read_text(),
                parse_constant=reject_nonfinite,
            )
            result = {
                "status": "ran",
                "observation": observation,
                "directory": target.name,
            }
        self.trials[key] = result
        return result

    def analyze(self, exact=True):
        whole = tuple(range(len(self.model.changes)))
        endpoints = [self.evaluate(x) for x in ((), whole)]
        if any(result["status"] != "ran" for result in endpoints):
            raise RuntimeError(
                f"an endpoint could not run with its declared dependencies and order: {self.directory}"
            )
        before, after = [result["observation"] for result in endpoints]
        canonical = lambda value: json.dumps(value, sort_keys=True, allow_nan=False)
        if canonical(before) == canonical(after):
            raise RuntimeError("endpoints give the same observation")

        def reproduces(candidate):
            trial = self.evaluate(candidate)
            return trial["status"] == "ran" and canonical(
                trial["observation"]
            ) == canonical(after)

        answer = minimize(len(whole), reproduces, exact)
        report = {
            "version": 1,
            "old": before,
            "new": after,
            "minimality": "minimum cardinality" if exact else "1-minimal",
            "changes": [asdict(d) for d in self.model.changes],
            "solution": answer,
            "trials": [{"selection": k, **v} for k, v in self.trials.items()],
        }
        json_file(self.directory / "result.json", report)
        return report


def reject_nonfinite(name):
    raise ValueError("non-finite numeric observation: " + name)


def main():
    cmd = argparse.ArgumentParser(description=__doc__)
    for name in ("old", "new", "world", "script"):
        cmd.add_argument(name, type=Path)
    cmd.add_argument(
        "--one-minimal", action="store_true", help="skip global cardinality proof"
    )
    cmd.add_argument(
        "--observer",
        nargs=argparse.REMAINDER,
        required=True,
        help="executable and fixed arguments; receives trial.json",
    )
    args = cmd.parse_args()
    if not args.observer:
        cmd.error("missing observer command")
    root = Path(__file__).resolve().parents[2]
    local = root / "local/pack-doctor"
    local.mkdir(parents=True, exist_ok=True)
    run = Path(tempfile.mkdtemp(prefix="run-", dir=local))
    model = Model(load_manifest(args.old), load_manifest(args.new))
    observer = list(args.observer)
    if "/" in observer[0]:
        observer[0] = str(Path(observer[0]).resolve(strict=True))
    result = Session(
        model,
        run,
        args.world.resolve(strict=True),
        args.script.resolve(strict=True),
        observer,
    ).analyze(not args.one_minimal)
    print(
        f"{len(result['solution'])}/{len(model.changes)} changes; {len(result['trials'])} trials; {run}/result.json"
    )


if __name__ == "__main__":
    main()
