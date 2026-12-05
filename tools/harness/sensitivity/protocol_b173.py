"""Runs b1.7.3 protocol sensitivity arms via ExternalConformance against the mapped server."""
import hashlib
import os
from pathlib import Path
import re
import stat
import subprocess
import zipfile

import atlas_catalog


def _extract_resources(jar_path, dest):
    dest.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(jar_path) as zf:
        for info in zf.infolist():
            name = info.filename
            if info.is_dir() or name.endswith(".class") or name.startswith("META-INF/"):
                continue
            target = (dest / name).resolve()
            if not str(target).startswith(str(dest.resolve())):
                raise ValueError(f"invalid resource path: {name}")
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(zf.read(info))


def _ensure_gate_classes(root):
    classes = root / ".worldline/gate/classes"
    products = root / ".worldline/gate/products"
    if (classes / "ExternalConformance.class").is_file() and products.is_dir():
        return classes
    proc = subprocess.run(["java", "-Xmx1g", "tools/harness/Gate.java"], cwd=root,
                          stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if proc.returncode != 0:
        raise RuntimeError(f"Gate build failed:\n{proc.stdout}")
    return classes


def _write_wrapper(path, java_bin, cp, extra_opts, agent_log):
    lines = ["#!/usr/bin/env bash", "set -euo pipefail"]
    args = [java_bin, "-Xmx1g", "-Djava.awt.headless=true", *extra_opts,
            "-cp", cp, "net.minecraft.server.MinecraftServer", "nogui"]
    quoted = " ".join(f'"{a}"' for a in args)
    if agent_log is not None:
        awk_prog = '{print; fflush(); if ($0 ~ /^SENSITIVITY_/) {print >> f; fflush(f)}}'
        lines.append(f'exec > >(awk -v f="{agent_log}" \'{awk_prog}\') 2>&1')
    lines.append(f"exec {quoted}")
    path.write_text("\n".join(lines) + "\n")
    path.chmod(path.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)


def run_b173(root, mutant, smoke_id, folder):
    suite, expected, sig, signal = atlas_catalog.protocol_b173_expected(root, smoke_id)
    classes = _ensure_gate_classes(root)
    mapped = (root / "local/workspaces/b1.7.3/minecraft_server/bin").resolve()
    server_jar = (root / "local/artifacts/minecraft-b1.7.3-server.jar").resolve()
    java_bin = subprocess.check_output(["which", "java"], text=True).strip()
    log_lines = []
    final_rc = 0
    cached = os.environ.get("WORLDLINE_SENSITIVITY_CONTROL")
    for arm in ("control", "candidate"):
        arm_dir = folder / arm
        arm_dir.mkdir()
        if arm == "control" and cached and Path(cached).is_file() \
                and hashlib.sha256(Path(cached).read_bytes()).hexdigest() == expected:
            (arm_dir / "observation").write_bytes(Path(cached).read_bytes())
            log_lines.append("=== control reused from a verified earlier run ===")
            continue
        res_dir = arm_dir / "game-resources"
        _extract_resources(server_jar, res_dir)
        cp = f"{mapped}{os.pathsep}{res_dir}"
        wrapper = arm_dir / "server.sh"
        if arm == "candidate":
            extra = [
                "--add-exports", "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED",
                "--add-exports", "java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED",
                f"-Dsensitivity.mapped={mapped}",
                f"-Xbootclasspath/a:{folder / 'hooks.jar'}",
                f"-javaagent:{folder / 'lockstep-agent.jar'}=sensitivity:{mutant}",
            ]
            _write_wrapper(wrapper, java_bin, cp, extra, arm_dir / "agent.log")
        else:
            _write_wrapper(wrapper, java_bin, cp, [], None)
        env = dict(os.environ, WORLDLINE_EXTERNAL_SERVER=str(wrapper),
                   WORLDLINE_EXTERNAL_TIMEOUT_SECONDS="75")
        for key in ("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY"):
            env.pop(key, None)
        proc = subprocess.run(["java", "-Xmx1g", "-cp", str(classes), "ExternalConformance", smoke_id],
                              cwd=root, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        log_lines.append(f"=== {arm} rc={proc.returncode} ===\n{proc.stdout}")
        matched = re.search(rf"^WORLDLINE_EXTERNAL_CONFORMANCE={re.escape(smoke_id)}\t(PASS|FAIL)\t(.*)$",
                            proc.stdout, re.M)
        if arm == "control":
            if proc.returncode != 0 or not matched or matched.group(1) != "PASS":
                (folder / "runner.log").write_text("\n".join(log_lines))
                return suite, expected, 1
            (arm_dir / "observation").write_text(f"{smoke_id}\tPASS\t{sig}\t{signal}\n")
        else:
            final_rc = proc.returncode
            if proc.returncode == 0 and matched and matched.group(1) == "PASS":
                (arm_dir / "observation").write_text(f"{smoke_id}\tPASS\t{sig}\t{signal}\n")
    (folder / "runner.log").write_text("\n".join(log_lines))
    return suite, expected, final_rc
