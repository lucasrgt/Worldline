"""Load recorder line shapes and positional field labels from the format contracts."""
from functools import lru_cache
from pathlib import Path
import re

FORMATS = Path(__file__).resolve().parents[2] / "contracts/formats"
FAMILIES = {"lockstep-trace", "client-trace", "wire-trace", "terrain-trace", "saves-digest"}
VER = re.compile(r"v(\d+)(?:-(\d+))?$")


@lru_cache(maxsize=None)
def grammar(family, version):
    rules = {}
    columns = None
    for line in (FORMATS / (family + ".format")).read_text().splitlines():
        tokens = line.strip().split()
        if not tokens or tokens[0].startswith("#"):
            continue
        def enabled():
            for token in tokens:
                match = VER.fullmatch(token)
                if match:
                    return int(match[1]) <= version <= int(match[2] or match[1])
            return True
        if line.startswith("versions ") and str(version) not in tokens[1:]:
            raise ValueError(f"unsupported trace version: {family} {version}")
        if line.startswith("line "):
            columns = [] if enabled() else None
            if columns is not None:
                rules.setdefault(tokens[1], []).append(columns)
        elif line.startswith("  ") and columns is not None and enabled():
            columns.append(tokens[0])
        elif not line.startswith("  "):
            columns = None
    return rules


@lru_cache(maxsize=2048)
def columns(family, version, kind, positional_count, discriminator):
    result = []
    score = None
    for rule in grammar(family, version).get(kind, []):
        positional = [name for name in rule if not name.endswith("=")]
        literals = [(i, name[1:-1]) for i, name in enumerate(positional) if name.startswith("'")]
        if any(i < len(discriminator) and discriminator[i] != literal for i, literal in literals):
            continue
        rank = (sum(i < len(discriminator) for i, _ in literals), -abs(len(positional) - positional_count))
        if score is None or rank > score:
            score = rank
            result = positional
    return result


def positional_names(family, version, kind, atoms):
    # Only the first positions select a shape. Do not cache complete tick or entity records.
    wire = family == "wire-trace" and ("S2C" in kind or "C2S" in kind)
    args = [a for a in atoms if not re.match(r'^[a-zA-Z_][\w.-]*=', a)]
    discriminator = ("", *args[1:3]) if wire else tuple(args[:1]) if kind == "i" else ()
    names = columns(family, version, kind, len(args), discriminator)
    for i, name in enumerate(names):
        if not name.startswith("'"):
            yield name
        elif wire and i in (1, 2):
            yield "id" if i == 1 else "name"
        elif kind == "i" and i == 0:
            yield "operation"
        else:
            yield f"literal[{i + 1}]"
