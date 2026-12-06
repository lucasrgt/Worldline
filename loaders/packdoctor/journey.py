"""The optimization lab's frame journey: worldline.profiling.CameraJourney (still view, yaw, pitch, strafe, dolly,
orbit, vertical scan, occluder pass, chunk teleports, recovery) over one arena with mobs, TileEntity renderers,
torches in rain and the occluder wall, so every render phase is exercised the same way in every run of every build.

`journey client` drives it through the client lockstep (GL calls go to a stand-in: CPU-side frame cost, with the
lockstep trace as behaviour); `journey render` drives it on headless Mesa llvmpipe (PackJourneyMain: real
rasterization, with a hash of every frame's pixels as behaviour). Arena coordinates are relative to the floor:
y 0 is where the player stands. A lab file's `focus X Y Z` and `scene FILE` replace the arena with a modder's own
scene (render journey)."""

import client_trial
import labtools

FOCUS = (0.5, 0.0, 8.5)
SETUP_TICKS = 20
FLOOR_Y = 64  # the flat Mesa world's first free layer: arena y 0
ARENA = [  # (lockstep op, render-scene directive), both relative to the arena floor
    ("fill -24 -1 -16 24 -1 32 1 0", "fill -24 -1 -16 24 -1 32 1 0"),
    ("fill -24 0 -16 24 14 32 0 0", None),
    ("spawn Pig -2 0 10", "mob Pig -1.5 0 10.5 30"), ("spawn Cow 3 0 11", "mob Cow 3.5 0 11.5 200"),
    ("spawn Sheep -4 0 6", "mob Sheep -3.5 0 6.5 90"), ("spawn Chicken 1 0 13", "mob Chicken 1.5 0 13.5 0"),
    ("set -3 0 4 52 0", "spawner -3 0 4 Pig"),
    ("set 0 0 4 63 8", "sign 0 0 4 standing 8 Worldline|lab"),
    ("set 3 0 4 63 8", "sign 3 0 4 standing 8 frame|journey"),
    ("set -1 0 8 62 2", "block -1 0 8 62 2"), ("set 2 0 8 54 0", "block 2 0 8 54 0"),
    ("set -2 0 6 50 5", "block -2 0 6 50 5"), ("set 2 0 6 50 5", "block 2 0 6 50 5"),
    ("set 0 0 12 50 5", "block 0 0 12 50 5"),
]


def wall(focus=FOCUS):
    x1, y1, z1, x2, y2, z2 = labtools.occluder(focus)
    return f"fill {x1} {y1} {z1} {x2} {y2} {z2} 1 0"


def ticks(phase_ticks=40):
    return SETUP_TICKS + 10 * phase_ticks + 5


def inputs(focus=FOCUS):
    """The lockstep's `@ TICK OP` lines: the arena and the occluder at tick 1, the first pose at tick 2, then the
    journey from tick SETUP_TICKS + 1 (one tp and one look per tick), and Escape at the end."""
    journey = labtools.script(focus, SETUP_TICKS + 1)
    setup = [f"@ 1 {op}" for op, _ in ARENA if op] + [f"@ 1 {wall(focus)}", "@ 1 weather rain"]
    setup += ["@ 2 " + line.split(" ", 2)[2] for line in journey[:2]]
    end = ticks() - 4
    return setup + journey + [f"@ {end} key escape down", f"@ {end} key escape up"]


def script(base, focus=FOCUS):
    """A client-script for BASE: the frozen header with `render frames`, then inputs()."""
    head = client_trial.header(base, ticks())
    if head and not head[0].startswith("client-script"):
        head.insert(0, "client-script 2")
    return "\n".join(head + inputs(focus)) + "\n"


def lift(directive, dy):
    """A render-scene directive with its y coordinates moved by DY."""
    cells = directive.split(" ")
    kind = cells[0]
    ys = {"fill": (2, 5), "block": (2,), "spawner": (2,), "sign": (2,)}.get(kind, ())
    for index in ys:
        cells[index] = str(int(cells[index]) + dy)
    if kind == "mob":
        cells[3] = str(float(cells[3]) + dy)
    return " ".join(cells)


RENDER_FOCUS = (FOCUS[0], FOCUS[1] + FLOOR_Y, FOCUS[2])


def scene(focus=RENDER_FOCUS):
    """The arena as a `render-scene 1` file on the flat Mesa world (FOCUS in its coordinates), its camera on the
    journey's first pose."""
    pose = labtools.poses(focus).splitlines()[2].split()
    lines = ["render-scene 1", "name lab-journey", "world flat", "seed 17320110707", "preload 3",
             "camera " + " ".join(pose[3:8]), "graphics fancy", "render-distance 2", "gui-scale 2",
             "time 6000", "weather rain", "partial-ticks 0.0", f"ticks {SETUP_TICKS}", "screen none", "hide-gui 0",
             "health 20", "air 300"]
    dy = int(focus[1]) - int(FOCUS[1])
    lines += [lift(d, dy) for _, d in ARENA if d] + [lift(wall(FOCUS), dy)]
    return "\n".join(lines) + "\n"


def render_poses(focus=RENDER_FOCUS):
    """The journey's `camera-journey 1` poses around FOCUS in the Mesa world's coordinates."""
    return labtools.poses(focus)
