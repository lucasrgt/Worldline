"""The optimization lab's client journey: a deterministic ten-phase camera sequence through the client lockstep,
one rendered frame per tick, so each render phase (world, chunk rebuilds, entities, TileEntity renderers,
particles, GUI) is exercised the same way in every run of every build."""

import client_trial

PHASE_TICKS = 30
# (name, inputs at the phase's first tick, per-tick turn dx dy or None)
ARENA = ["fill -10 -1 -10 10 -1 18 1 0", "fill -10 0 -10 10 8 18 0 0", "tp 0.5 0 0.5"]
PHASES = (
    ("settle", ARENA + ["look 0.0 0.0"], None),
    ("pan", [], (40, 0)),  # 6 degrees of yaw per frame: a full turn in 60 frames
    ("ground", ["look 90.0 60.0"], None),
    ("sky", ["look 180.0 -70.0"], None),
    ("walk", ["look 0.0 10.0", "key forward down"], None),
    ("turn-back", ["key forward up"], (80, 0)),
    ("mobs", ["tp 0.5 0 0.5", "look 0.0 15.0", "spawn Pig 0 0 6", "spawn Cow 2 0 6", "spawn Sheep -2 0 6",
              "spawn Chicken 1 0 8"], None),
    ("tile-entities", ["look 0.0 25.0", "set -2 0 4 54 0", "set 0 0 4 61 0", "set 2 0 4 54 0",
                       "set 0 1 4 63 0"], None),
    ("particles", ["look 0.0 30.0", "set -1 0 3 50 5", "set 1 0 3 50 5", "weather rain"], (6, 0)),
    ("gui", ["weather clear", "key inventory down", "key inventory up"], None),
)


def ticks():
    return len(PHASES) * PHASE_TICKS + 10


def inputs(start=1):
    """The journey's `@ TICK OP` lines from tick START; every phase lasts PHASE_TICKS frames."""
    lines = []
    for index, (_, ops, turn) in enumerate(PHASES):
        first = start + index * PHASE_TICKS
        lines += [f"@ {first} {op}" for op in ops]
        if turn:
            lines += [f"@ {t} turn {turn[0]} {turn[1]}" for t in range(first, first + PHASE_TICKS)]
    end = start + len(PHASES) * PHASE_TICKS
    lines.append(f"@ {end} key escape down")
    lines.append(f"@ {end} key escape up")
    return lines


def script(base):
    """A client-script for BASE: the frozen header with `render frames`, then the journey."""
    head = client_trial.header(base, ticks())
    if head and not head[0].startswith("client-script"):
        head.insert(0, "client-script 2")
    return "\n".join(head + inputs()) + "\n"

