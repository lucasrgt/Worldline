"""Lockstep scripts for Pack Doctor runs: a base variant's header with the run's tick count, and inputs that
place blocks, spawn entities, hand out items, fill chests and save the world through an op client."""

import re

from facts import ROOT

PLAYERS = ("probe", "probe2", "probe3", "probe4", "probe5", "probe6", "probe7", "probe8")
CHEST = 54


def header(base, ticks, nether=True):
    """The header of the base's first frozen script, or of a variant built on it (modloadermp+probe for
    modloadermp): the same loader lines; runtime_trial rewrites the mod lines for each run."""
    found = sorted((ROOT / "evidence/b1.7.3").glob(f"{base}*/server-simulation/*.script"),
                   key=lambda path: (path.parts[-3] != base, str(path)))
    if not found:
        raise ValueError(f"no frozen server-simulation script for {base} or a variant built on it")
    script = found[0].read_text().splitlines()
    keep = [line for line in script if line and not line.startswith(("@", "#", "ticks ", "nether ", "mobs "))]
    return keep + [f"ticks {ticks}", "mobs 0"] + (["nether 1"] if nether else [])


def registry(lines):
    """Rows of the r lines: kind, raw id (or None), namespace, key and class."""
    rows = []
    for line in lines:
        match = re.fullmatch(r"r (\w+) (-|\d+) ([^ :]+):(\S+) (\S+)", line)
        if match:
            kind, raw, namespace, key, cls = match.groups()
            rows.append({"kind": kind, "id": None if raw == "-" else int(raw), "ns": namespace, "key": key,
                         "class": cls})
    return rows


class Inputs:
    """Inputs in tick order. Each method books the ticks its packets and the server need."""

    def __init__(self, start=2):
        self.tick, self.lines, self.players = start, [], 0

    def at(self, text, gap=1):
        self.lines.append(f"@ {self.tick} {text}")
        self.tick += gap

    def login(self):
        name = PLAYERS[self.players]
        self.at(f"login {self.players} {name} 1", 6)
        self.players += 1
        return self.players - 1, name

    def place(self, cells, nether=False):
        """CELLS: (dx, dz, id, meta); the overworld one above the surface, the nether at y 64."""
        for dx, dz, block, meta in cells:
            where = f"{dx} 64 {dz} {block} {meta} dim=-1" if nether else f"{dx} ~1 {dz} {block} {meta}"
            self.lines.append(f"@ {self.tick} set {where}")
        self.tick += 1

    def spawn(self, names, nether=False, row=-6):
        for index, name in enumerate(names):
            y = "64" if nether else "~1"
            self.lines.append(f"@ {self.tick} spawn {2 * index} {y} {row} {name} 0" + (" dim=-1" if nether else ""))
        self.tick += 1

    def give(self, items):
        """Hand out ITEMS (raw ids) 36 to a player, logging in more op players as needed."""
        for start in range(0, len(items), 36):
            _, name = self.login()
            for item in items[start:start + 36]:
                self.at(f"chat {self.players - 1} /give {name} {item} 1", 2)

    def chest(self, client, dx, dz, slots):
        """Clear chest clearance, place a chest next to CLIENT's feet and shift-click SLOTS (0-35)."""
        self.lines.append(f"@ {self.tick} pset {client} {dx} -1 {dz} 1 0")
        self.lines.append(f"@ {self.tick} pset {client} {dx} 1 {dz} 0 0")
        self.lines.append(f"@ {self.tick} pset {client} {dx - 1} 0 {dz} 0 0")
        self.lines.append(f"@ {self.tick} pset {client} {dx + 1} 0 {dz} 0 0")
        self.lines.append(f"@ {self.tick} pset {client} {dx} 0 {dz} {CHEST} 0")
        self.tick += 3
        self.at(f"place {client} {dx} 0 {dz} 1", 4)
        for slot in slots:
            window = 27 + slot if slot >= 9 else 54 + slot
            self.at(f"click {client} {window} 0 1", 2)
        self.at(f"close {client}", 2)

    def pickup_pen(self, client):
        """Settle CLIENT on ground and enclose feet in a 1-block stone rim so /give drops land nearby."""
        self.tick += 14
        self.lines.append(f"@ {self.tick} pset {client} 0 -1 0 1 0")
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                if dx or dz:
                    for dy in (0, 1, 2):
                        self.lines.append(f"@ {self.tick} pset {client} {dx} {dy} {dz} 1 0")
        self.tick += 2

    def save(self, client=0):
        self.at(f"chat {client} /save-all", 4)

    def script(self, head):
        return "\n".join(head + self.lines) + "\n"
