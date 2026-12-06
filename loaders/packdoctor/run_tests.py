"""Run every Pack Doctor test with the gate's JDK: python3 loaders/packdoctor/run_tests.py JAVA_HOME."""

import os
from pathlib import Path
import sys
import unittest

sys.dont_write_bytecode = True

HERE = Path(__file__).resolve().parent

if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("usage: run_tests.py JAVA_HOME")
    os.environ["JAVA_HOME"] = sys.argv[1]
    os.environ["PATH"] = str(Path(sys.argv[1]) / "bin") + os.pathsep + os.environ.get("PATH", "")
    sys.path.insert(0, str(HERE))
    suite = unittest.defaultTestLoader.discover(str(HERE), pattern="test_*.py", top_level_dir=str(HERE))
    result = unittest.TextTestRunner(stream=sys.stdout, verbosity=1, buffer=True).run(suite)
    print(f"  pack doctor tests: {result.testsRun} run, {len(result.failures) + len(result.errors)} failed")
    sys.exit(0 if result.wasSuccessful() else 1)
