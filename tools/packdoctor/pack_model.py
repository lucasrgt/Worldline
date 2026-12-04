"""Resolve a proposed subset of old-to-new changes, rejecting broken dependencies and cyclic load orders."""

from dataclasses import dataclass
from graphlib import TopologicalSorter, CycleError
import re
from itertools import combinations
import json
from pathlib import Path, PurePosixPath


class InvalidPack(ValueError):
    """A trial cannot run with this configuration."""


def file_hash(path):
    with path.open("rb") as src:
        from hashlib import file_digest

        return file_digest(src, "sha256").hexdigest()


def relative(name):
    parts = PurePosixPath(name)
    if (
        not name
        or "\\" in name
        or parts.is_absolute()
        or ".." in parts.parts
        or str(parts) != name
    ):
        raise InvalidPack(f"expected relative path: {name!r}")
    return name


def load_manifest(path):
    path = Path(path).resolve()
    try:
        body = json.loads(path.read_text())
        if not isinstance(body, dict) or not isinstance(body.get("mods"), list):
            raise InvalidPack("expected a JSON object with a mods array")
        return parse_manifest(path, body)
    except (OSError, ValueError, KeyError, TypeError, AttributeError) as error:
        raise InvalidPack(f"Cannot read pack manifest {path}: {error}") from error


def parse_manifest(path, body):
    mods = {}
    for spec in body["mods"]:
        if not isinstance(spec, dict) or not {"id", "archive"} <= spec.keys():
            raise InvalidPack("each mod needs an id and archive path")
        spec = dict(spec)
        name = spec.pop("id")
        if (
            not isinstance(name, str)
            or not re.fullmatch(r"[A-Za-z0-9_.+-]+", name)
            or name in mods
        ):
            raise InvalidPack("duplicate or empty mod id")
        jar = (path.parent / spec.pop("archive")).resolve(strict=True)
        digest = file_hash(jar)
        if spec.pop("sha256", digest) != digest:
            raise InvalidPack(f"archive digest mismatch: {name}")
        requires = spec.pop("requires", [])
        if not isinstance(requires, list) or not all(isinstance(dep, str) for dep in requires):
            raise InvalidPack(f"requires for {name} must be an array of mod IDs")
        requires = sorted(set(requires))
        spec.pop("author", None)  # Pack Doctor report members; the minimizer ignores them
        spec.pop("side", None)
        spec.pop("install", None)
        if spec:
            raise InvalidPack(f"unknown mod fields: {sorted(spec)}")
        mods[name] = {"archive": str(jar), "sha256": digest, "requires": requires}
    files = {}
    for name, value in body.get("config", {}).items():
        relative(name)
        if set(value) == {"properties"}:
            props = value["properties"]
            if not isinstance(props, dict) or not all(
                isinstance(k, str) and isinstance(v, str) for k, v in props.items()
            ):
                raise InvalidPack(f"invalid properties: {name}")
            files[name] = {"properties": props}
        elif set(value) == {"file"}:
            file = (path.parent / value["file"]).resolve(strict=True)
            files[name] = {"file": str(file), "sha256": file_hash(file)}
        else:
            raise InvalidPack(f"invalid config descriptor: {name}")
    order = body.get("order", list(mods))
    if len(order) != len(mods) or set(order) != set(mods):
        raise InvalidPack("order must list each mod exactly once")
    check_dependencies(mods)
    rank = {name: i for i, name in enumerate(order)}
    if any(
        rank[dep] >= rank[name]
        for name, spec in mods.items()
        for dep in spec["requires"]
    ):
        raise InvalidPack("load order violates a declared prerequisite")
    return {"mods": mods, "config": files, "order": order}


def check_dependencies(mods):
    graph = {name: set(spec["requires"]) for name, spec in mods.items()}
    missing = set().union(*graph.values()) - mods.keys() if graph else set()
    if missing:
        raise InvalidPack("missing dependencies: " + ", ".join(sorted(missing)))


def equivalent(x, y):
    def identity(v):
        if isinstance(v, dict):
            return {k: w for k, w in v.items() if k not in ("archive", "file")}
        return v

    return identity(x) == identity(y)


@dataclass(frozen=True, order=True)
class Change:
    kind: str
    name: str
    key: str = ""


class Model:
    def __init__(self, old, new):
        self.old, self.new = old, new
        self.changes = []
        for name in sorted(old["mods"].keys() | new["mods"].keys()):
            if not equivalent(old["mods"].get(name), new["mods"].get(name)):
                self.changes.append(Change("mod", name))
        for name in sorted(old["config"].keys() | new["config"].keys()):
            left, right = [v["config"].get(name) for v in (old, new)]
            if left and right and "properties" in left and "properties" in right:
                a, b = left["properties"], right["properties"]
                self.changes.extend(
                    Change("property", name, k)
                    for k in sorted(a.keys() | b.keys())
                    if a.get(k) != b.get(k)
                )
            elif not equivalent(left, right):
                self.changes.append(Change("config", name))
        self.ranks = [{k: i for i, k in enumerate(p["order"])} for p in (old, new)]
        before, after = self.ranks
        for a, b in combinations(old["order"], 2):
            if a in after and b in after and after[a] > after[b]:
                self.changes.append(Change("order", a, b))

    def resolve(self, indices):
        mods = self.old["mods"].copy()
        config = {k: dict(v) for k, v in self.old["config"].items()}
        reverse = set()
        for index in sorted(indices):
            delta = self.changes[index]
            k, field = delta.name, delta.key
            if delta.kind == "order":
                reverse.add((k, field))
            elif delta.kind == "property":
                props = dict(config[k]["properties"])
                desired = self.new["config"][k]["properties"]
                if field in desired:
                    props[field] = desired[field]
                else:
                    props.pop(field)
                config[k] = {"properties": props}
            else:
                target = mods if delta.kind == "mod" else config
                new = self.new["mods" if delta.kind == "mod" else "config"]
                if k in new:
                    target[k] = new[k]
                else:
                    target.pop(k, None)
        check_dependencies(mods)
        old, new = self.ranks
        graph = {k: set(spec["requires"]) for k, spec in mods.items()}
        for a, b in combinations(mods, 2):
            if a in old and b in old:
                earlier, later = (a, b) if old[a] < old[b] else (b, a)
                if (earlier, later) in reverse:
                    earlier, later = later, earlier
            elif a in new and b in new:
                earlier, later = (a, b) if new[a] < new[b] else (b, a)
            else:
                # One removed mod and one new mod never coexisted; stable lexical order
                # only breaks ties after the other, observed, pair relations have been met.
                continue
            graph[later].add(earlier)
        try:
            sort = TopologicalSorter(graph)
            sort.prepare()
            order = []
            while sort.is_active():
                ready = sorted(sort.get_ready())
                order.extend(ready)
                sort.done(*ready)
        except CycleError as err:
            raise InvalidPack("contradictory load order") from err
        return {"mods": mods, "config": config, "order": order}
