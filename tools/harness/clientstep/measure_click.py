"""Compare private-display title-screen arms and timestamp actual output from the local mixer."""
import argparse
import array
import json
from pathlib import Path
import struct
import sys
import wave


def onset(path):
    with wave.open(str(path), "rb") as source:
        if source.getsampwidth() != 2:
            raise ValueError("expected 16-bit PCM")
        channels, rate = source.getnchannels(), source.getframerate()
        samples = array.array("h", source.readframes(source.getnframes()))
    if sys.byteorder != "little":
        samples.byteswap()
    raw = path.read_bytes()
    offset = 12
    while raw[offset:offset + 4] != b"data":
        if offset + 8 > len(raw):
            raise ValueError("WAV data chunk missing")
        length, = struct.unpack_from("<I", raw, offset + 4)
        offset += 8 + length + length % 2
    first = next((i // channels for i, value in enumerate(samples) if abs(value) > 64), None)
    needed = None if first is None else offset + 8 + (first + 1) * channels * 2
    return first, needed, rate


def read_run(directory):
    times, swaps, sound = [], {}, {}
    click = screen = None
    for line in (directory / "latency.trace").read_text().splitlines():
        tag, *data = line.split()
        if tag == "pcm":
            times.append(tuple(map(int, data)))
        elif tag == "swap":
            index, instant, digest = data
            swaps[int(index)] = (int(instant), digest)
        elif tag == "click":
            click = tuple(map(int, data))
        elif tag == "screen":
            screen, = data
        elif tag == "sound":
            sound[data[0]] = int(data[1])
    if len(swaps) < 2 or not click or not screen or len(times) < 2:
        raise ValueError(f"incomplete recording in {directory}")
    first, needed, rate = onset(directory / "mixed.wav")
    return dict(click=click, screen=screen, sound=sound, swaps=swaps, samples=times,
                first=first, bytesNeeded=needed, sampleRate=rate)


def bounds(start, event):
    return [round((event[0] - start[1]) / 1e6, 3), round((event[1] - start[0]) / 1e6, 3)]


def assess(positive, control, target_frame):
    if control["screen"] != "title" or positive["screen"] != "options":
        raise ValueError("the click must open options, with the control staying on the title screen")
    if control["first"] is not None or control["sound"].get("fx:random.click", 0):
        raise ValueError("no-click control contained audible PCM or a click sound event")
    if positive["sound"].get("fx:random.click") != 1 or positive["first"] is None:
        raise ValueError("expected one click sound and an audible sample")
    changed = [f for f, (_, digest) in positive["swaps"].items() if digest != control["swaps"][f][1]]
    if not changed or changed[0] <= target_frame:
        raise ValueError("expected equal pre-click images and a later changed frame")
    index = changed[0]
    instant = positive["swaps"][index][0]
    audio = positive["samples"]
    threshold = positive["bytesNeeded"]
    crossing = next((i for i, item in enumerate(audio) if i and item[2] >= threshold), None)
    if crossing is None or audio[crossing - 1][2] >= threshold:
        raise ValueError("PCM file observer did not bracket first audible sample")
    window = (audio[crossing - 1][0], audio[crossing][1])
    start = positive["click"]
    return {"clickPoll": target_frame, "changedSwap": index, "frameDelta": index - target_frame,
            "clickToSwapMs": bounds(start, (instant, instant)),
            "soundEvent": "random.click", "firstAudibleSampleFrame": positive["first"],
            "sampleRateHz": positive["sampleRate"], "clickToAudiblePcmVisibleMs": bounds(start, window),
            "swapToAudiblePcmVisibleMs": bounds((instant, instant), window),
            "expectedFrameSha256": control["swaps"][index][1], "observedFrameSha256": positive["swaps"][index][1]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    args = parser.parse_args()
    try:
        runs = {name: read_run(args.directory / name) for name in ("control-1", "click-1", "click-2", "control-2")}
        for role in ("control", "click"):
            a, b = runs[role + "-1"], runs[role + "-2"]
            if {f: p[1] for f, p in a["swaps"].items()} != {f: p[1] for f, p in b["swaps"].items()}:
                raise ValueError(f"repeated {role} frames disagree")
        trials = []
        for pair in ("1", "2"):
            pos, neg = runs["click-" + pair], runs["control-" + pair]
            # The click runs between reading the back buffer and the return of Display.update.
            target = next(f for f, (ts, _) in pos["swaps"].items() if ts >= pos["click"][1])
            trials.append(assess(pos, neg, target))
        result = {"schema": "worldline.click-latency.v1", "game": "b1.7.3", "runtime": "official",
                  "input": "XTest button 1 at Options", "controls": 2, "trials": trials,
                  "audioThresholdPcm16": 64, "audioObservation": "first audible PCM frame visible in the OpenAL WAV",
                  "frameObservation": "return of Display.update for the first differing RGBA back buffer"}
        path = args.directory / "click-latency.json"
        path.write_text(json.dumps(result, indent=2) + "\n")
        print(path)
        print(json.dumps(trials, indent=2))
    except (OSError, ValueError, StopIteration, KeyError, wave.Error) as err:
        parser.exit(2, f"click measurement: {err}\n")


if __name__ == "__main__":
    main()
