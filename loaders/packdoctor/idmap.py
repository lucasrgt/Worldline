"""The OLD-to-NEW id map heal reads (pack-doctor-idmap 1): from static tables, or from the registry lines of an
official boot of each pack, paired by class."""

FORMAT = "pack-doctor-idmap"


def empty(old_name, new_name, source):
    return {"format": FORMAT, "version": 1, "from": old_name, "to": new_name, "source": source,
            "blocks": {}, "items": {}, "blockMeta": {}, "itemMeta": {}, "entities": {}, "tiles": {}, "unmapped": []}


def merge_meta(mapping, extra):
    """Merge standalone blockMeta/itemMeta rules (or shorthand blocks/items 'id:meta' rules) into MAPPING."""
    b_dst = mapping.setdefault("blockMeta", {})
    i_dst = mapping.setdefault("itemMeta", {})
    for src_key, dst in (("blockMeta", b_dst), ("itemMeta", i_dst), ("blocks", b_dst), ("items", i_dst)):
        for raw_k, raw_v in extra.get(src_key, {}).items():
            key = str(raw_k)
            if ":" not in key:
                continue
            dst[key] = raw_v if isinstance(raw_v, str) else str(int(raw_v))
    for item in extra.get("unmapped", []):
        if item not in mapping["unmapped"]:
            mapping["unmapped"].append(item)
    return mapping


def gone(row, mod):
    return {"kind": row["kind"], "id": row["id"], "key": row["key"], "mod": mod}


def from_static(old_name, new_name, moved, vanished):
    """Moved numeric block and item ids; registrations OLD has and NEW lacks, which heal reports, never guesses."""
    mapping = empty(old_name, new_name, "static")
    for before, after in moved:
        if before["kind"] in ("block", "item") and None not in (before["id"], after["id"]):
            mapping[before["kind"] + "s"][str(before["id"])] = after["id"]
        elif before["kind"] in ("entity", "tile") and before["key"] != after["key"] and "?" not in (before["key"],
                                                                                                    after["key"]):
            mapping["entities" if before["kind"] == "entity" else "tiles"][before["key"]] = after["key"]
    mapping["unmapped"] = [gone(r, r["mod"]) for r in vanished if r["kind"] in ("block", "item", "entity", "tile")]
    return mapping


def from_runtime(old_name, new_name, old_rows, new_rows):
    """Registrations paired by kind and class: numeric ids for blocks and items, names for tiles and entities."""
    mapping = empty(old_name, new_name, "runtime")
    plural = {"block": "blocks", "item": "items", "entity": "entities", "tile": "tiles"}
    new = {(r["kind"], r["class"]): r for r in new_rows}
    for row in old_rows:
        if row["ns"] == "minecraft" or row["kind"] not in plural:
            continue
        twin = new.get((row["kind"], row["class"]))
        if twin is None:
            mapping["unmapped"].append(gone(row, row["ns"]))
        elif row["kind"] in ("block", "item") and twin["id"] != row["id"]:
            mapping[plural[row["kind"]]][str(row["id"])] = twin["id"]
        elif row["kind"] in ("entity", "tile") and twin["key"] != row["key"]:
            mapping[plural[row["kind"]]][row["key"]] = twin["key"]
    return mapping
