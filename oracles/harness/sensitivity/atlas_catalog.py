"""Full 15-domain Sensitivity Atlas catalog across Beta 1.7.3 and Minecraft 1.2.5."""
import hashlib
from pathlib import Path

CENSUS_FILES = (
    "entities/attributes.tsv",
    "entities/drops.tsv",
    "entities/combat.tsv",
    "entities/knockback.tsv",
    "entities/despawn.tsv",
    "entities/spawn_conditions.tsv",
    "entities/biome_spawns.tsv",
    "entities/manifest.tsv",
    "items/attributes.tsv",
    "items/tool_mining.tsv",
    "items/use_behavior.tsv",
    "items/crafting.tsv",
    "items/crafting_summary.tsv",
    "items/manifest.tsv",
)

# Closed-case overrides for legacy b1.7.3 mutants when running the full `atlas` campaign.
# Legacy `run.py all` keeps the original `domain_catalog.py` defaults unchanged.
ATLAS_LEGACY_CASE_OVERRIDES = {
    "scheduled-order": "repeater-piston-race",
    "client-pitch": "perc-mobs",
    "terrain-ore-size": "real-start-m111-o",
    "terrain-lake-material": "real-start-gen-1-o",
    "terrain-tree-height": "real-start-gen-1-o",
    "terrain-cave-seed": "real-start-gen-1-o",
    "terrain-surface": "real-start-gen-2-o",
    "terrain-decoration-rng": "real-start-m111-o",
}

# Each entry: mutant -> (game, domain, default_case, defect_class, next_observation)
ATLAS_EXTRA = {
    # Domain 1: b1.7.3 server-simulation (+ 6 legacy = 10)
    "srv-b173-swap-motion": ("b1.7.3", "lockstep", "players-actions", "swapped-field",
                             "Record entity motionX and motionZ bits per tick."),
    "srv-b173-drop-block-meta": ("b1.7.3", "lockstep", "mp-blocks-containers-world", "dropped-packet-field",
                                 "Hash outbound Packet53BlockChange payload bytes in pk."),
    "srv-b173-nbt-key-order": ("b1.7.3", "lockstep", "save-cycles", "nbt-key-order",
                               "Inspect saved chunk/level.dat raw NBT key order on disk (covered by saves)."),
    "srv-b173-furnace-tick": ("b1.7.3", "lockstep", "mp-blocks-containers-world", "off-by-one-tick",
                              "Observe furnace tile-entity burnTime ticks (opt-in observe-tiles)."),
    "srv-b173-mob-rot": ("b1.7.3", "lockstep", "host-parts-tail", "dropped-packet-field",
                         "Read the yaw byte of Packet24MobSpawn without the wire's normalization."),

    # Domain 2: 1.2.5 server-simulation (8)
    "srv125-extra-rng": ("1.2.5", "lockstep", "world-only", "rng-draw",
                         "Record world RNG state per tick."),
    "srv125-scheduled-delay": ("1.2.5", "lockstep", "players-actions", "off-by-one-tick",
                               "Record pending scheduled tick digest per tick."),
    "srv125-scheduled-order": ("1.2.5", "lockstep", "repeater-piston-race", "scheduled-order",
                               "Run a same-tick competing scheduled-update race script on 1.2.5."),
    "srv125-entity-id": ("1.2.5", "lockstep", "world-only", "swapped-field",
                         "Record nextEntityID and spawned entity IDs."),
    "srv125-light-order": ("1.2.5", "lockstep", "players-actions", "light-order",
                           "Observe mid-update Sky/Block lighting order on 1.2.5."),
    "srv125-swap-motion": ("1.2.5", "lockstep", "players-actions", "swapped-field",
                           "Record entity motionX/motionZ bits per tick."),
    "srv125-drop-block-meta": ("1.2.5", "lockstep", "players-actions", "dropped-packet-field",
                               "Hash outbound Packet53BlockChange payload bytes."),
    "srv125-nbt-key-order": ("1.2.5", "lockstep", "players-actions", "nbt-key-order",
                             "Record raw NBT tag write order on 1.2.5 saves."),

    # Domain 3: b1.7.3 lighting (+ light-order = 8)
    "light-delay-tick": ("b1.7.3", "lighting", "light-pair", "off-by-one-tick",
                         "Record midlight samples with tick number."),
    "light-swap-bounds": ("b1.7.3", "lighting", "light-pair", "swapped-field",
                          "Record intermediate light region bounds and samples."),
    "light-block-emit": ("b1.7.3", "lighting", "light-pair", "light-value",
                         "Record block light at source cell after glowstone placement."),
    "light-attenuation": ("b1.7.3", "lighting", "light-pair", "light-value",
                          "Record neighbor block light attenuation gradient."),
    "light-extra-rng": ("b1.7.3", "lighting", "light-pair", "rng-draw",
                        "Record world RNG state during lighting ticks."),
    "light-sky-shadow": ("b1.7.3", "lighting", "light-sky-decay", "light-sky-shadow",
                         "Add a lighting case placing an opaque roof under open sky."),
    "light-block-decay": ("b1.7.3", "lighting", "light-sky-decay", "light-decay",
                          "Add a lighting case that breaks an active glowstone source."),

    # Domain 4: b1.7.3 client-simulation (+ 6 legacy = 9)
    "cli-b173-extra-rng": ("b1.7.3", "clientstep", "basics", "rng-draw",
                           "Record client world RNG state per tick."),
    "cli-b173-swap-motion": ("b1.7.3", "clientstep", "basics", "swapped-field",
                             "Record client player motionX/motionZ bits."),
    "cli-b173-light-order": ("b1.7.3", "clientstep", "placing", "light-order",
                             "Observe client mid-update light drain order."),
    "cli-b173-last-played": ("b1.7.3", "clientstep", "fault-parts-data", "nbt-tag",
                             "Write a level's LastPlayed under a fixed clock and read it back."),
    "cli-b173-star-fma": ("b1.7.3", "clientstep", "fault-parts-data", "float-fma",
                          "None: every star corner is the same float (proof in sensitivity-sweep.md)."),

    # Domain 5: 1.2.5 client-simulation (9)
    "cli125-late-sound": ("1.2.5", "clientstep", "basics-125", "sound-delay",
                          "Record sound delivery tick per client tick."),
    "cli125-extra-rng": ("1.2.5", "clientstep", "basics-125", "rng-draw",
                         "Record 1.2.5 client world RNG state per tick."),
    "cli125-swing": ("1.2.5", "clientstep", "sound-wheel-125", "swapped-field",
                     "Record swingProgressInt and arm animation per tick."),
    "cli125-wheel": ("1.2.5", "clientstep", "sound-wheel-125", "swapped-field",
                     "Record hotbar currentItem slot per tick."),
    "cli125-jump": ("1.2.5", "clientstep", "basics-125", "swapped-field",
                    "Record player motionY immediately after jump."),
    "cli125-pitch": ("1.2.5", "clientstep", "sound-wheel-125", "sound-param",
                     "Record sound volume and pitch parameters (opt-in observe-sound-params)."),
    "cli125-swap-motion": ("1.2.5", "clientstep", "basics-125", "swapped-field",
                           "Record player motionX/motionZ bits."),
    "cli125-food-exhaust": ("1.2.5", "clientstep", "basics-125", "food-stat",
                            "Record FoodStats exhaustion level bits."),
    "cli125-light-order": ("1.2.5", "clientstep", "blocks-tesr-fx-125", "light-order",
                           "Observe mid-update Sky/Block light order on 1.2.5 client."),

    # Domain 6: b1.7.3 wire (+ 6 legacy = 10)
    "wire-b173-drop-block-type": ("b1.7.3", "wire", "single", "dropped-packet-field",
                                  "Record Packet53BlockChange block type in wire trace."),
    "wire-b173-swap-spawn-xy": ("b1.7.3", "wire", "single", "swapped-field",
                                "Record Packet6SpawnPosition x,y,z coordinates."),
    "wire-b173-extra-rng": ("b1.7.3", "wire", "single", "rng-draw",
                            "Record server RNG side effects on wire session."),
    "wire-b173-mob-rot": ("b1.7.3", "wire", "single", "dropped-packet-field",
                          "Unnormalized Packet24MobSpawn yaw (normalized by WireNormalizer N4)."),

    # Domain 7: 1.2.5 wire (9)
    "wire125-writer-order": ("1.2.5", "wire", "single", "packet-order",
                             "Record per-direction packet order on 1.2.5 wire."),
    "wire125-time": ("1.2.5", "wire", "single", "off-by-one-tick",
                     "Validate Packet4UpdateTime monotonicity and values."),
    "wire125-spawn-y": ("1.2.5", "wire", "single", "dropped-packet-field",
                        "Record Packet6SpawnPosition y coordinate."),
    "wire125-health": ("1.2.5", "wire", "single", "dropped-packet-field",
                       "Record Packet8UpdateHealth health value."),
    "wire125-prechunk-z": ("1.2.5", "wire", "single", "dropped-packet-field",
                           "Record Packet50PreChunk z coordinate."),
    "wire125-drop-block-type": ("1.2.5", "wire", "single", "dropped-packet-field",
                                "Record Packet53BlockChange block type on 1.2.5 wire."),
    "wire125-swap-spawn-xy": ("1.2.5", "wire", "single", "swapped-field",
                              "Record Packet6SpawnPosition x and y coordinates."),
    "wire125-extra-rng": ("1.2.5", "wire", "single", "rng-draw",
                          "Record server RNG side effects on 1.2.5 wire."),
    "wire125-player-ping": ("1.2.5", "wire", "single", "dropped-packet-field",
                            "Unnormalized Packet201PlayerInfo ping (normalized by WireNormalizer N7)."),

    # Domain 8: b1.7.3 saves (+ 6 legacy = 9)
    "save-b173-swap-spawn-xz": ("b1.7.3", "saves", "fresh-world", "swapped-field",
                                "Record level.dat SpawnX and SpawnZ tags."),
    "save-b173-extra-rng": ("b1.7.3", "saves", "scripted-world", "rng-draw",
                            "Record world RNG effects in saved world digest."),
    "save-b173-last-played": ("b1.7.3", "saves", "fresh-world", "nbt-tag",
                              "Data.LastPlayed is wall-clock normalized by WorldDigest by design."),

    # Domain 9: 1.2.5 saves (9)
    "save125-skip-chunk": ("1.2.5", "saves", "scripted-world", "dropped-write",
                           "Record saved Anvil chunk count and digests."),
    "save125-rounded-nbt": ("1.2.5", "saves", "roundtrip-reload", "nbt-tag",
                            "Record exact IEEE-754 float bits in Anvil NBT."),
    "save125-stack-count": ("1.2.5", "saves", "scripted-world", "nbt-tag",
                            "Record Count byte tag in saved item stacks."),
    "save125-time": ("1.2.5", "saves", "fresh-world", "off-by-one-tick",
                     "Record level.dat Time tag in 1.2.5 save digest."),
    "save125-key-order": ("1.2.5", "saves", "fresh-world", "nbt-key-order",
                          "Record raw on-disk NBT tag order alongside canonical NBT digest."),
    "save125-anvil-biome": ("1.2.5", "saves", "fresh-world", "nbt-tag",
                            "Record Anvil chunk Biomes byte array digest."),
    "save125-swap-spawn-xy": ("1.2.5", "saves", "fresh-world", "swapped-field",
                              "Record level.dat SpawnX and SpawnY tags."),
    "save125-extra-rng": ("1.2.5", "saves", "scripted-world", "rng-draw",
                          "Record RNG effects in 1.2.5 saved world."),
    "save125-last-played": ("1.2.5", "saves", "fresh-world", "nbt-tag",
                            "Data.LastPlayed is wall-clock normalized by WorldDigest by design."),

    # Domain 10: b1.7.3 worldgen (+ 6 legacy = 9)
    "terrain-b173-deco-order": ("b1.7.3", "terrain", "real-start-m111-o", "chunk-decoration-order",
                                "Observe all loaded chunks so first decoration swap is in-window."),
    "terrain-b173-light-order": ("b1.7.3", "terrain", "real-start-m111-o", "light-order",
                                 "Observe mid-update light drain order during worldgen."),
    "terrain-b173-swap-height": ("b1.7.3", "terrain", "real-start-m111-o", "swapped-field",
                                 "Record per-chunk skylight and blocklight arrays."),

    # Domain 11: 1.2.5 worldgen (9)
    "terrain125-ore-size": ("1.2.5", "terrain", "real-start-m111-o", "worldgen-feature",
                            "Observe all loaded chunks in 1.2.5 real-start trace."),
    "terrain125-lake-material": ("1.2.5", "terrain", "real-start-m111-o", "worldgen-feature",
                                 "Observe all loaded chunks for lake material blocks."),
    "terrain125-tree-height": ("1.2.5", "terrain", "real-start-m111-o", "worldgen-feature",
                               "Observe all loaded chunks for tree heights."),
    "terrain125-cave-seed": ("1.2.5", "terrain", "real-start-m111-o", "worldgen-feature",
                             "Observe all loaded chunks for cave carving."),
    "terrain125-surface": ("1.2.5", "terrain", "real-start-m111-o", "worldgen-feature",
                           "Observe all loaded chunks for biome topBlock surface."),
    "terrain125-decoration-rng": ("1.2.5", "terrain", "real-start-m111-o", "rng-draw",
                                  "Observe all loaded chunks for decoration RNG state."),
    "terrain125-deco-order": ("1.2.5", "terrain", "real-start-m111-o", "chunk-decoration-order",
                              "Observe ore decoration order in BiomeDecorator."),
    "terrain125-light-order": ("1.2.5", "terrain", "real-start-m111-o", "light-order",
                               "Observe mid-update Sky/Block light order during 1.2.5 worldgen."),
    "terrain125-worldgen-mobs": ("1.2.5", "terrain", "real-start-m111-o", "worldgen-entities",
                                 "Observe chunk entities spawned during worldgen (opt-in entity digest)."),

    # Domain 12: b1.7.3 render (9)
    "render-fov": ("b1.7.3", "render", "terrain-day-fancy", "render-camera",
                   "Record RGBA hash and luma grid of rendered scene."),
    "render-fog-color": ("b1.7.3", "render", "terrain-day-fancy", "swapped-field",
                         "Record channel means and RGBA hash for fog color."),
    "render-light-curve": ("b1.7.3", "render", "opt-cave-ao-on", "light-value",
                           "Record rendered brightness curve via RGBA hash."),
    "render-ao-shade": ("b1.7.3", "render", "opt-cave-ao-on", "render-shading",
                        "Record AO-shaded cave scene RGBA hash."),
    "render-sky-angle": ("b1.7.3", "render", "terrain-day-fancy", "off-by-one-tick",
                         "Record sky celestial angle in rendered scene."),
    "render-entity-limb": ("b1.7.3", "render", "anim-pig-walk", "render-animation",
                           "Record per-frame sequence hashes for entity animation."),
    "render-hud-color": ("b1.7.3", "render", "gui-inventory", "render-hud",
                         "Record GUI text pixels in RGBA hash."),
    "render-extra-rng": ("b1.7.3", "render", "terrain-night", "rng-draw",
                         "Record RNG-driven visual changes in rendered scene."),
    "render-options-fancy": ("b1.7.3", "render", "options", "swapped-field",
                             "Record persisted options.txt round-trip."),

    # Domain 13: b1.7.3 protocol (8)
    "proto-b173-drop-block-meta": ("b1.7.3", "protocol", "m115-lever-activation", "dropped-packet-field",
                                   "Assert Packet53BlockChange metadata in protocol smoke."),
    "proto-b173-swap-block-xz": ("b1.7.3", "protocol", "m115-lever-activation", "swapped-field",
                                 "Assert Packet53BlockChange x/z coordinates in protocol smoke."),
    "proto-b173-health-field": ("b1.7.3", "protocol", "m258-bread-eat", "dropped-packet-field",
                                "Assert Packet8UpdateHealth value in protocol smoke."),
    "proto-b173-chunk-nibble": ("b1.7.3", "protocol", "m112-fixed-seed-lighting", "dropped-packet-field",
                                "Assert inflated Packet51MapChunk nibble layout."),
    "proto-b173-slot-count": ("b1.7.3", "protocol", "m67-chest-retrieval", "dropped-packet-field",
                              "Assert Packet103SetSlot stack counts."),
    "proto-b173-tick-delay": ("b1.7.3", "protocol", "m116-redstone-wire-power", "off-by-one-tick",
                              "Assert redstone tick latency in protocol smoke."),
    "proto-b173-extra-rng": ("b1.7.3", "protocol", "m153-dispenser-eject", "rng-draw",
                             "Protocol smokes check black-box observable outcomes, not internal RNG state."),
    "proto-b173-light-order": ("b1.7.3", "protocol", "m112-fixed-seed-lighting", "light-order",
                               "Protocol m112 hashes settled chunk light histograms, not mid-drain order."),

    # Domain 14: 1.2.5 protocol (9)
    "proto125-ping-swap": ("1.2.5", "protocol", "p29-server-list-ping", "swapped-field",
                           "Assert online and max player counts in 0xFE ping response."),
    "proto125-login-mode": ("1.2.5", "protocol", "p29-login-handshake-sequence", "dropped-packet-field",
                            "Assert Packet1Login maxPlayers field."),
    "proto125-payload-len": ("1.2.5", "protocol", "p29-custom-payload-channels", "dropped-packet-field",
                             "Assert 0xFA CustomPayload framing and fence sync."),
    "proto125-mob-meta": ("1.2.5", "protocol", "p29-entity-mob-spawn-metadata", "dropped-packet-field",
                          "Assert Packet24MobSpawn type and metadata."),
    "proto125-slot-nbt": ("1.2.5", "protocol", "p29-window-chest-click-nbt", "nbt-tag",
                          "Assert GZIP-NBT digest inside Packet103SetSlot."),
    "proto125-furnace-bar": ("1.2.5", "protocol", "p29-window-furnace-progressbar", "off-by-one-tick",
                             "Assert Packet105UpdateProgressbar values."),
    "proto125-spawner-param": ("1.2.5", "protocol", "p29-tile-entity-mob-spawner", "dropped-packet-field",
                               "Assert Packet132TileEntityData customParam1."),
    "proto125-sign-line": ("1.2.5", "protocol", "p29-tile-entity-update-sign", "dropped-packet-field",
                           "Assert Packet130UpdateSign sign lines."),
    "proto125-extra-rng": ("1.2.5", "protocol", "p29-entity-mob-spawn-metadata", "rng-draw",
                           "Protocol 29 checks black-box wire behavior, not background world tick RNG."),

    # Domain 15: b1.7.3 census (9)
    "census-entity-health": ("b1.7.3", "census", "all", "swapped-field",
                             "Record entity max_health in entities/attributes.tsv."),
    "census-swap-dims": ("b1.7.3", "census", "all", "swapped-field",
                         "Record entity width and height in entities/attributes.tsv."),
    "census-drop-rng": ("b1.7.3", "census", "all", "rng-draw",
                        "Record 64-trial entity drop histograms in entities/drops.tsv."),
    "census-combat-dmg": ("b1.7.3", "census", "all", "swapped-field",
                          "Record hit damage series in entities/combat.tsv."),
    "census-knockback": ("b1.7.3", "census", "all", "swapped-field",
                         "Record IEEE-754 knockback motion bits in entities/knockback.tsv."),
    "census-tool-speed": ("b1.7.3", "census", "all", "swapped-field",
                          "Record tool str_vs_block in items/tool_mining.tsv."),
    "census-craft-count": ("b1.7.3", "census", "all", "swapped-field",
                           "Record live crafting output in items/crafting.tsv."),
    "census-burn-tick": ("b1.7.3", "census", "all", "off-by-one-tick",
                         "Record furnace fuel_burn_time in items/attributes.tsv."),
    "census-sound-pitch": ("b1.7.3", "census", "all", "sound-param",
                           "Entity/item census is server-side tabular attributes, not client audio."),
}


def terrain_manifest_for(directory, game):
    files = ("digests.sha256", "real-start-digests.sha256", "targeted-digests.sha256")
    if game == "b1.7.3":
        files = ("digests.sha256", "origin-halo-digests.sha256",
                 "real-start-digests.sha256", "targeted-digests.sha256")
    dim_map = {"0": "-o", "-1": "-n", "1": "-e"}
    entries = {}
    for filename in files:
        path = directory / filename
        if not path.is_file():
            continue
        for line in path.read_text().splitlines():
            if not line.strip() or line.startswith("#"):
                continue
            name, dim, sha = line.split()
            key = name + dim_map[dim]
            if key in entries or len(sha) != 64:
                raise ValueError(f"invalid terrain pin for {key}")
            entries[key] = (path, sha)
    return entries


def census_expected(root):
    sha = hashlib.sha256()
    base = root / "census/functional"
    for rel in CENSUS_FILES:
        sha.update(f"=== {rel} ===\n".encode("utf-8"))
        sha.update((base / rel).read_bytes())
    return base / "entities/manifest.tsv", sha.hexdigest()


def protocol_b173_expected(root, smoke_id):
    suite = root / "evidence/b1.7.3/vanilla/protocol/suite.tsv"
    for line in suite.read_text().splitlines():
        if not line or line.startswith("#") or line.startswith("smoke\t"):
            continue
        cols = line.split("\t", 3)
        if cols[0] == smoke_id:
            obs = f"{cols[0]}\tPASS\t{cols[2]}\t{cols[3]}\n".encode("utf-8")
            return suite, hashlib.sha256(obs).hexdigest(), cols[2], cols[3]
    raise ValueError(f"unknown b1.7.3 protocol smoke: {smoke_id}")


def protocol_125_expected(root, scenario_id):
    trace = root / "evidence/1.2.5/vanilla/protocol/traces" / f"{scenario_id}.txt"
    if not trace.is_file():
        raise ValueError(f"unknown 1.2.5 protocol scenario: {scenario_id}")
    return trace, hashlib.sha256(trace.read_bytes()).hexdigest()
