"""Mapped boundaries and the next useful observation for cross-domain sensitivity runs."""

# Each target is a real game class. The loader verifies its location before installing the fault.
DEFECTS = {
    "client-swing": ("clientstep", "feel-steps", "Observe the first swing counter before interpolation."),
    "client-wheel": ("clientstep", "basics", "Observe the wheel delta and selected hotbar slot together."),
    "client-jump": ("clientstep", "basics", "Observe vertical velocity immediately after the jump."),
    "client-pitch": ("clientstep", "feel-steps", "Observe pitch at both sound dispatch and consumption."),
    "client-damage": ("clientstep", "combat", "Observe the incoming damage amount before armor or immunity."),
    "wire-time": ("wire", "single", "Record the unnormalized world time in each time update."),
    "wire-spawn-y": ("wire", "single", "Record all three spawn coordinates on the wire."),
    "wire-health": ("wire", "single", "Observe health in the outgoing health update."),
    "wire-prechunk-z": ("wire", "single", "Observe requested and emitted pre-chunk coordinates."),
    "save-stack-count": ("saves", "scripted-world", "Observe Count at its NBT path before and after reload."),
    "save-time": ("saves", "fresh-world", "Observe saved Time at each level.dat generation."),
    "save-key-order": ("saves", "fresh-world", "Record tag order alongside the normalized compound."),
    "terrain-ore-size": ("terrain", "gen-1-o", "Observe the ore attempt size and the affected block positions."),
    "terrain-lake-material": ("terrain", "gen-1-o", "Observe the lake material at every successful placement."),
    "terrain-tree-height": ("terrain", "gen-1-o", "Observe proposed and accepted canopy height."),
    "terrain-cave-seed": ("terrain", "gen-1-o", "Observe the cave-carver seed in source and destination chunks."),
    "terrain-surface": ("terrain", "gen-1-o", "Observe the biome top material before surface replacement."),
    "terrain-decoration-rng": ("terrain", "gen-1-o", "Record the generator state at each population attempt."),
}


def terrain_manifest(directory):
    entries = {}
    for filename in ("digests.sha256", "origin-halo-digests.sha256", "real-start-digests.sha256", "targeted-digests.sha256"):
        path = directory / filename
        for line in path.read_text().splitlines():
            if not line.strip() or line.startswith("#"):
                continue
            name, dim, digest = line.split()
            key = name + {"0": "-o", "-1": "-n"}[dim]
            if key in entries or len(digest) != 64:
                raise ValueError(f"invalid terrain pin for {key}")
            entries[key] = (path, digest)
    return entries


def survivor(row, observation):
    output = {"terrain": "terrain trace for the frozen observation window", "saves": "save digest",
              "wire": "normalized packet trace and client state", "clientstep": "client state trace",
              "lockstep": "server state trace", "lighting": "mid-update lighting trace",
              "render": "render evidence and options output", "protocol": "protocol smoke trace and signature",
              "census": "entity and item census TSVs"}[row["domain"]]
    return dict(game=row["game"], domain=row["domain"], case=row["case"], mutant=row["mutant"],
                activation=row["activation"], control=row["control"], candidate=row["candidate"],
                reason=f"The witness confirms an effect. The {output} matched the control byte for byte.",
                next_observation=observation)
