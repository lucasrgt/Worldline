"""Effective ID tables of a pack: MLProp, mod configs, ID Resolver remapping, class winners, and official JAR."""

from collections import defaultdict
from pathlib import Path, PurePosixPath
import re

from classmap import resolve_classes
from facts import ROOT, pack_facts

LIMITS = {"block": (1, 255), "item": (256, 31999), "entity": (1, 255), "entity-mp": (1, 255), "packet": (0, 255)}
NUMERIC = ("block", "item", "entity", "entity-mp", "packet", "smelting")
VANILLA = {
    "b1.7.3": {
        "server": ("games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties", "server"),
        "client": ("games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties", "client"),
    },
    "1.2.5": {
        "client": ("games/1.2.5/artifacts/minecraft-1.2.5-client.properties", "1.2.5"),
        "server": ("games/1.2.5/artifacts/minecraft-1.2.5-server.properties", "1.2.5"),
    },
}
IDR_LINE = re.compile(r"(?:Loading saved ID|User selected ID) (\d+) for (Block|Item) (\S+) from ([^.\s]+)\.")


def era(units):
    return "1.2.5" if any(u["target"] == "1.2.5" for u in units) else "b1.7.3"


def norm_mod_stem(name):
    stem = name.rsplit("/", 1)[-1].rsplit(".", 1)[0].lower()
    if stem.startswith("mod_"):
        stem = stem[4:]
    return re.sub(r"[^a-z0-9]+", "", stem)


def norm_prop_key(key):
    s = re.sub(r"[^a-z0-9]+", "", key.lower())
    for prefix in ("block", "item"):
        if s.startswith(prefix) and len(s) > len(prefix) + 2:
            s = s[len(prefix):]
    for suffix in ("blockid", "itemid", "id"):
        if s.endswith(suffix) and len(s) > len(suffix) + 1:
            s = s[:-len(suffix)]
    return s


class IdResolverTable:
    """ID Resolver remappings from IDResolverknownIDs.properties and IDResolver.txt."""

    def __init__(self, pack):
        self.exact = {}
        self.by_mod_req = defaultdict(set)
        self.by_cls_req = defaultdict(set)
        self.log_ids = defaultdict(set)
        self.hook_warnings = []
        self._load(pack)

    def _load(self, pack):
        for name, entry in sorted(pack.config.items()):
            base = PurePosixPath(name).name.lower()
            if base == "idresolverknownids.properties":
                text = Path(entry["file"]).read_text(errors="replace") if "file" in entry else "\n".join(
                    f"{k}={v}" for k, v in entry.get("properties", {}).items())
                for line in text.splitlines():
                    line = line.strip()
                    if not line or line.startswith("#") or "=" not in line:
                        continue
                    lhs, _, rhs = line.partition("=")
                    if not lhs.startswith(("BlockID.", "ItemID.")) or "|" not in lhs:
                        continue
                    kind = "block" if lhs.startswith("BlockID.") else "item"
                    parts = lhs.split(".", 1)[1].split("|")
                    if len(parts) < 3:
                        continue
                    try:
                        req, res = int(parts[2]), int(rhs.strip())
                    except ValueError:
                        continue
                    cls_dot, mod_cls = parts[0], parts[1]
                    self.exact[(kind, cls_dot, mod_cls, req)] = res
                    self.by_mod_req[(kind, mod_cls, req)].add((cls_dot, res))
                    self.by_cls_req[(kind, cls_dot, req)].add((mod_cls, res))
            elif base == "idresolver.txt" and "file" in entry:
                for line in Path(entry["file"]).read_text(errors="replace").splitlines():
                    m = IDR_LINE.search(line)
                    if m:
                        self.log_ids[(m.group(2).lower(), m.group(3), m.group(4))].add(int(m.group(1)))
                    elif "hook is disabled" in line.lower():
                        msg = line.split("INFO:", 1)[-1].strip()
                        if msg not in self.hook_warnings:
                            self.hook_warnings.append(msg)

    def remap(self, kind, cls_dot, mod_classes, requested):
        for mod_cls in mod_classes:
            hit = self.exact.get((kind, cls_dot, mod_cls, requested))
            if hit is not None:
                return hit, f"IDResolver ({mod_cls})"
        for mod_cls in mod_classes:
            hits = {res for _, res in self.by_mod_req.get((kind, mod_cls, requested), ())}
            if len(hits) == 1:
                return next(iter(hits)), f"IDResolver ({mod_cls})"
        if not mod_classes:
            hits = {res for _, res in self.by_cls_req.get((kind, cls_dot, requested), ())}
            if len(hits) == 1:
                return next(iter(hits)), "IDResolver"
        for mod_cls in mod_classes:
            hits = self.log_ids.get((kind, cls_dot, mod_cls), set())
            if len(hits) == 1:
                return next(iter(hits)), f"IDResolver.txt ({mod_cls})"
        return None, ""


class Resolver:
    """Resolves a claim value of one mod: literal, static field, MLProp/mod config, or id of a held object."""

    def __init__(self, pack, mod, units, shared_props=None, shared_constants=None):
        self.units = units
        self.constants = dict(shared_constants or {})
        self.constants.update({k: v for u in units for k, v in u["constants"].items()})
        self.holders = {k: v for u in units for k, v in u["holders"].items()}
        self.props = dict(shared_props or {})
        self.props.update({f'{p["class"]}.{p["field"]}': p for u in units for p in u["mlprops"]})
        self.embedded = {(c["site"], c["key"]): c for u in units for c in u["claims"] if c["source"].startswith("config:")}
        self.pack = pack
        self.mod = mod
        self._cfg_cache = {}
        self.claim_keys = (
            {c["value"]["field"].rpartition(".")[2] for u in units for c in u["claims"]
             if isinstance(c.get("value"), dict) and "field" in c["value"]}
            | {p["name"] for u in units for p in u["mlprops"]}
        )

    def _config_dict(self, name):
        if name not in self._cfg_cache:
            self._cfg_cache[name] = self.pack.config_text(name)
        return self._cfg_cache[name]

    def _int(self, raw):
        if raw is None:
            return None
        try:
            return int(str(raw).strip())
        except ValueError:
            return None

    def config_value(self, cls, name, mlprop=True):
        simple = cls.rsplit("/", 1)[-1] + ".cfg"
        for config in sorted(self.pack.config):
            if PurePosixPath(config).name == simple:
                val = self._int(self._config_dict(config).get(name))
                if val is not None:
                    return val, f"pack config {config}"
        if mlprop:
            embedded = self.embedded.get((simple, name))
            if embedded:
                return int(embedded["value"]["literal"]), f"archive config {simple}"
        stem = norm_mod_stem(cls)
        for config in sorted(self.pack.config):
            cstem = norm_mod_stem(config)
            if not cstem or cstem in ("idresolverknownids", "idresolvermodpriorities", "modloader"):
                continue
            props = self._config_dict(config)
            stem_hit = cstem == stem or cstem == f"{stem}mod" or (len(stem) >= 4 and cstem.startswith(stem))
            key_hit = len(self.claim_keys & props.keys()) >= 2
            if stem_hit or key_hit:
                val = self._int(props.get(name))
                if val is not None:
                    return val, f"pack config {config}"
                target = norm_prop_key(name)
                if len(target) >= 3:
                    hits = [(k, self._int(v)) for k, v in props.items()
                            if norm_prop_key(k) == target and self._int(v) is not None]
                    if len(hits) == 1:
                        return hits[0][1], f"pack config {config}"
        return None

    def resolve(self, value, depth=0):
        """(id or None, how it was found)."""
        offset = value.get("offset", 0)
        if "literal" in value:
            return int(value["literal"]) + offset, "literal"
        if "field" in value:
            prop = self.props.get(value["field"])
            if prop:
                found = self.config_value(prop["class"], prop["name"], mlprop=True)
                if found:
                    return found[0] + offset, found[1]
                if "default" in prop:
                    return prop["default"] + offset, f'MLProp {prop["name"]} default'
            owner, _, fname = value["field"].rpartition(".")
            if owner:
                found = self.config_value(owner, fname, mlprop=False)
                if found:
                    return found[0] + offset, found[1]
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


def mod_table(pack, mod, units, classmap=None, vanilla_taken=None, idr=None, shared_props=None, shared_constants=None):
    """Registrations of one mod: kind, key, effective id, site and how the id was found."""
    resolver = Resolver(pack, mod, units, shared_props, shared_constants)
    overrides = {o["class"] for u in units for o in u["overrides"]}
    mod_classes = [p[4:] for u in units for p in u["provides"] if p.startswith("mod:")]
    rows = []
    for unit in units:
        for claim in unit["claims"]:
            if claim["source"] != "bytecode":
                continue
            site_cls = claim["site"].split("#", 1)[0]
            if classmap is not None and site_cls in classmap.winners and classmap.winners[site_cls] != mod:
                continue
            value = {k: v for k, v in claim["value"].items() if k != "type"}
            number, how = resolver.resolve(value) if value else (None, "named")
            if number is not None and claim["kind"] == "item":
                number += 256
            ident = number if claim["kind"] != "tile" else claim["key"]
            if vanilla_taken and site_cls in overrides and (claim["kind"], ident) in vanilla_taken:
                continue
            if idr is not None and claim["kind"] in ("block", "item") and number is not None:
                cls_dot = claim["value"].get("type", claim["key"]).replace("/", ".")
                ordered_mods = ([site_cls] + [c for c in mod_classes if c != site_cls]
                                if site_cls.startswith("mod_") else mod_classes)
                mapped, mhow = idr.remap(claim["kind"], cls_dot, ordered_mods, number)
                if mapped is not None:
                    if mapped != number:
                        how = f"{how} -> {mhow} {mapped}"
                    else:
                        how = f"{how} ({mhow})"
                    number = mapped
            rows.append({"kind": claim["kind"], "key": claim["key"], "id": number, "how": how,
                         "type": claim["value"].get("type", claim["key"]), "site": claim["site"], "mod": mod,
                         "unit": unit["unit"]})
    return rows


def official_path(descriptor):
    """The local official JAR a descriptor names, or None when it is not installed."""
    props = ROOT / descriptor
    if not props.is_file():
        return None
    for line in props.read_text().splitlines():
        if line.startswith("local.path="):
            path = ROOT / line.split("=", 1)[1].strip()
            return path if path.is_file() else None
    return None


def vanilla_paths(target, vanilla=None):
    """Official (fact side, path) pairs available for TARGET, or the VANILLA stand-ins."""
    sides = VANILLA[target]
    if vanilla:
        pairs = [(sides["client"][1], Path(vanilla[0])), (sides["server"][1], Path(vanilla[1]))]
    else:
        pairs = [(fact_side, official_path(d)) for d, fact_side in (sides["server"], sides["client"])]
    seen = []
    for side, path in pairs:
        if path and path.is_file() and (side, path) not in seen and path not in {p for _, p in seen}:
            seen.append((side, path))
    return seen


def vanilla_facts(target, vanilla=None):
    """Cached PackFacts units for the official JARs of TARGET."""
    from pack_input import ModInput, Pack
    from pack_model import file_hash
    units = []
    for side, path in vanilla_paths(target, vanilla):
        pack = Pack("vanilla", [ModInput("minecraft", path, file_hash(path), side=side)], [], {})
        units.extend(pack_facts(pack).get("minecraft", []))
    return units


def vanilla_table(target, vanilla=None, side=None):
    """The official JAR's registrations (or VANILLA's stand-in), empty when the JAR is not installed."""
    from pack_input import ModInput, Pack
    from pack_model import file_hash
    if vanilla is not None:
        path = Path(vanilla[1])
        if not path.is_file():
            return []
        s = VANILLA[target]["server"][1]
        pack = Pack("vanilla", [ModInput("minecraft", path, file_hash(path), side=s)], [], {})
        return mod_table(Pack("vanilla", [], [], {}), "minecraft", pack_facts(pack)["minecraft"])
    sides = [side] if side in VANILLA[target] else ["server", "client"]
    rows, seen = [], set()
    for s in sides:
        descriptor, fact_side = VANILLA[target][s]
        path = official_path(descriptor)
        if not path:
            continue
        pack = Pack("vanilla", [ModInput("minecraft", path, file_hash(path), side=fact_side)], [], {})
        for row in mod_table(Pack("vanilla", [], [], {}), "minecraft", pack_facts(pack)["minecraft"]):
            key = (row["kind"], row["id"] if row["kind"] != "tile" else row["key"])
            if key not in seen:
                seen.add(key)
                rows.append(row)
    return rows


def pack_side(pack, facts):
    sides = {m.side or u["side"] for m in pack.mods if not m.loader for u in facts.get(m.id, [])
             if u["side"] in ("client", "server")}
    return next(iter(sides)) if len(sides) == 1 else None


def pack_tables(pack, facts, vanilla=None, classmap=None):
    """(mod rows by mod id, vanilla rows, era) for the pack."""
    target = era([u for units in facts.values() for u in units])
    side = pack_side(pack, facts)
    vanilla_rows = vanilla_table(target, vanilla, side)
    vanilla_taken = {(r["kind"], r["id"] if r["kind"] != "tile" else r["key"]) for r in vanilla_rows}
    classmap = classmap or resolve_classes(pack, facts)
    idr = IdResolverTable(pack)
    shared_props, shared_constants = {}, {}
    for mod in pack.mods:
        if mod.loader:
            continue
        for u in facts.get(mod.id, []):
            for k, v in u["constants"].items():
                owner = k.split(".", 1)[0]
                if classmap.winner_of(owner) in (None, mod.id):
                    shared_constants[k] = v
            for p in u["mlprops"]:
                if classmap.winner_of(p["class"]) in (None, mod.id):
                    shared_props[f"{p['class']}.{p['field']}"] = p
    tables = {
        m.id: mod_table(pack, m.id, facts.get(m.id, []), classmap, vanilla_taken, idr, shared_props, shared_constants)
        for m in pack.mods if not m.loader
    }
    return tables, vanilla_rows, target
