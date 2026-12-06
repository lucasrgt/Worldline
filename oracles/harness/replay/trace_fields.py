"""Field and subject names from the Worldline recorder line grammars."""
import re
from dataclasses import dataclass
from typing import Optional

from trace_schema import FAMILIES, grammar, positional_names

TOKENS = re.compile(r'(?:[^\s"]|"(?:\\.|[^"\\])*")+')
PACKET = re.compile(r'(?:C\d+:)?(?:C2S|S2C)$')
INTEGER = re.compile(r'-?\d+$')
DIMENSIONS = re.compile(r'^(d|b|e|h|c\+|c-)(-1|1)$')


@dataclass(slots=True)
class Row:
    number: int
    raw: str
    eol: str
    tick: Optional[int]
    record: str
    fields: dict
    key: tuple
    subjects: tuple


def fields_of(atoms, names):
    fields = {}
    pos = 0
    for atom in atoms:
        name, sep, value = atom.partition("=")
        if not sep or not re.fullmatch(r'[A-Za-z_][A-Za-z0-9_.-]*', name):
            name = names[pos] if pos < len(names) else f"value[{pos + 1}]"
            value = atom
            pos += 1
        original = name
        index = 2
        while name in fields:
            name = f"{original}[{index}]"
            index += 1
        fields[name] = value
    return fields


def header(line):
    atoms = line.split()
    if len(atoms) != 2 or atoms[0] not in FAMILIES or not atoms[1].isdigit():
        raise ValueError("unrecognized Worldline trace header")
    family, version = atoms[0], int(atoms[1])
    grammar(family, version)
    return family, version


def parse_lines(lines, form, first_line, dimension):
    family, version = form
    rows = []
    tick = None
    region = ""
    for line, raw in enumerate(lines, first_line):
        body = raw.rstrip("\r\n")
        eol = raw[len(body):]
        atoms = TOKENS.findall(body)
        kind = atoms[0] if atoms else ""
        tag = kind
        args = atoms[1:]
        dim = dimension
        if family == "lockstep-trace" and (match := DIMENSIONS.fullmatch(kind)):
            tag, dim = match.groups()
        token = tag
        if family == "terrain-trace" and INTEGER.fullmatch(kind):
            tag, token, args = "chunk", "-", atoms
        names = list(positional_names(family, version, token, args))
        if family == "lockstep-trace" and tag == "e" and len(args) > 14 and "=" in args[14]:
            args = [*args[:14], *re.split(r',(?=[a-zA-Z][a-zA-Z0-9_]*=)', args[14]), *args[15:]]
        fields = fields_of(args, names)
        if family in ("lockstep-trace", "client-trace"):
            if tag == "t" and args:
                tick = int(args[0])
                if family == "lockstep-trace":
                    dimension = dim = "0"
            elif kind == "setup":
                tick = 0
                dimension = dim = "0"
            if family == "client-trace" and tag == "t" and "dim" in fields:
                dimension = dim = fields["dim"]
            if tag == "w" and args:
                dimension = dim = args[0]
        elif family == "wire-trace":
            tick = int(fields["t"]) if "t" in fields else None
        if tag == "dimension" and args:
            dimension = dim = args[0]
        if family == "saves-digest" and tag == "file":
            region = fields.get("path", "")
        subjects = []
        def add(category, *parts):
            subjects.append((category, " ".join(str(v) for v in parts if v != "")))
        if tag == "b":
            add("blocks", dim, *args[:3])
        elif tag == "e" and args:
            add("entities", dim, args[0])
        elif family == "client-trace" and tag == "p":
            add("entities", dim, "player")
        elif tag in ("chunk", "h", "c+", "c-"):
            add("chunks", region or dim, *args[:2])
        elif tag == "file":
            add("files", region)
        elif family == "wire-trace" and PACKET.fullmatch(kind):
            add("packets", kind, *args[:3])
            for name in ("eid", "entity", "target", "user", "vehicle", "passenger"):
                if re.fullmatch(r'E\d+', fields.get(name, "")):
                    add("entities", fields[name])
            if fields.get("name") in ("BlockChange", "BlockAction") and "pos" in fields:
                add("blocks", fields["pos"])
        elif tag == "k":
            add("packets", *args[:3])
        effective_tick = tick
        if family == "client-trace" and tag == "i":
            effective_tick = 0 if tick is None else tick + 1
        key = kind if tag != "chunk" else tag
        identity = subjects[0] if subjects else ()
        if family == "wire-trace" and PACKET.fullmatch(kind):
            identity = (fields.get("id"), fields.get("name"), fields.get("pos"), fields.get("eid"))
        key = (effective_tick, dim, key, identity)
        rows.append(Row(line, body, eol, effective_tick, kind, fields, key, tuple(subjects)))
    return rows
