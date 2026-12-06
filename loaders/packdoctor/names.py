"""Readable names for official Beta 1.7.3 frames in flame graphs and type tables: Calamus intermediary joined with
Feather (CC0) from the pinned descriptors in games/b1.7.3/mappings, read from local/mappings. Without them the labels
stay obfuscated."""

import re
from zipfile import ZipFile

from facts import ROOT

DESCRIPTORS = ("calamus-intermediary-gen2", "feather-gen2-build.2")
SIDES = {"client": 1, "server": 2}


def local_jar(descriptor):
    props = dict(line.split("=", 1) for line in (ROOT / "games/b1.7.3/mappings" / f"{descriptor}.properties")
                 .read_text().splitlines() if "=" in line and not line.startswith("#"))
    path = ROOT / "local/mappings" / props["output"]
    return path if path.is_file() else None


def tiny(path):
    """(classes {name: [columns]}, methods {class: [[desc, names...]]}) of a tiny v2 file inside PATH."""
    classes, methods, current = {}, {}, None
    with ZipFile(path) as jar:
        text = jar.read("mappings/mappings.tiny").decode()
    for line in text.splitlines():
        parts = line.split("\t")
        if parts[0] == "c":
            current = parts[1]
            classes[current] = parts[1:]
        elif len(parts) > 3 and parts[0] == "" and parts[1] == "m":
            methods.setdefault(current, []).append(parts[2:])
    return classes, methods


def table(side):
    """{'cls.method:desc' (official): 'Class.method' (Feather)} and {'cls': 'Class'}; empty when not installed."""
    jars = [local_jar(d) for d in DESCRIPTORS]
    if not all(jars):
        return {}, {}
    column = SIDES[side]
    inter_classes, inter_methods = tiny(jars[0])
    named_classes, named_methods = tiny(jars[1])
    official = {i: cols[column] for i, cols in inter_classes.items() if len(cols) > column and cols[column]}

    def obf(desc):
        return re.sub(r"L([^;]+);", lambda m: "L" + official.get(m[1], m[1]) + ";", desc)

    frames, classes = {}, {}
    for inter, obf_name in official.items():
        simple = named_classes.get(inter, [inter, inter])[-1].rsplit("/", 1)[-1]
        classes[obf_name.replace("/", ".")] = simple
        named = {m[1]: m[-1] for m in named_methods.get(inter, [])}
        for desc, *names in inter_methods.get(inter, []):
            if len(names) > column and names[column]:
                key = f"{obf_name.replace('/', '.')}.{names[column]}:{obf(desc)}"
                frames[key] = f"{simple}.{named.get(names[0], names[0])}"
    return frames, classes
