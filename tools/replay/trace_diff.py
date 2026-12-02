"""Compare Worldline traces at the recorded observation boundary."""
import argparse
from dataclasses import dataclass
from difflib import SequenceMatcher
import hashlib
import io
from itertools import zip_longest
import json
from pathlib import Path
import re
import sys

from trace_fields import PACKET, header, parse_lines

TIME = re.compile(rb' t=(-?\d+)(?= |\r?$)')
INT = re.compile(rb'-?\d+$')


@dataclass
class Section:
    key: tuple
    offset: int
    number: int
    dimension: str
    size: int = 0
    lines: int = 0
    digest: bytes = b""


class Source:
    def __init__(self, path):
        self.path = Path(path)
        self.sections = []
        self.lines = 0
        with self.path.open("rb") as stream:
            self.form = header(stream.readline().decode("utf-8"))
            stream.seek(0)
            key, dim, offset = ("header",), "0", 0
            for raw in stream:
                self.lines += 1
                atoms = raw.split(None, 3)
                tag = atoms[0] if atoms else b""
                family = self.form[0]
                if tag == b"t" and family in ("lockstep-trace", "client-trace"):
                    key = ("tick", int(atoms[1]))
                    if family == "lockstep-trace":
                        dim = "0"
                elif family == "wire-trace" and PACKET.fullmatch(tag.decode("ascii")):
                    timing = TIME.findall(raw)
                    key = ("wire", tag.decode(), int(timing[-1]) if timing else None)
                elif family == "terrain-trace" and INT.fullmatch(tag):
                    key = ("column", dim, tag.decode())
                elif family == "saves-digest" and tag == b"file":
                    key = ("file", atoms[1].decode())
                if not self.sections or self.sections[-1].key != key:
                    if self.sections:
                        self.sections[-1].digest = digest.digest()
                    self.sections.append(Section(key, offset, self.lines, dim))
                    digest = hashlib.sha256()
                digest.update(raw)
                self.sections[-1].size += len(raw)
                self.sections[-1].lines += 1
                offset += len(raw)
                if tag in (b"dimension", b"w") and len(atoms) > 1:
                    dim = atoms[1].decode()
            self.sections[-1].digest = digest.digest()

    def rows(self, section):
        with self.path.open("rb") as stream:
            stream.seek(section.offset)
            raw = stream.read(section.size).decode("utf-8")
        return parse_lines(io.StringIO(raw, newline="\n"), self.form[0], section.number, section.dimension)

    def row_at(self, number):
        if number > self.lines:
            return None
        section = next(group for group in reversed(self.sections) if group.number <= number)
        return self.rows(section)[number - section.number]

    def context(self, line, radius):
        if line is None:
            return []
        low = max(1, line - radius)
        # Start at the section containing the requested window, including the previous tick when needed.
        section = next(group for group in reversed(self.sections) if group.number <= low)
        found = []
        with self.path.open("rb") as stream:
            stream.seek(section.offset)
            for n, raw in enumerate(stream, section.number):
                if n > line + radius:
                    break
                if n >= low:
                    found.append({"line": n, "text": raw.decode().rstrip("\r\n")})
        return found


def aligned(left, right, key):
    """Align ordered observations by identity; additions do not shift the rest of a tick."""
    matcher = SequenceMatcher(None, [key(x) for x in left], [key(x) for x in right], autojunk=False)
    for _, a, b, c, d in matcher.get_opcodes():
        for index in range(max(b-a, d-c)):
            yield (left[a+index] if a+index < b else None, right[c+index] if c+index < d else None)


def differing(left, right):
    if left is None or right is None:
        return {"record": {"expected": left.raw if left else None, "observed": right.raw if right else None}}
    before, after = {"record": left.record, **left.fields}, {"record": right.record, **right.fields}
    changes = {k: {"expected": before.get(k), "observed": after.get(k)}
               for k in dict.fromkeys([*before, *after]) if before.get(k) != after.get(k)}
    if left.eol != right.eol:
        changes["lineEnding"] = {"expected": repr(left.eol), "observed": repr(right.eol)}
    if not changes and left.raw != right.raw:
        changes["layout"] = {"expected": left.raw, "observed": right.raw}
    return changes


def view(row):
    return {"line": row.number, "tick": row.tick, "text": row.raw} if row else None


def physical_first(left, right, radius):
    offset = 0
    number = 1
    for a, b in zip(left.sections, right.sections):
        if a.digest != b.digest:
            break
        offset += a.size
        number += a.lines
    with left.path.open("rb") as old, right.path.open("rb") as new:
        old.seek(offset)
        new.seek(offset)
        for line, (before, after) in enumerate(zip_longest(old, new), number):
            if before != after:
                x, y = left.row_at(line), right.row_at(line)
                return {"line": line, "tick": x.tick if x else y.tick,
                        "expected": view(x), "observed": view(y), "fields": differing(x, y),
                        "expectedContext": left.context(line, radius),
                        "observedContext": right.context(line, radius)}
    return None


def compare(expected, observed, context=2):
    if context < 0:
        raise ValueError("context must be nonnegative")
    left, right = Source(expected), Source(observed)
    if left.form != right.form:
        raise ValueError(f"trace formats differ: {left.form} and {right.form}")
    first = physical_first(left, right, context)
    changes, subjects = 0, {}
    for a, b in aligned(left.sections, right.sections, lambda section: section.key):
        if a and b and a.digest == b.digest:
            continue
        old, new = left.rows(a) if a else [], right.rows(b) if b else []
        for x, y in aligned(old, new, lambda row: row.key):
            fields = differing(x, y)
            if not fields:
                continue
            changes += 1
            ids = set()
            for row in (x, y):
                if row:
                    ids.update(row.subjects)
            tick = x.tick if x and x.tick is not None else (y.tick if y else None)
            for kind, ident in sorted(ids):
                item = subjects.setdefault(kind, {}).setdefault(ident, {"count": 0, "firstTick": tick, "lastTick": tick})
                item["count"] += 1
                if tick is not None:
                    item["firstTick"] = min(v for v in (tick, item["firstTick"]) if v is not None)
                    item["lastTick"] = max(v for v in (tick, item["lastTick"]) if v is not None)
    return {"schema": "worldline.trace-diff.v1", "format": " ".join(map(str, left.form)),
            "matched": first is None, "differingRows": changes, "first": first, "propagation": subjects}


def render(report):
    if report["matched"]:
        return f'{report["format"]} MATCH'
    first = report["first"]
    description = [report["format"] + " DIVERGED"]
    for side in ("expected", "observed"):
        row = first[side]
        if row:
            position = f'line {row["line"]}'
            if row["tick"] is not None:
                position += f', tick {row["tick"]}'
            description.append(f"{side} {position}")
        else:
            description.append(f"{side} <absent>")
        for nearby in first[side + "Context"]:
            marker = ">" if row and nearby["line"] == row["line"] else " "
            description.append(f'{marker} {nearby["line"]} {nearby["text"]}')
    for name, values in first["fields"].items():
        description.append(f'{name}: {values["expected"]!r} -> {values["observed"]!r}')
    description.append(f'differing rows: {report["differingRows"]}')
    for kind, subjects in report["propagation"].items():
        description.append(f'{kind}: ' + ", ".join(subjects))
    return "\n".join(description)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("expected", type=Path)
    cli.add_argument("observed", type=Path)
    cli.add_argument("--context", type=int, default=2, metavar="N")
    cli.add_argument("--format", choices=["text", "json"], default="text")
    cli.add_argument("--output", type=Path)
    args = cli.parse_args()
    try:
        report = compare(args.expected, args.observed, args.context)
        content = json.dumps(report, indent=2, ensure_ascii=False) if args.format == "json" else render(report)
        if args.output:
            args.output.write_text(content + "\n", encoding="utf-8")
        else:
            print(content)
        return 0 if report["matched"] else 3
    except (OSError, UnicodeError, IndexError, ValueError) as error:
        cli.exit(2, f"trace diff: {error}\n")


if __name__ == "__main__":
    sys.exit(main())
