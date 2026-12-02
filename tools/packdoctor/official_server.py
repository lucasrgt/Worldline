"""Pack Doctor observer for schema-3 Worldline server variants, using one official JVM per trial."""

import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from zipfile import ZipFile

from pack_model import file_hash

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]


def encoded_property(value):
    result = []
    for char in value:
        if char in " \\:=#!":
            result.append("\\" + char)
        elif char in "\r\n\t\f":
            result.append({"\r": "\\r", "\n": "\\n", "\t": "\\t", "\f": "\\f"}[char])
        elif 32 <= ord(char) < 127:
            result.append(char)
        else:
            raw = char.encode("utf-16be", "surrogatepass")
            result.extend("\\u" + raw[i : i + 2].hex() for i in range(0, len(raw), 2))
    return "".join(result)


def trial(base, field, path):
    trial = json.loads(path.read_text())
    pack = trial["pack"]
    directory = path.parent
    configs = directory / "pack-config"
    configs.mkdir()
    hashes = []
    for name, entry in sorted(pack["config"].items()):
        dest = configs / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        if "properties" in entry:
            data = "".join(
                encoded_property(k) + "=" + encoded_property(v) + "\n"
                for k, v in sorted(entry["properties"].items())
            ).encode("ascii")
        else:
            data = Path(entry["file"]).read_bytes()
            if hashlib.sha256(data).hexdigest() != entry["sha256"]:
                raise ValueError("config changed during session")
        dest.write_bytes(data)
        hashes.append(name + "\t" + hashlib.sha256(data).hexdigest() + "\n")
    digest = hashlib.sha256("".join(hashes).encode()).hexdigest()
    pin = (ROOT / "evidence/b1.7.3" / base / "server-simulation/PIN").read_text()
    root = directory / "variants"
    pin_dir = root / "b1.7.3" / base / "server-simulation"
    pin_dir.mkdir(parents=True)
    lines = [
        line
        for line in pin.splitlines()
        if not re.match(r"^(mod\.\d+=|mod\.config\.(dir|pins|sha256)=)", line)
    ]
    lines.extend(["mod.config.dir=" + str(configs), "mod.config.sha256=" + digest])
    archive_lines = [f"count={len(pack['order'])}"]
    files = set()
    for index, name in enumerate(pack["order"]):
        spec = pack["mods"][name]
        path = Path(spec["archive"])
        if path.name in files:
            raise ValueError("two mods would overwrite the same basename: " + path.name)
        files.add(path.name)
        if file_hash(path) != spec["sha256"]:
            raise ValueError("archive changed during session")
        for key, value in (
            ("id", name),
            ("sha256", spec["sha256"]),
            ("path", str(path)),
        ):
            archive_lines.append(f"{index}.{key}=" + encoded_property(value))
    (directory / "archives.properties").write_text(
        "\n".join(archive_lines) + "\n", encoding="ascii"
    )
    (pin_dir / "PIN").write_text("\n".join(lines) + "\n")
    env = dict(os.environ, WORLDLINE_LOCKSTEP_EVIDENCE_ROOT=str(root))
    classes = ROOT / ".worldline/gate/classes"
    tools = directory / "driver"
    tools.mkdir()
    subprocess.run(
        [
            "javac",
            "-J-Xmx1g",
            "-cp",
            classes,
            "-d",
            tools,
            HERE / "PackOfficialTrial.java",
        ],
        cwd=ROOT,
        check=True,
    )
    script = Path(trial["script"])
    original = script.read_text().splitlines()
    if any(line.startswith("mod-config ") for line in original):
        script = directory / "candidate.script"
        rewritten = []
        for line in original:
            if line.startswith("mod "):
                continue
            if line.startswith("mod-config "):
                rewritten.extend(
                    "mod " + name + " " + pack["mods"][name]["sha256"]
                    for name in sorted(pack["mods"])
                )
                line = "mod-config " + digest
            rewritten.append(line)
        script.write_text("\n".join(rewritten) + "\n")
    trace = directory / "result.trace"
    subprocess.run(
        [
            "java",
            "-Xmx1g",
            "-cp",
            os.pathsep.join(map(str, (tools, classes))),
            "PackOfficialTrial",
            base,
            script,
            directory,
            trace,
        ],
        env=env,
        cwd=ROOT,
        check=True,
    )
    if any(line == "loader.launch=jar-mod" for line in lines) and pack["order"]:
        verify_mod_order(pack, trace.with_suffix(".trace.log"))
    pattern = re.compile(field)
    values = []
    with trace.open() as src:
        for line in src:
            match = pattern.fullmatch(line.rstrip("\n"))
            if match:
                values.append(match.groups() or (match.group(),))
    if not values:
        raise ValueError("requested observation absent in the actual server trace")
    Path(trial["observation"]).write_text(
        json.dumps({"values": values}, allow_nan=False) + "\n"
    )


def verify_mod_order(pack, log):
    # ModLoader enumerates mods/ in filesystem order. Check the game loader's own
    # emitted entry points before treating this trial as the requested order.
    entries = {}
    for name in pack["order"]:
        with ZipFile(pack["mods"][name]["archive"]) as archive:
            names = {
                Path(p).stem
                for p in archive.namelist()
                if re.fullmatch(r"(?:.*/)?mod_[^/$]+\.class", p)
            }
        if not names or names & entries.keys():
            raise ValueError(
                "cannot identify distinct ModLoader entry points in " + name
            )
        entries.update({entry: name for entry in names})
    observed = []
    seen = set()
    for line in log.read_text(errors="replace").splitlines():
        match = re.match(r"^Mod Loaded: (?:[^ ]+\.)?(mod_\w+)\b", line)
        if match and match[1] in entries and match[1] not in seen:
            seen.add(match[1])
            owner = entries[match[1]]
            if not observed or owner != observed[-1]:
                observed.append(owner)
    if seen != entries.keys() or observed != pack["order"]:
        raise SystemExit(77)


if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit(
            "usage: official_server.py BASE_VARIANT FIELD_REGEX TRIAL_JSON"
        )
    trial(sys.argv[1], sys.argv[2], Path(sys.argv[3]).resolve())
