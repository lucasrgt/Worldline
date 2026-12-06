"""Map a diagnostic trial to the existing offline Playtest report schema."""
from dataclasses import asdict
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "oracles" / "harness" / "replay"))
from playtest_report import write_report
from report_inputs import check


def trial_check(selection, result, changes):
    labels = [" ".join(str(v) for v in asdict(changes[i]).values() if v) for i in selection]
    label = "Old pack" if not labels else ", ".join(labels)
    code = result["status"]
    status = {"ran": "passed", "invalid": "skipped", "failed": "failed"}[code]
    if code != "ran":
        detail = result["reason"]
    elif "reproducesNew" not in result:
        detail = "Observer recorded the trial."
    else:
        detail = ("Reproduced the new pack." if result["reproducesNew"]
                  else "Observed a different result from the new pack.")
    return check(("local", "pack-doctor", "mod-pack"), label, status, "pack observer", detail,
                 selection=list(selection), directory=result["directory"], **{
                     key: result[key] for key in ("observation", "reproducesNew") if key in result})


def publish_trial(directory, key, result, changes):
    write_report(directory / result["directory"] / "playtest", [trial_check(key, result, changes)])


def publish_summary(directory, trials, changes):
    checks = [trial_check(indices, result, changes) for indices, result in trials.items()]
    write_report(directory / "playtest", checks)
