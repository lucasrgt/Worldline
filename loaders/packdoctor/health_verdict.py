"""Render health verdicts from parsed `renderhealth-out 1` records: clean (no GL error, balanced stacks), leaking
(a stack's depth grows frame to frame: growth rate and first frame), erroring (GL error codes per phase and hook
site) and throwing (an exception left a frame; exceptions caught inside one are listed, not judged), with their
top frames, and a culprit table that names the phase, the hook site and the mod behind each finding."""

from collections import defaultdict
from pathlib import Path
import re
import zipfile

from render_health import GL_ERRORS

ORDER = ("leaking", "erroring", "throwing")


def list_names(root):
    """{archive path: name} from a `jarmods.list` in or above ROOT: each archive line named by the comment
    before it."""
    names = {}
    for listing in (root / "jarmods.list", root.parent / "jarmods.list"):
        if listing.is_file():
            comment = ""
            for line in listing.read_text(errors="replace").splitlines():
                if line.startswith("#"):
                    comment = line[1:].strip()
                elif line.strip():
                    names[(listing.parent / line.strip()).resolve()] = comment or Path(line.strip()).stem
    return names


def owners_from_folder(folder):
    """{class name: mod} for every archive (by its `jarmods.list` name, else its file stem) and class directory
    (by top folder) under FOLDER."""
    table = {}
    root = Path(folder)
    names = list_names(root)
    for archive in sorted(root.rglob("*")):
        if archive.suffix.lower() in (".jar", ".zip") and archive.is_file():
            try:
                with zipfile.ZipFile(archive) as jar:
                    entries = jar.namelist()
            except zipfile.BadZipFile:
                continue
            for name in entries:
                if name.endswith(".class") and not name.startswith("META-INF/"):
                    table.setdefault(name[:-6].replace("/", "."), names.get(archive.resolve(), archive.stem))
        elif archive.suffix == ".class":
            relative = archive.relative_to(root)
            table.setdefault(".".join(relative.parts[1:])[:-6], relative.parts[0])
    return table


def label_class(label):
    """The class a site label points at: the Mixin, the mod method's class, or a hook call's target."""
    kind, _, rest = label.split(" (")[0].partition(" ")
    if kind == "mixin":
        return rest.split(" ")[0]
    if kind == "method":
        return rest.rpartition(".")[0]
    if kind == "call":
        return rest.split(" -> ")[-1].rpartition(".")[0]
    return ""


def frame_class(frame):
    return frame.split("(")[0].rpartition(".")[0]


def owner(cls, table):
    cls = cls.replace("/", ".")
    if cls in table:
        return table[cls]
    if cls.startswith(("java.", "jdk.", "sun.")):
        return "jdk"
    return ""


def leaks(parsed):
    """Per stack whose depth ends above where the first frame started: growth, rate, first frame, peak."""
    out, frames = [], parsed["frames"]
    for i, stack in enumerate(parsed["stacks"]):
        if not frames:
            break
        base = frames[0][1][i]
        net = frames[-1][2][i] - base
        if net <= 0:
            continue
        first = next(f for f, _, end, _, _ in frames if end[i] > base)
        peak = max(end[i] for _, _, end, _, _ in frames)
        peak_frame = next(f for f, _, end, _, _ in frames if end[i] == peak)
        out.append({"stack": stack, "firstFrame": first, "from": base, "to": peak, "growth": net,
                    "ratePerFrame": (peak - base) / max(1, peak_frame - first + 1), "peakFrame": peak_frame})
    return out


def readable(label, classes):
    """LABEL with the Feather name of each official class it names, e.g. `method v.b(Lls;F)V
    (UndeadMobRenderer)`."""
    named = [classes[c] for c in dict.fromkeys(re.findall(r"(?<![\w/$])([a-z]{1,3})(?=\.)", label)) if c in classes]
    return f"{label} ({', '.join(named)})" if named else label


def judge(parsed, table=None, classes=None):
    """The `health` object of one run for the report; CLASSES ({official: Feather}) adds readable names."""
    table, classes = table or {}, classes or {}
    sites = {k: readable(v, classes) for k, v in parsed["sites"].items()}
    site = lambda ident: sites.get(int(ident), f"site {ident}")
    phase_rows = defaultdict(lambda: {"errors": defaultdict(int), "uneven": 0})
    culprits, errors, throws, uneven = [], [], [], []
    for row in parsed["counts"]:
        key, count, first = row["key"], row["count"], row["first"]
        if key[0] == "e":
            phase, where, code = key[1], key[2], int(key[3])
            name = GL_ERRORS.get(code, f"0x{code:x}")
            phase_rows[phase]["errors"][name] += count
            label = site(where) if where != "-" else f"phase {phase}"
            errors.append({"phase": phase, "where": label, "code": code, "name": name, "count": count,
                           "firstFrame": first})
            culprits.append({"kind": "error", "where": label, "owner": owner(label_class(label), table),
                             "detail": f"{name} in {phase}", "count": count, "firstFrame": first})
        elif key[0] in ("p", "s"):
            label = site(key[1]) if key[0] == "s" else ("between frames" if key[1] == "outside"
                                                         else f"phase {key[1]}")
            if key[0] == "p":
                phase_rows[key[1]]["uneven"] += count
            delta = int(key[3])
            uneven.append({"where": label, "stack": key[2], "delta": delta, "count": count, "firstFrame": first})
            if delta > 0:
                culprits.append({"kind": "leak", "where": label, "owner": owner(label_class(label), table),
                                 "detail": f"{key[2]} {delta:+d} per call", "count": count, "firstFrame": first})
        elif key[0] == "x":
            # the innermost frame of a known mod, else the innermost outside the JDK: an NPE inside ItemStack
            # that a mod's call caused is that mod's
            outside = [f for f in row["trace"] if owner(frame_class(f), table) != "jdk"]
            top = next((f for f in outside if owner(frame_class(f), table)), outside[0] if outside else key[3])
            throws.append({"where": key[1], "type": key[2], "message": row["message"], "count": count,
                           "firstFrame": first, "trace": row["trace"], "owner": owner(frame_class(top), table)})
            culprits.append({"kind": "caught" if key[1] == "caught" else "throw", "where": top,
                             "owner": owner(frame_class(top), table),
                             "detail": f"{key[2]}: {row['message']} ({key[1]})", "count": count,
                             "firstFrame": first})
    first_site = None
    if parsed["firstSite"]:
        fs = parsed["firstSite"]
        label = site(fs["site"])
        first_site = {"where": label, "owner": owner(label_class(label), table), "frame": fs["frame"],
                      "stack": fs["stack"], "delta": fs["delta"]}
    grown = leaks(parsed)
    if grown and not any(c["kind"] == "leak" for c in culprits):
        odd = [f for f, start, end, _, n in parsed["frames"] if start != end and n == 0]
        if odd:
            culprits.append({"kind": "leak", "where": "frame root, outside every phase", "owner": "",
                             "detail": "the frame ends deeper than it started", "count": len(odd),
                             "firstFrame": odd[0]})
    rank = {"leak": 0, "error": 1, "throw": 2, "caught": 3}
    culprits.sort(key=lambda c: (rank[c["kind"]], c["firstFrame"], -c["count"]))
    if first_site:
        culprits.insert(0, {"kind": "leak", "where": first_site["where"], "owner": first_site["owner"],
                            "detail": f"first hook to exit at another depth: {first_site['stack']} "
                                      f"{first_site['delta']:+d}", "count": 1, "firstFrame": first_site["frame"],
                            "first": True})
    # an exception a mod caught inside the frame is listed, but only one that left the frame is a verdict
    found = [v for v, hit in zip(ORDER, (grown, errors, [t for t in throws if t["where"] != "caught"])) if hit]
    names = list(parsed["phases"]) + ["outside"]
    matched = parsed["matched"]
    return {"verdicts": found or ["clean"], "frames": len(parsed["frames"]), "gl": parsed["gl"],
            "unmatched": [p for p in parsed["phases"][1:] if matched and not matched.get(p)],
            "leaks": grown, "errors": errors, "throws": throws, "uneven": uneven, "firstSite": first_site,
            "phases": [{"phase": p, "errors": dict(phase_rows[p]["errors"]), "uneven": phase_rows[p]["uneven"]}
                       for p in names if p in phase_rows],
            "culprits": culprits[:60]}


def lines(health):
    """CLI lines for one judged run."""
    out = [f"render health: {', '.join(health['verdicts'])} over {health['frames']} frames"]
    if health.get("unmatched"):
        out.append(f"note: no method matched the rules of {', '.join(health['unmatched'])}")
    for leak in health["leaks"]:
        out.append(f"leaking: {leak['stack']} stack {leak['from']} -> {leak['to']} from frame "
                   f"{leak['firstFrame']}, {leak['ratePerFrame']:.2f} per frame")
    for error in sorted(health["errors"], key=lambda e: -e["count"])[:5]:
        out.append(f"erroring: {error['name']} x{error['count']} in {error['where']} from frame "
                   f"{error['firstFrame']}")
    for thrown in health["throws"][:5]:
        kind = "caught" if thrown["where"] == "caught" else "throwing"
        out.append(f"{kind}: {thrown['type']} x{thrown['count']} ({thrown['where']}) at "
                   f"{thrown['trace'][0] if thrown['trace'] else '-'}")
    for culprit in health["culprits"][:3]:
        who = f" [{culprit['owner']}]" if culprit["owner"] else ""
        out.append(f"culprit: {culprit['kind']} {culprit['where']}{who}: {culprit['detail']}")
    return out


def for_author(health, keep):
    """The health section for an author whose mods are KEEP: culprits, exceptions and hook sites of other mods
    (or of no known mod) go; the aggregate counts per phase and per stack stay."""
    def scoped(run):
        mine = lambda who: who in keep
        first = run["firstSite"] if run["firstSite"] and mine(run["firstSite"]["owner"]) else None
        return dict(run, culprits=[c for c in run["culprits"] if mine(c["owner"])], firstSite=first,
                    throws=[t for t in run["throws"] if t["trace"] and mine(t.get("owner", ""))],
                    errors=[dict(e, where="-") for e in run["errors"]], uneven=[])
    return dict(health, runs=[scoped(r) for r in health["runs"]])
