"""Concurrency and file-lock tests for ModScan's shared compile directory."""

import os
from pathlib import Path
import subprocess
import tempfile
import time
import unittest

from facts import ROOT, java


LOCK_HOLDER = """\
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

public final class HoldLock {
    public static void main(String[] args) throws Exception {
        Path lockPath = Path.of(args[0]);
        long millis = Long.parseLong(args[1]);
        Files.createDirectories(lockPath.getParent());
        try (FileChannel ch = FileChannel.open(lockPath,
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock lock = ch.lock()) {
            System.out.println("LOCKED");
            System.out.flush();
            Thread.sleep(millis);
        }
    }
}
"""


class ModScanCompileLockTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory(prefix="modscan-lock-")
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.classes = self.root / "modscan/classes"

    def modscan_cmd(self):
        return [java(), "-Xmx512m", str(ROOT / "census/mod-surface/modscan/ModScan.java"), "self-test"]

    def test_concurrent_cold_runs_compile_safely_once(self):
        env = dict(os.environ, WORLDLINE_MODSCAN_CLASSES=str(self.classes))
        procs = [
            subprocess.Popen(
                self.modscan_cmd(), cwd=ROOT, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True
            )
            for _ in range(4)
        ]
        outputs = [p.communicate(timeout=180)[0] for p in procs]
        for proc, out in zip(procs, outputs):
            self.assertEqual(proc.returncode, 0, f"concurrent ModScan failed:\n{out}")
            self.assertIn("modscan 1.2.5 self-test: passed", out)
        main_cls = self.classes / "ModScanMain.class"
        self.assertTrue(main_cls.is_file())
        self.assertTrue((self.classes / ".stamp").is_file())
        before = (main_cls.stat().st_ino, main_cls.stat().st_mtime_ns)
        again = [
            subprocess.Popen(
                self.modscan_cmd(), cwd=ROOT, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True
            )
            for _ in range(3)
        ]
        for proc in again:
            out, _ = proc.communicate(timeout=180)
            self.assertEqual(proc.returncode, 0, out)
        self.assertEqual((main_cls.stat().st_ino, main_cls.stat().st_mtime_ns), before)

    def test_compile_waits_for_external_file_lock(self):
        holder_src = self.root / "HoldLock.java"
        holder_src.write_text(LOCK_HOLDER)
        lock_path = self.classes.parent / (self.classes.name + ".lock")
        holder = subprocess.Popen(
            [java(), "-Xmx128m", str(holder_src), str(lock_path), "800"],
            cwd=ROOT,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
        )
        ready = holder.stdout.readline().strip()
        self.assertEqual(ready, "LOCKED")
        started = time.monotonic()
        env = dict(os.environ, WORLDLINE_MODSCAN_CLASSES=str(self.classes))
        proc = subprocess.run(
            self.modscan_cmd(), cwd=ROOT, env=env, capture_output=True, text=True, timeout=180
        )
        elapsed_ms = (time.monotonic() - started) * 1000
        holder.wait(timeout=30)
        self.assertEqual(holder.returncode, 0)
        self.assertEqual(proc.returncode, 0, proc.stderr or proc.stdout)
        self.assertGreaterEqual(elapsed_ms, 650)


if __name__ == "__main__":
    unittest.main()
