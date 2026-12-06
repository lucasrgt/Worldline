"""Remove one generated declaration per language and require both coverage failures."""
from pathlib import Path
from tempfile import TemporaryDirectory
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[2]
GENERATED = ROOT / ".worldline/contracts"
TOOL = ROOT / ".worldline/contracts-tool/classes"


def without_first_method(source, marker):
    lines = source.read_text().splitlines(keepends=True)
    index = next(i for i, line in enumerate(lines) if marker in line)
    return "".join(lines[:index] + lines[index + 1:])


def reject(target, reason):
    check = subprocess.run(["java", "-Xmx1g", "-cp", TOOL, "HookCoverage", target],
                           cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if check.returncode == 0 or reason not in check.stdout or "hook_type_" not in check.stdout:
        raise AssertionError(f"expected {reason}: {check.stdout}")


def main():
    subprocess.run(["java", "-Xmx1g", "contracts/tools/Contracts.java", "generate", "--verify"],
                   cwd=ROOT, check=True)
    with TemporaryDirectory(dir=ROOT / ".worldline") as scratch:
        fixture = Path(scratch)
        rust = fixture / "rust/lazuli-hooks/src"
        rust.mkdir(parents=True)
        actual = GENERATED / "rust/lazuli-hooks/src"
        (rust / "lib.rs").symlink_to(actual / "lib.rs")
        (fixture / "classes").symlink_to(GENERATED / "classes", target_is_directory=True)
        (rust / "census.rs").write_text(without_first_method(actual / "census.rs", "fn hook_type_"))
        reject(fixture, "Rust census missing")
        shutil.copyfile(actual / "census.rs", rust / "census.rs")
        (fixture / "classes").unlink()
        shutil.copytree(GENERATED / "classes", fixture / "classes")
        src = GENERATED / "java/lazuli-loader/lazuli/loader/hooks/CensusHooks.java"
        changed = fixture / src.name
        changed.write_text(without_first_method(src, "Ref hook_type_"))
        subprocess.run(["javac", "-J-Xmx1g", "--release", "8", "-d", fixture / "classes", changed], check=True)
        reject(fixture, "Java census missing")


if __name__ == "__main__":
    main()
