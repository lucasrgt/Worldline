"""The v1 observer protocol. One process operates on one private world copy."""
import json
import os
from pathlib import Path
import shutil
import subprocess

from pack_model import file_hash


def reject_nonfinite(value):
    raise ValueError("invalid JSON number " + value)


def observe(target, pack, world, script, command):
    copy = target / "world"
    shutil.copytree(world, copy, symlinks=False)
    output = target / "observation.json"
    desc = target / "trial.json"
    desc.write_text(json.dumps(dict(version=1, pack=pack, world=str(copy), script=str(script),
                                    script_sha256=file_hash(script), observation=str(output)),
                               allow_nan=False, indent=2) + "\n")
    env = {k: v for k, v in os.environ.items() if k not in ("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY")}
    with (target / "process.log").open("wb") as log:
        process = subprocess.run([*command, str(desc)], cwd=target, env=env, stdout=log, stderr=subprocess.STDOUT)
    log_path = target / "process.log"
    if process.returncode == 77:
        return dict(status="invalid", reason=f"The loader could not realize this mod set or order. See {log_path}")
    if process.returncode:
        raise ValueError(f"The observer exited with code {process.returncode}. See {log_path}")
    if not output.is_file():
        raise ValueError(f"The observer exited successfully without writing {output.name}. See {log_path}")
    try:
        value = json.loads(output.read_text(encoding="utf-8"), parse_constant=reject_nonfinite)
    except (ValueError, UnicodeError) as error:
        raise ValueError(f"The observer wrote invalid JSON in {output}: {error}") from error
    return dict(status="ran", observation=value)
