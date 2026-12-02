"""An opt-in official recording must still explain every byte of its frozen legacy trace."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from light_campaign import projection
from run import digest


class ProjectionTest(unittest.TestCase):
    def test_only_observer_lines_and_dependent_headers_are_projected(self):
        legacy = "a" * 64
        overlay = "b" * 64
        header = f"lockstep-trace 1\nscript {overlay}\nt 1\n"
        with TemporaryDirectory() as tmp:
            trace = Path(tmp) / "trace"
            trace.write_text(header + "midlight -1 0 127 -2 15 10\nend 5\n")
            sha, count = projection(trace, legacy, overlay)
            self.assertEqual(count, 1)
            self.assertEqual(sha, digest(f"lockstep-trace 1\nscript {legacy}\nt 1\nend 4\n".encode()))
            trace.write_text(header + "b 0 1 2 3 4\nmidlight 0 0 1 2 7 0\nend 6\n")
            self.assertNotEqual(projection(trace, legacy, overlay)[0], sha)
            for tail in ("midlight 0 0 1 2 16 1\nend 5\n", "end 99\n", "end 4\nextra\n", ""):
                trace.write_text(header + tail)
                with self.assertRaises(ValueError):
                    projection(trace, legacy, overlay)
            trace.write_text(header + "end 4\n")
            with self.assertRaises(ValueError):
                projection(trace, legacy, legacy)


if __name__ == "__main__":
    unittest.main()
