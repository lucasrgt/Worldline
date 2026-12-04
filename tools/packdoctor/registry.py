"""Effective ID tables of a pack: each registration's numeric id after MLProp defaults, archive configs and the
pack's own config files, plus the official JAR's table for the same era."""

from pathlib import Path, PurePosixPath

from facts import ROOT, pack_facts

LIMITS = {"block": (1, 255), "item": (256, 31999), "entity": (1, 255), "entity-mp": (1, 255), "packet": (0, 255)}
NUMERIC = ("block", "item", "entity", "entity-mp", "packet", "smelting")
VANILLA = {"b1.7.3": ("artifacts/minecraft-b1.7.3-server.properties", "server"),
           "1.2.5": ("artifacts/minecraft-1.2.5-client.properties", "1.2.5")}


def era(units):
    return "1.2.5" if any(u["target"] == "1.2.5" for u in units) else "b1.7.3"


class Resolver:
    """Resolves a claim value of one mod: literal, static field, MLProp with config, or id of a held object."""

    def __init__(self, pack, mod, units):
        self.units = units
        self.constants = {k: v for u in units for k, v in u["constants"].items()}
        self.holders = {k: v for u in units for k, v in u["holders"].items()}
        self.props = {f'{p["class"]}.{p["field"]}': p for u in units for p in u["mlprops"]}
        self.embedded = {(c["site"], c["key"]): c for u in units for c in u["claims"] if c["source"].startswith("config:")}
        self.pack = pack
        self.mod = mod

    def config_value(self, cls, name):
        simple = cls.rsplit("/", 1)[-1] + ".cfg"
        for config in sorted(self.pack.config):
            if PurePosixPath(config).name == simple:
                value = self.pack.config_text(config).get(name)
                if value is not None:
                    return int(value), f"pack config {config}"
        embedded = self.embedded.get((simple, name))
        if embedded:
            return int(embedded["value"]["literal"]), f"archive config {simple}"
        return None

    def resolve(self, value, depth=0):
        """(id or None, how it was found)."""
        offset = value.get("offset", 0)
        if "literal" in value:
            return int(value["literal"]) + offset, "literal"
        if "field" in value:
            prop = self.props.get(value["field"])
            if prop:
                found = self.config_value(prop["class"], prop["name"])
                if found:
                    return found[0] + offset, found[1]
                if "default" in prop:
                    return prop["default"] + offset, f'MLProp {prop["name"]} default'
            if value["field"] in self.constants:
                return self.constants[value["field"]] + offset, "static constant"
            return None, f'unresolved field {value["field"]}'
        if "idOf" in value and value["idOf"] in self.holders and depth < 4:
            held = self.holders[value["idOf"]]
            number, how = self.resolve(held["value"], depth + 1)
            if number is not None and held["kind"] == "item":
                number += 256
            return number, f'id of {value["idOf"]} ({how})'
        return None, "not a constant"


def mod_table(pack, mod, units):
    """Registrations of one mod: kind, key, effective id, site and how the id was found."""
    resolver = Resolver(pack, mod, units)
    rows = []
    for unit in units:
        for claim in unit["claims"]:
            if claim["source"] != "bytecode":
                continue
            value = {k: v for k, v in claim["value"].items() if k != "type"}
            number, how = resolver.resolve(value) if value else (None, "named")
            if number is not None and claim["kind"] == "item":
                number += 256
            rows.append({"kind": claim["kind"], "key": claim["key"], "id": number, "how": how,
                         "type": claim["value"].get("type", claim["key"]), "site": claim["site"], "mod": mod,
                         "unit": unit["unit"]})
    return rows


def vanilla_paths(target, vanilla=None):
    """Official (side, path) pairs available for TARGET, or resolved VANILLA override."""
    if vanilla:
        labels = ("client", "server") if target == "b1.7.3" else ("1.2.5", "1.2.5")
        seen = []
        for side, raw in zip(labels, vanilla):
            path = Path(raw)
            if path.is_file() and (side, path) not in seen:
                seen.append((side, path))
        return seen
    descriptors = [("server", "artifacts/minecraft-b1.7.3-server.properties"),
                   ("client", "artifacts/minecraft-b1.7.3-client.properties")] if target == "b1.7.3" else [VANILLA[target][::-1]]
    out = []
    for side, rel in descriptors:
        props = ROOT / rel
        if not props.is_file():
            continue
        for line in props.read_text().splitlines():
            if line.startswith("local.path="):
                path = ROOT / line.split("=", 1)[1].strip()
                if path.is_file():
                    out.append((side, path))
    return out


def vanilla_facts(target, vanilla=None):
    """Cached PackFacts units for the official JARs of TARGET."""
    paths = vanilla_paths(target, vanilla)
    if not paths:
        return []
    from pack_input import ModInput, Pack
    from pack_model import file_hash
    units = []
    for side, path in paths:
        pack = Pack(f"vanilla-{side}", [ModInput("minecraft@" + side, path, file_hash(path))], [], {})
        units.extend(pack_facts(pack).get("minecraft", []))
    return units


def vanilla_table(target, vanilla=None):
    """The official JAR's registrations (or VANILLA's server stand-in), empty when the JAR is not installed."""
    descriptor, side = VANILLA[target]
    path = Path(vanilla[1]) if vanilla else None
    props = ROOT / descriptor
    if path is None and props.is_file():
        for line in props.read_text().splitlines():
            if line.startswith("local.path="):
                path = ROOT / line.split("=", 1)[1].strip()
    if not path or not path.is_file():
        return []
    from pack_input import ModInput, Pack
    from pack_model import file_hash
    pack = Pack("vanilla", [ModInput("minecraft@" + side, path, file_hash(path))], [], {})
    units = pack_facts(pack)["minecraft"]
    return mod_table(Pack("vanilla", [], [], {}), "minecraft", units)


def pack_tables(pack, facts, vanilla=None):
    """(mod rows by mod id, vanilla rows, era) for the pack."""
    tables = {m.id: mod_table(pack, m.id, facts.get(m.id, [])) for m in pack.mods if not m.loader}
    target = era([u for units in facts.values() for u in units])
    return tables, vanilla_table(target, vanilla), target
