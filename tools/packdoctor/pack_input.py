"""Read a pack for the checkup: a manifest (the minimizer's format plus optional author, side and base) or a
directory of archives with an optional config/ tree. Problems a minimizer would reject become findings here."""

from dataclasses import dataclass, field
import json
from pathlib import Path
import re

from pack_model import file_hash, relative

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = re.compile(r".+\.(jar|zip|litemod)$", re.IGNORECASE)


@dataclass
class ModInput:
    id: str
    archive: Path
    sha256: str
    requires: list = field(default_factory=list)
    author: str = ""
    side: str = ""
    loader: bool = False
    install: str = ""


@dataclass
class Pack:
    name: str
    mods: list
    order: list
    config: dict
    base: str = ""
    problems: list = field(default_factory=list)
    agent: str = ""

    def mod(self, name):
        return next(m for m in self.mods if m.id == name)

    def config_text(self, name):
        entry = self.config[name]
        if "properties" in entry:
            return {k: v for k, v in entry["properties"].items()}
        return parse_properties(Path(entry["file"]).read_text(errors="replace"))


def parse_properties(text):
    values = {}
    for line in text.splitlines():
        line = line.strip()
        if not line or line[0] in "#!" or line.startswith("//") or line.endswith("{") or line == "}" or (
                line.startswith("[") and line.endswith("]")):
            continue
        if "=" not in line and ":" not in line:
            continue
        key, _, value = line.partition("=") if "=" in line else line.partition(":")
        key, value = key.strip(), value.strip()
        if len(key) > 2 and key[1] == ":" and key[0] in "IBSDibsd":
            values[key[2:].strip()] = value
        values[key] = value
    return values


def mod_id(stem):
    """A lockstep descriptor id: lowercase letters, digits, '.', '+' and '-'."""
    return re.sub(r"[^a-z0-9.+-]+", "-", stem.lower()).strip("-.") or "mod"


def from_archive(path):
    """One mod archive is a pack of one mod: the Doctor's scope follows its target."""
    return Pack(mod_id(path.stem), [ModInput(mod_id(path.stem), path, file_hash(path))], [mod_id(path.stem)], {})


def load_pack(path, base=""):
    """The pack a Doctor target names: a manifest, a folder of archives (or an instance), or one mod archive."""
    path = Path(path).resolve(strict=True)
    if path.is_dir():
        pack = from_directory(path)
    else:
        pack = from_archive(path) if ARCHIVE.fullmatch(path.name) else from_manifest(path)
    pack.base = base or pack.base
    if pack.base:
        add_loaders(pack)
    return pack


def infer_install(archive, explicit=""):
    if explicit:
        if explicit not in ("jarmod", "mods"):
            raise ValueError(f"unknown install kind {explicit!r} for {archive.name}")
        return explicit
    if "jarmods" in archive.parts:
        return "jarmod"
    if archive.parent.name.lower() == "mods" and archive.parent.parent.name.lower() != "local":
        return "mods"
    return ""


def detect_agent(mods, base_dir, explicit=""):
    if explicit:
        if explicit not in ("jarmod-agent", "none"):
            raise ValueError(f"unknown agent {explicit!r}")
        return explicit
    roots = {base_dir}
    for mod in mods:
        if re.search(r"jarmod[-_]?agent", mod.archive.name, re.I):
            return "jarmod-agent"
        if mod.archive.parent.name.lower() in ("mods", "jarmods"):
            roots.add(mod.archive.parent.parent)
            roots.add(mod.archive.parent.parent.parent)
    for folder in roots:
        if not folder.is_dir():
            continue
        for sub in (folder, folder / "agent", folder / ".minecraft", folder / ".minecraft/agent"):
            if sub.is_dir() and any(re.search(r"jarmod[-_]?agent.*\.jar$", p.name, re.I)
                                    for p in sub.iterdir() if p.is_file()):
                return "jarmod-agent"
        cfg = folder / "instance.cfg"
        if cfg.is_file() and re.search(r"jarmod[-_]?agent", cfg.read_text(errors="replace"), re.I):
            return "jarmod-agent"
    return ""


def from_manifest(path):
    body = json.loads(path.read_text())
    if not isinstance(body, dict) or not isinstance(body.get("mods"), list):
        raise ValueError(f"{path}: expected a JSON object with a mods array")
    mods, problems = [], []
    for spec in body["mods"]:
        if "descriptor" in spec:  # a mod pinned by an artifacts/mods descriptor, as the probe fixtures are
            spec = dict(spec, archive=str(descriptor_archive(spec.pop("descriptor"))))
        archive = (path.parent / spec["archive"]).resolve(strict=True)
        digest = file_hash(archive)
        if spec.get("sha256", digest) != digest:
            problems.append(("digest", spec["id"], f"archive digest differs from the manifest: {archive.name}"))
        install = infer_install(archive, spec.get("install", ""))
        mods.append(ModInput(spec["id"], archive, digest, sorted(set(spec.get("requires", []))),
                             spec.get("author", ""), spec.get("side", ""), install=install))
    for spec in body.get("loaders", []):
        archive = (path.parent / spec["archive"]).resolve(strict=True)
        install = "jarmod" if "jarmods" in archive.parts else "loader"
        mods.insert(0, ModInput(spec["id"], archive, file_hash(archive), loader=True, install=install))
    if len({m.id for m in mods}) != len(mods):
        raise ValueError(f"{path}: duplicate mod id")
    config = {}
    for name, value in body.get("config", {}).items():
        relative(name)
        if "file" in value:
            source = (path.parent / value["file"]).resolve(strict=True)
            config[name] = {"file": str(source), "sha256": file_hash(source)}
        else:
            config[name] = {"properties": dict(value["properties"])}
    order = [m.id for m in mods if m.loader] + body.get("order", [m.id for m in mods if not m.loader])
    if sorted(order) != sorted(m.id for m in mods):
        problems.append(("order", "", "order must list each mod exactly once; the mods array order is used"))
        order = [m.id for m in mods]
    agent = detect_agent(mods, path.parent, body.get("agent", ""))
    return Pack(body.get("name", path.stem), mods, order, config, body.get("base", ""), problems, agent=agent)


def from_directory(path):
    if (path / "mmc-pack.json").is_file() and ((path / "jarmods").is_dir() or (path / ".minecraft").is_dir()):
        return from_multimc(path)
    folder = path / "mods" if (path / "mods").is_dir() else path
    install = "mods" if folder != path else ""
    mods = []
    for archive in sorted(p for p in folder.iterdir() if p.is_file() and ARCHIVE.fullmatch(p.name)):
        name = mod_id(archive.stem)
        while any(m.id == name for m in mods):
            name += "_"
        mods.append(ModInput(name, archive, file_hash(archive), install=install))
    config = {}
    if (path / "config").is_dir():
        for source in sorted(p for p in (path / "config").rglob("*") if p.is_file()):
            config[source.relative_to(path / "config").as_posix()] = {"file": str(source), "sha256": file_hash(source)}
    return Pack(path.name, mods, [m.id for m in mods], config, agent=detect_agent(mods, path))


def is_config_txt(path):
    if path.name == "IDResolver.txt":
        return True
    if path.suffix.lower() != ".txt" or path.name in ("ModLoader.txt", "options.txt") or path.stat().st_size > 262144:
        return False
    return any(re.match(r"^[A-Za-z0-9_.-]+\s*=\s*-?\d+$", line.strip())
               for line in path.read_text(errors="replace").splitlines()[:60])


def from_multimc(inst):
    mc = inst / ".minecraft" if (inst / ".minecraft").is_dir() else inst
    names = {}
    if (inst / "patches").is_dir():
        for patch in sorted((inst / "patches").glob("*.json")):
            body = json.loads(patch.read_text(errors="replace"))
            for jm in body.get("jarMods", []):
                names[jm["MMC-filename"]] = jm.get("MMC-displayname") or body.get("name", jm["MMC-filename"])
    mods, seen = [], set()

    def add(label, archive, install):
        ident = mod_id(label)
        while ident in seen:
            ident += "_"
        seen.add(ident)
        mods.append(ModInput(ident, archive, file_hash(archive), side="client", install=install))

    comps = json.loads((inst / "mmc-pack.json").read_text(errors="replace")).get("components", [])
    for comp in comps:
        uid = comp.get("uid", "")
        if uid.startswith("org.multimc.jarmod.") and not comp.get("disabled"):
            fn = uid.removeprefix("org.multimc.jarmod.") + ".jar"
            jar_path = inst / "jarmods" / fn
            if jar_path.is_file():
                add(names.get(fn, fn), jar_path, "jarmod")
    order = []
    ml_log = mc / "ModLoader.txt"
    if ml_log.is_file():
        for line in ml_log.read_text(errors="replace").splitlines():
            if line.startswith("Resort File: "):
                name = line[len("Resort File: "):].strip()
                if name not in order:
                    order.append(name)
    if (mc / "mods").is_dir():
        files = [p for p in sorted((mc / "mods").iterdir()) if p.is_file() and ARCHIVE.fullmatch(p.name)]
        files.sort(key=lambda p: (order.index(p.name) if p.name in order else 10**6, p.name))
        for p in files:
            add(p.stem, p, "mods")
    config = {}
    for sub in ("config", "buildcraft/config"):
        if (mc / sub).is_dir():
            for source in sorted(p for p in (mc / sub).rglob("*") if p.is_file()):
                rel = source.relative_to(mc).as_posix()
                if "/Mod Menu/" in rel or rel.startswith("config/Mod Menu/"):
                    continue
                config[rel] = {"file": str(source), "sha256": file_hash(source)}
    for p in sorted(mc.iterdir()):
        if p.is_file() and (p.suffix.lower() in (".cfg", ".properties", ".props") or is_config_txt(p)):
            config[p.name] = {"file": str(p), "sha256": file_hash(p)}
    return Pack(inst.name, mods, [m.id for m in mods], config, agent=detect_agent(mods, inst))


def descriptor_archive(name):
    """The local archive an artifacts/mods/NAME.properties descriptor pins by its expected SHA-256."""
    props = parse_properties((ROOT / "artifacts/mods" / f"{name}.properties").read_text())
    folder = ROOT / "local/mods" / props["expected.sha256"]
    files = sorted(folder.iterdir()) if folder.is_dir() else []
    if len(files) != 1 or file_hash(files[0]) != props["expected.sha256"]:
        raise ValueError(f"{name} is not under {folder}; fetch {props.get('source.url', 'it')}")
    return files[0]


def pin_lines(base, game=None, domain="server-simulation"):
    games = (game,) if game else ("b1.7.3", "1.2.5")
    for candidate in games:
        pin = ROOT / "evidence" / candidate / base / domain / "PIN"
        if pin.is_file():
            return pin.read_text().splitlines()
    return (ROOT / "evidence" / games[0] / base / domain / "PIN").read_text().splitlines()


def add_loaders(pack):
    """The base variant's loader archives join the pack as providers, never as checked mods."""
    for line in pin_lines(pack.base):
        match = re.fullmatch(r"loader\.\d+=([^@]+)@([0-9a-f]{64})", line)
        if not match:
            continue
        folder = ROOT / "local/mods" / match[2]
        files = sorted(folder.iterdir()) if folder.is_dir() else []
        if len(files) != 1:
            pack.problems.append(("loader", match[1], f"loader archive {match[2][:12]} is not under local/mods"))
            continue
        pack.mods.insert(0, ModInput(match[1], files[0], match[2], loader=True))
        pack.order.insert(0, match[1])


def minimizer_manifest(pack, path):
    """PACK as the minimizer's manifest: mods without loaders, their prerequisites and the pack's config."""
    mods = [{"id": m.id, "archive": str(m.archive), "sha256": m.sha256, "requires": m.requires}
            for m in pack.mods if not m.loader]
    path.write_text(json.dumps({"mods": mods, "config": pack.config, "order": [m["id"] for m in mods]}, indent=2))
    return path
