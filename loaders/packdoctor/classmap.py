"""Effective class resolution for jar-mods and mods/ archives, and Block array size detection."""

from collections import defaultdict
from dataclasses import dataclass
from hashlib import sha256
import io
import struct
import zipfile

BLOCK_CLASSES = ("uu", "na", "pb")
OP_LENGTH = {
    0x10: 2, 0x11: 3, 0x12: 2, 0x13: 3, 0x14: 3, 0x15: 2, 0x16: 2, 0x17: 2, 0x18: 2, 0x19: 2,
    0x36: 2, 0x37: 2, 0x38: 2, 0x39: 2, 0x3a: 2, 0xa9: 2, 0xbc: 2, 0xc4: 4, 0xc5: 4,
    0x84: 3, 0x99: 3, 0x9a: 3, 0x9b: 3, 0x9c: 3, 0x9d: 3, 0x9e: 3, 0x9f: 3, 0xa0: 3, 0xa1: 3,
    0xa2: 3, 0xa3: 3, 0xa4: 3, 0xa5: 3, 0xa6: 3, 0xa7: 3, 0xa8: 3, 0xb2: 3, 0xb3: 3, 0xb4: 3,
    0xb5: 3, 0xb6: 3, 0xb7: 3, 0xb8: 3, 0xbb: 3, 0xbd: 3, 0xc0: 3, 0xc1: 3, 0xc6: 3, 0xc7: 3,
    0xb9: 5, 0xba: 5, 0xc8: 5, 0xc9: 5,
}


@dataclass(frozen=True)
class ClassCopy:
    mod: object
    kind: str  # "jar" or "mods"
    sha256: str


@dataclass(frozen=True)
class ClassEntry:
    name: str
    copies: list
    winner: str | None  # winning mod id, or None for vanilla official JAR
    reason: str
    official: bool
    different: bool
    conflict: str  # "none", "identical", "mods-overrides-jar", "mods-conflict", "jar-overwrite", "classpath-order"


class ClassMap:
    def __init__(self, entries, winners, agent):
        self.entries = entries
        self.winners = winners
        self.agent = agent

    def winner_of(self, cls):
        return self.winners.get(cls)


def effective_install(mod, units):
    if mod.install in ("jarmod", "mods"):
        return mod.install
    if any(u["overrides"] or u["format"].startswith("jar-mod") for u in units):
        return "jarmod"
    return "mods"


def read_archive_classes(archive_path, wanted):
    """Return {internal_class_name: bytes} for WANTED classes in ARCHIVE_PATH (including nested META-INF/jars/)."""
    found = {}
    if not wanted:
        return found
    targets = {cls + ".class": cls for cls in wanted}

    def scan_zip(zf):
        for name in zf.namelist():
            if name in targets:
                found[targets[name]] = zf.read(name)
            elif name.startswith("META-INF/jars/") and name.endswith(".jar") and len(found) < len(targets):
                with zipfile.ZipFile(io.BytesIO(zf.read(name))) as nested:
                    scan_zip(nested)

    with zipfile.ZipFile(archive_path) as zf:
        scan_zip(zf)
    return found


def resolve_classes(pack, facts):
    """Build ClassMap across PACK in pack.order using jarmod-agent or standard classloading precedence."""
    rank = {name: i for i, name in enumerate(pack.order)}
    ordered = sorted(pack.mods, key=lambda m: rank.get(m.id, len(pack.order)))
    official_set = set()
    raw_slots = defaultdict(list)  # cls -> [(mod, kind, sha_or_none)]
    for mod in ordered:
        units = facts.get(mod.id, [])
        kind = "jar" if effective_install(mod, units) == "jarmod" else "mods"
        seen_in_mod = {}
        for unit in units:
            for ov in unit["overrides"]:
                official_set.add(ov["class"])
                seen_in_mod[ov["class"]] = ov["sha256"]
            for cls in unit["classes"]:
                seen_in_mod.setdefault(cls, None)
        for cls, sha in seen_in_mod.items():
            raw_slots[cls].append((mod, kind, sha))

    need_hash = defaultdict(set)
    for cls, slots in raw_slots.items():
        if len(slots) > 1:
            for mod, _, sha in slots:
                if sha is None:
                    need_hash[mod.id].add(cls)

    by_id = {m.id: m for m in ordered}
    digests = {}
    for mod_id, classes in need_hash.items():
        raw = read_archive_classes(by_id[mod_id].archive, classes)
        digests[mod_id] = {cls: sha256(b).hexdigest()[:16] for cls, b in raw.items()}

    entries = {}
    winners = {}
    agent = pack.agent == "jarmod-agent"
    for cls, slots in raw_slots.items():
        copies = [ClassCopy(mod, kind, sha or digests.get(mod.id, {}).get(cls, cls))
                  for mod, kind, sha in slots]
        official = cls in official_set
        different = len({c.sha256 for c in copies}) > 1
        winner, reason, conflict = pick_winner(copies, official, different, agent)
        winner_id = winner.mod.id if winner is not None else None
        entries[cls] = ClassEntry(cls, copies, winner_id, reason, official, different, conflict)
        winners[cls] = winner_id
    return ClassMap(entries, winners, pack.agent)


def pick_winner(copies, official, different, agent):
    jar = [c for c in copies if c.kind == "jar"]
    mods = [c for c in copies if c.kind == "mods"]
    if len(copies) == 1:
        only = copies[0]
        return only, f"only {only.mod.id} provides it", "none"
    if not different and not (agent and len(mods) >= 2 and (jar or official)):
        winner = mods[0] if (agent and len(mods) == 1) else (jar[-1] if jar else mods[0])
        return winner, "all archive copies are identical", "identical"
    if agent:
        if len(mods) == 1:
            winner = mods[0]
            ck = "mods-overrides-jar" if (jar or official) else "none"
            reason = f"jarmod-agent gives mods/ archive {winner.mod.id} priority over jar-mods"
            return winner, reason, ck
        if len(mods) >= 2:
            if jar:
                winner = jar[-1]
                reason = f"multiple mods/ copies cause jarmod-agent fallback to jar-mod {winner.mod.id}"
            elif official:
                winner = None
                reason = "multiple mods/ copies cause jarmod-agent fallback to the official JAR"
            else:
                winner = mods[0]
                reason = f"multiple mods/ copies fall back to first mods/ archive {winner.mod.id}"
            return winner, reason, "mods-conflict"
        winner = jar[-1]
        return winner, f"last jar-mod in install order makes {winner.mod.id} win", "jar-overwrite"
    if jar:
        winner = jar[-1]
        return winner, f"last jar-mod in install order makes {winner.mod.id} win", "jar-overwrite"
    winner = mods[0]
    return winner, f"first archive on the classpath makes {winner.mod.id} win", "classpath-order"


def block_array_limit(pack, classmap):
    """Detect expanded Block[] array size (e.g. 32000 -> max id 31999) in the winning Block class."""
    for cls in BLOCK_CLASSES:
        entry = classmap.entries.get(cls)
        if not entry or not entry.winner:
            continue
        raw = read_archive_classes(pack.mod(entry.winner).archive, {cls}).get(cls)
        if not raw:
            continue
        size = parse_clinit_anewarray(raw, cls)
        if size and size > 256:
            return size - 1
    return None


def parse_clinit_anewarray(raw, block_cls):
    if len(raw) < 10 or raw[:4] != b"\xca\xfe\xba\xbe":
        return None
    cp_count = struct.unpack(">H", raw[8:10])[0]
    pos = 10
    cp = [None] * cp_count
    idx = 1
    while idx < cp_count:
        tag = raw[pos]
        if tag == 1:
            ln = struct.unpack(">H", raw[pos + 1:pos + 3])[0]
            cp[idx] = ("utf", raw[pos + 3:pos + 3 + ln].decode("utf-8", "replace"))
            pos += 3 + ln
        elif tag == 3:
            cp[idx] = ("int", struct.unpack(">i", raw[pos + 1:pos + 5])[0])
            pos += 5
        elif tag == 4:
            pos += 5
        elif tag in (5, 6):
            pos += 9
            idx += 1
        elif tag in (7, 8, 16, 19, 20):
            cp[idx] = (tag, struct.unpack(">H", raw[pos + 1:pos + 3])[0])
            pos += 3
        elif tag in (9, 10, 11, 12, 17, 18):
            pos += 5
        elif tag == 15:
            pos += 4
        else:
            return None
        idx += 1

    def utf(i):
        return cp[i][1] if 0 < i < cp_count and cp[i] and cp[i][0] == "utf" else ""

    def cname(i):
        return utf(cp[i][1]) if 0 < i < cp_count and cp[i] and cp[i][0] == 7 else ""

    pos += 6
    if_count = struct.unpack(">H", raw[pos:pos + 2])[0]
    pos += 2 + 2 * if_count
    fields_count = struct.unpack(">H", raw[pos:pos + 2])[0]
    pos += 2
    for _ in range(fields_count):
        ac = struct.unpack(">H", raw[pos + 6:pos + 8])[0]
        pos += 8
        for _ in range(ac):
            ln = struct.unpack(">I", raw[pos + 2:pos + 6])[0]
            pos += 6 + ln
    methods_count = struct.unpack(">H", raw[pos:pos + 2])[0]
    pos += 2
    best = None
    for _ in range(methods_count):
        _, name_i, _, ac = struct.unpack(">HHHH", raw[pos:pos + 8])
        pos += 8
        for _ in range(ac):
            aname = utf(struct.unpack(">H", raw[pos:pos + 2])[0])
            ln = struct.unpack(">I", raw[pos + 2:pos + 6])[0]
            body = raw[pos + 6:pos + 6 + ln]
            pos += 6 + ln
            if utf(name_i) == "<clinit>" and aname == "Code" and len(body) >= 8:
                code_len = struct.unpack(">I", body[4:8])[0]
                code = body[8:8 + code_len]
                val = scan_code_anewarray(code, cp, cname, block_cls)
                if val is not None:
                    best = max(best or 0, val)
    return best


def scan_code_anewarray(code, cp, cname, block_cls):
    i = 0
    last_int = None
    best = None
    while i < len(code):
        op = code[i]
        if 0x02 <= op <= 0x08:
            last_int = op - 0x03
            i += 1
        elif op == 0x10 and i + 1 < len(code):
            last_int = struct.unpack("b", code[i + 1:i + 2])[0]
            i += 2
        elif op == 0x11 and i + 2 < len(code):
            last_int = struct.unpack(">h", code[i + 1:i + 3])[0]
            i += 3
        elif op == 0x12 and i + 1 < len(code):
            entry = cp[code[i + 1]] if code[i + 1] < len(cp) else None
            last_int = entry[1] if entry and entry[0] == "int" else None
            i += 2
        elif op == 0x13 and i + 2 < len(code):
            idx = struct.unpack(">H", code[i + 1:i + 3])[0]
            entry = cp[idx] if idx < len(cp) else None
            last_int = entry[1] if entry and entry[0] == "int" else None
            i += 3
        elif op == 0xbd and i + 2 < len(code):
            idx = struct.unpack(">H", code[i + 1:i + 3])[0]
            if cname(idx) == block_cls and last_int is not None:
                best = max(best or 0, last_int)
            last_int = None
            i += 3
        elif op == 0xaa:
            pad = (4 - ((i + 1) % 4)) % 4
            p = i + 1 + pad
            if p + 12 > len(code):
                break
            low, high = struct.unpack(">ii", code[p + 4:p + 12])
            i = p + 12 + max(0, high - low + 1) * 4
            last_int = None
        elif op == 0xab:
            pad = (4 - ((i + 1) % 4)) % 4
            p = i + 1 + pad
            if p + 8 > len(code):
                break
            npairs = struct.unpack(">i", code[p + 4:p + 8])[0]
            i = p + 8 + max(0, npairs) * 8
            last_int = None
        elif op == 0xc4 and i + 1 < len(code):
            i += 6 if code[i + 1] == 0x84 else 4
            last_int = None
        else:
            last_int = None
            i += OP_LENGTH.get(op, 1)
    return best
