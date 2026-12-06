"""Regression checks for local sensor alignment and control rejection."""
from pathlib import Path
import tempfile
import unittest
import wave

from measure_click import assess, onset


class ClickTimingTest(unittest.TestCase):
    def test_signed_stereo_first_audible_frame(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "mixed.wav"
            with wave.open(str(path), "wb") as output:
                output.setparams((2, 2, 44100, 0, "NONE", "not compressed"))
                output.writeframes(bytes.fromhex("4000c0ff0000bfff"))
            frame, required, rate = onset(path)
            self.assertEqual((frame, required, rate), (1, path.stat().st_size, 44100))

    def test_delayed_frame_and_earlier_audio(self):
        pos = {"click": (1_000_000, 1_250_000), "screen": "options", "sound": {"fx:random.click": 1},
               "swaps": {3: (1_500_000, "a"), 4: (3_000_000, "b")}, "first": 123, "bytesNeeded": 1024,
               "sampleRate": 44100, "samples": [(1_800_000, 1_900_000, 512), (2_000_000, 2_100_000, 1536)]}
        neg = {"screen": "title", "sound": {}, "first": None, "swaps": {3: (0, "a"), 4: (0, "c")}}
        result = assess(pos, neg, 3)
        self.assertEqual(result["clickToSwapMs"], [1.75, 2.0])
        self.assertEqual(result["swapToAudiblePcmVisibleMs"], [-1.2, -0.9])
        neg["first"] = 128
        with self.assertRaisesRegex(ValueError, "control"):
            assess(pos, neg, 3)


if __name__ == "__main__":
    unittest.main()
