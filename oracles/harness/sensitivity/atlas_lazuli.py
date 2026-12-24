"""Optimizer-model defects (the "lz" family) and the full frozen case lists the second Atlas sweeps.

Each lz defect models a change a bytecode translator or optimizer such as Lazuli could make without
touching game logic. agent/AtlasCatalogC.java holds the mapped sites; this module names the domains,
the default case, the defect class and the next observation for each mutant.
"""
from pathlib import Path

import atlas_catalog

# prefix -> (game, run.py domain, default case, families); must match AtlasCatalogC.DOMAINS.
DOMAINS = {
    "srv-b173": ("b1.7.3", "lockstep", "players-actions",
                 "hash-iter tracker-iter resize tick-tie entity-order fma fma-push fma-ray widen overflow clinit gc-ref string-hash"
                 " exc-text"),
    "srv125": ("1.2.5", "lockstep", "players-actions",
               "hash-iter tracker-iter resize identity-hash tick-tie entity-order fma fma-push fma-ray widen overflow clinit"
               " gc-ref string-hash exc-text"),
    "light": ("b1.7.3", "lighting", "light-reload-cascade",
              "hash-iter tick-tie entity-order fma widen overflow clinit gc-ref string-hash"),
    "cli-b173": ("b1.7.3", "clientstep", "basics",
                 "hash-iter resize identity-hash tick-tie entity-order fma fma-push fma-ray widen overflow clinit gc-ref"
                 " string-hash exc-text"),
    "cli125": ("1.2.5", "clientstep", "basics-125",
               "hash-iter resize identity-hash tick-tie entity-order fma fma-push fma-ray widen overflow clinit gc-ref"
                 " string-hash exc-text"),
    "seams-b173": ("b1.7.3", "seams", "awt-text-seams",
                   "hash-iter identity-hash entity-order fma widen overflow clinit crash-text"),
    "seams125": ("1.2.5", "seams", "awt-text-seams-125",
                 "hash-iter identity-hash entity-order fma widen overflow clinit crash-text"),
    "wire-b173": ("b1.7.3", "wire", "single",
                  "tracker-iter resize tick-tie entity-order fma widen overflow clinit gc-ref exc-text"),
    "wire125": ("1.2.5", "wire", "single",
                "tracker-iter resize identity-hash tick-tie entity-order fma widen overflow clinit gc-ref exc-text"),
    "save-b173": ("b1.7.3", "saves", "scripted-world",
                  "hash-iter resize tick-tie entity-order fma widen overflow clinit gc-ref string-hash"),
    "save125": ("1.2.5", "saves", "scripted-world",
                "hash-iter resize identity-hash tick-tie entity-order fma widen overflow clinit gc-ref string-hash"),
    "terrain-b173": ("b1.7.3", "terrain", "real-start-m111-o", "fma widen overflow clinit"),
    "terrain125": ("1.2.5", "terrain", "real-start-m111-o", "hash-iter fma widen overflow clinit"),
    "render": ("b1.7.3", "render", "terrain-day-fancy", "hash-iter identity-hash entity-order fma widen overflow clinit"),
    "proto-b173": ("b1.7.3", "protocol", "m115-lever-activation",
                   "tracker-iter resize tick-tie entity-order fma overflow clinit gc-ref exc-text"),
    "proto125": ("1.2.5", "protocol", "p29-entity-mob-spawn-metadata",
                 "tracker-iter resize identity-hash tick-tie entity-order fma overflow clinit gc-ref string-hash exc-text"),
    "census": ("b1.7.3", "census", "all", "fma widen clinit string-hash"),
}

FAMILIES = {
    "hash-iter": ("hash-iteration-order", "Record the order a HashSet or HashMap hands out its elements where it drives play."),
    "tracker-iter": ("hash-iteration-order", "Record the per-tick order of entity tracker updates on the wire."),
    "resize": ("collection-resize", "Record the chunk order mob spawning walks in each spawn pass."),
    "identity-hash": ("identity-hash", "Record identity-hash-ordered output before normalization."),
    "tick-tie": ("scheduled-tick-tie", "Record execution order of scheduled ticks due in the same tick."),
    "entity-order": ("entity-list-order", "Record loaded entity list order per tick."),
    "fma": ("float-fma", "Record exact IEEE-754 bits of the fused value (position or noise)."),
    "fma-push": ("float-fma", "Record exact IEEE-754 bits of the speed an explosion gives an entity."),
    "fma-ray": ("float-fma", "Record exact IEEE-754 bits of ray hits and of what they move."),
    "widen": ("float-strictfp", "Record exact float bits of movement or colour inputs."),
    "overflow": ("integer-overflow", "Record the wrapped counter (block-tick LCG, chunk seed) per tick."),
    "clinit": ("class-init-order", "Read a table that a static initializer fills, after a reordered init."),
    "gc-ref": ("gc-reference-timing", "Record region file reopen events; contents are re-read from disk."),
    "string-hash": ("string-hashcode", "Record raw NBT tag order on disk."),
    "exc-text": ("exception-text", "Record the kick reason produced from a network exception."),
    "crash-text": ("exception-text", "Record crash report text rendered from an exception."),
}

# Defects whose site is reached first by another case than the domain default.
DEFAULTS = {"render-lz-fma": "terrain-night", "render-lz-overflow": "anim-rain-snow-edge",
            "save-b173-lz-clinit": "roundtrip-reload", "save125-lz-identity-hash": "roundtrip-reload",
            "save-b173-lz-gc-ref": "region-cache-eviction",
            "cli-b173-lz-exc-text": "mp-fault-drops", "cli125-lz-exc-text": "mp-fault-drops-125"}

LAZULI = {}
for _prefix, (_game, _domain, _case, _families) in DOMAINS.items():
    for _family in _families.split():
        _klass, _observation = FAMILIES[_family]
        _name = f"{_prefix}-lz-{_family}"
        LAZULI[_name] = (_game, _domain, DEFAULTS.get(_name, _case), _klass, _observation)

# Classic client defects reused on the seam cases (AtlasCatalogC.ALIASES): seam name -> (default case, class).
SEAM_CLASSICS = {
    "seams-b173-late-sound": ("sound-above-and-below", "sound-delay"),
    "seams-b173-pitch": ("sound-above-and-below", "sound-param"),
    "seams-b173-extra-rng": ("sound-above-and-below", "rng-draw"),
    "seams-b173-swap-motion": ("sound-above-and-below", "swapped-field"),
    "seams125-late-sound": ("sound-seams-125", "sound-delay"),
    "seams125-pitch": ("sound-seams-125", "sound-param"),
    "seams125-extra-rng": ("sound-seams-125", "rng-draw"),
    "seams125-swap-motion": ("sound-seams-125", "swapped-field"),
}
for _name, (_case, _klass) in SEAM_CLASSICS.items():
    LAZULI[_name] = ("1.2.5" if _name.startswith("seams125") else "b1.7.3", "seams", _case, _klass,
                     "Record sound event names, ticks and pitch at the seam.")

# Mutants whose survival is a documented normalization of the observation itself; sweeping more
# cases of the same domain cannot reveal them, so the campaign stops after three activated cases.
NORMALIZED = ("save-b173-last-played", "save125-last-played", "wire-b173-mob-rot", "wire125-player-ping")

RELEVANCE = (
    (("nbt", "string-hash", "gc-ref", "clinit", "skip-chunk", "rounded", "key-order", "stack-count", "wool"),
     ("save", "reload", "nbt", "chunk", "fault", "roundtrip", "cycles", "cascade", "world")),
    (("tick-tie", "scheduled", "tick-delay", "delay"), ("redstone", "piston", "repeater", "physics", "tick", "button")),
    (("entity", "motion", "fma", "widen", "spawn-math", "knock", "limb", "jump"),
     ("mob", "entit", "vehicle", "minecart", "arrow", "pvp", "wolves", "wolf", "boat", "combat", "walk", "anim")),
    (("resize",), ("mob", "difficulty", "generated", "spawn", "rare", "garden")),
    (("furnace", "burn"), ("container", "furnace")),
    (("exc-text", "crash-text"), ("fault", "kick", "rejection", "error", "crash", "awt", "bounds")),
    (("light",), ("light", "night", "cave", "torch")),
    (("sound", "pitch"), ("sound", "perc", "feel", "music")),
    (("overflow", "hash-iter", "rng"), ("garden", "mushroom", "generated", "world", "weather", "rare")),
)


def cases(root, game, domain):
    """Every frozen case of one domain, as run.py names them."""
    root = Path(root)
    if domain in ("lockstep", "lighting"):
        if domain == "lighting":
            folder = root / "evidence/b1.7.3/vanilla/lighting"
        else:
            folder = root / ("evidence/1.2.5/vanilla/server-simulation" if game == "1.2.5"
                             else "evidence/b1.7.3/vanilla/server-simulation")
        return sorted(p.stem for p in folder.glob("*.sha256"))
    if domain == "clientstep":
        folder = root / ("evidence/1.2.5/vanilla/client-simulation" if game == "1.2.5"
                         else "evidence/b1.7.3/vanilla/client-simulation")
        return sorted(p.stem for part in (folder, folder / "connect") for p in part.glob("*.sha256"))
    if domain == "seams":
        return sorted(p.stem for p in (root / "evidence" / game / "vanilla/client-seams").glob("*.sha256"))
    if domain == "wire":
        return ["single", "multi", "rare", "rare-multi"] + (["crowd"] if game == "b1.7.3" else [])
    if domain == "saves":
        folder = root / ("evidence/1.2.5/vanilla/saves" if game == "1.2.5" else "evidence/b1.7.3/vanilla/saves")
        return sorted(p.stem for p in folder.glob("*.digest"))
    if domain == "terrain":
        folder = root / ("evidence/1.2.5/vanilla/worldgen" if game == "1.2.5" else "evidence/b1.7.3/vanilla/worldgen")
        return sorted(atlas_catalog.terrain_manifest_for(folder, game))
    if domain == "render":
        folder = root / "evidence/b1.7.3/vanilla/rendering"
        return sorted(p.stem for p in folder.glob("*.evidence")) + ["options"]
    if domain == "protocol" and game == "1.2.5":
        return sorted(p.stem for p in (root / "evidence/1.2.5/vanilla/protocol/traces").glob("*.txt"))
    if domain == "protocol":
        rows = (root / "evidence/b1.7.3/vanilla/protocol/suite.tsv").read_text().splitlines()
        # ExternalConformance replays the data-driven smokes (the receipt's replayed rows) one at a time.
        return [r.split("\t", 1)[0] for r in rows if r and not r.startswith(("#", "smoke\t"))
                and r.split("\t")[1] == "DataDrivenCycle"]
    if domain == "census":
        return ["all"]
    raise ValueError(f"unknown domain {game}/{domain}")


def ordered(mutant, default, names, limit=None):
    """The default case, then cases whose names match the mutant's subsystem, then the rest."""
    names = [n for n in names if n != default]
    keys = [words for marks, words in RELEVANCE if any(mark in mutant for mark in marks)]
    hits = [n for n in names if any(word in n for words in keys for word in words)]
    rest = [n for n in names if n not in hits]
    out = [default, *hits, *rest]
    return out if limit is None else out[:limit]
