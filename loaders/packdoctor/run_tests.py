"""Run every Pack Doctor test with the gate's JDK: python3 loaders/packdoctor/run_tests.py JAVA_HOME.

Each test file runs in its own Python process, several at once. The files in BY_TEST run one process per test,
because each of their tests starts several JVMs. The files in ALONE compare measured times, so they run last,
with nothing beside them.
"""

from concurrent.futures import ThreadPoolExecutor
import os
from pathlib import Path
import re
import subprocess
import sys
import unittest

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
BY_TEST = ("test_jarmods", "test_recipes")
ALONE = ("test_lab_phases",)
SECONDS = 600


def tests(suite):
    for item in suite:
        if isinstance(item, unittest.TestSuite):
            yield from tests(item)
        else:
            yield item.id()


def plan():
    """{unit: number of tests}: a unit is one test file, or one test of a file in BY_TEST (these first)."""
    suite = unittest.defaultTestLoader.discover(str(HERE), pattern="test_*.py", top_level_dir=str(HERE))
    split, whole = {}, {}
    for name in tests(suite):
        module = name.split(".")[0]
        if module in BY_TEST:
            split[name] = 1
        else:
            unit = name if module == "unittest" else module  # a file that fails to import keeps its loader error
            whole[unit] = whole.get(unit, 0) + 1
    return {**split, **whole}


def run(unit):
    try:
        done = subprocess.run([sys.executable, "-B", "-m", "unittest", "-b", unit], cwd=HERE, text=True,
                              stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=SECONDS)
        return done.returncode, done.stdout
    except subprocess.TimeoutExpired as error:
        return 124, f"{unit} timed out after {SECONDS}s\n{error.stdout or ''}"


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("usage: run_tests.py JAVA_HOME")
    os.environ["JAVA_HOME"] = sys.argv[1]
    os.environ["PATH"] = str(Path(sys.argv[1]) / "bin") + os.pathsep + os.environ.get("PATH", "")
    sys.path.insert(0, str(HERE))
    units = plan()
    together = [unit for unit in units if unit not in ALONE]
    with ThreadPoolExecutor(max(1, min(6, (os.cpu_count() or 2) // 2))) as pool:
        results = dict(zip(together, pool.map(run, together)))
    results.update((unit, run(unit)) for unit in units if unit in ALONE)
    ran, failed = 0, []
    for unit, expected in units.items():
        code, output = results[unit]
        count = re.search(r"^Ran (\d+) test", output, re.M)
        ran += int(count.group(1)) if count else 0
        if code or not count or int(count.group(1)) != expected:
            failed.append(unit)
            print(f"{unit}: exit {code}, expected {expected} tests\n{output}")
    print(f"  pack doctor tests: {ran} run, {len(failed)} of {len(units)} processes failed")
    sys.exit(1 if failed or not units else 0)
