"""Find the smallest valid subset of pack changes reproducing a selected observation on official Java."""

import argparse
from dataclasses import asdict
from itertools import combinations
import json
from pathlib import Path
import tempfile

from pack_model import InvalidPack, Model, load_manifest
from observe import observe
from trial_report import publish_summary, publish_trial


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


def canonical(value):
    return json.dumps(value, sort_keys=True, allow_nan=False)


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
        self.new_observation = None

    def evaluate(self, indices):
        key = tuple(sorted(indices))
        if key in self.trials:
            return self.trials[key]
        target = Path(tempfile.mkdtemp(prefix="trial-", dir=self.directory))
        try:
            pack = self.model.resolve(key)
            result = observe(target, pack, self.world, self.script, self.observer)
        except InvalidPack as error:
            result = {"status": "invalid", "reason": str(error)}
        except (OSError, ValueError) as error:
            result = {"status": "failed", "reason": str(error)}
        result["directory"] = target.name
        if result["status"] == "ran" and self.new_observation is not None:
            result["reproducesNew"] = self.new_observation == canonical(result["observation"])
        self.trials[key] = result
        publish_trial(self.directory, key, result, self.model.changes)
        if result["status"] == "failed":
            raise RuntimeError(result["reason"])
        return result

    def analyze(self, exact=True):
        try:
            return self.reduce(exact)
        finally:
            if self.trials:
                publish_summary(self.directory, self.trials, self.model.changes)

    def reduce(self, exact):
        whole = tuple(range(len(self.model.changes)))
        endpoints = [self.evaluate(x) for x in ((), whole)]
        if any(result["status"] != "ran" for result in endpoints):
            raise RuntimeError(
                "Could not run the old or new pack: " + "; ".join(
                    trial["reason"] for trial in endpoints if trial["status"] != "ran")
            )
        before, after = [result["observation"] for result in endpoints]
        self.new_observation = canonical(after)
        for key, trial in self.trials.items():
            trial["reproducesNew"] = canonical(trial["observation"]) == self.new_observation
            publish_trial(self.directory, key, trial, self.model.changes)
        if canonical(before) == canonical(after):
            raise RuntimeError("The old and new packs produced the same observation. Choose an action or field that shows the change.")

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
    try:
        model = Model(load_manifest(args.old), load_manifest(args.new))
        world, script = args.world.resolve(strict=True), args.script.resolve(strict=True)
        if not world.is_dir() or not script.is_file():
            raise ValueError("WORLD must be a world directory and ACTION must be a script file.")
        observer = list(args.observer)
        if "/" in observer[0]:
            observer[0] = str(Path(observer[0]).resolve(strict=True))
        result = Session(model, run, world, script, observer).analyze(not args.one_minimal)
    except (OSError, ValueError, RuntimeError) as error:
        cmd.exit(2, f"Pack Doctor: {error}\nRun directory: {run}\n")
    print(
        f"{len(result['solution'])}/{len(model.changes)} changes; {len(result['trials'])} trials; {run}/result.json"
    )


if __name__ == "__main__":
    main()
