"""A self-contained SVG flame graph from folded stacks (`owner:Class.method;... count`), coloured by owner: the
game, the JDK, the harness, a loader, or a mod (one hue per mod)."""

from hashlib import sha256
from html import escape

WIDTH, ROW, MIN_PX = 1180, 17, 0.6
FIXED = {"minecraft": "#8fb996", "jdk": "#c8c8c8", "harness": "#b8b0d8"}


def tree(folded):
    root = {"name": "all", "value": 0, "children": {}}
    for line in folded.splitlines():
        stack, _, count = line.rpartition(" ")
        if not stack:
            continue
        value = int(count)
        root["value"] += value
        node = root
        for frame in stack.split(";"):
            node = node["children"].setdefault(frame, {"name": frame, "value": 0, "children": {}})
            node["value"] += value
    return root


def colour(frame):
    owner = frame.split(":", 1)[0]
    if owner in FIXED:
        return FIXED[owner]
    if owner.startswith("loader:"):
        return "#d9c27a"
    hue = int(sha256(owner.encode()).hexdigest()[:4], 16) % 40  # warm hues: mods stand out
    return f"hsl({hue}, 78%, 62%)"


def svg(folded, title):
    root = tree(folded)
    rows, depth = [], 0

    def walk(node, x, level):
        nonlocal depth
        width = WIDTH * node["value"] / root["value"]
        if width < MIN_PX:
            return
        depth = max(depth, level)
        rows.append((node, x, level, width))
        offset = x
        for child in sorted(node["children"].values(), key=lambda c: c["name"]):
            walk(child, offset, level + 1)
            offset += WIDTH * child["value"] / root["value"]

    if root["value"]:
        walk(root, 10, 0)
    height = (depth + 1) * ROW + 40
    out = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{WIDTH + 20}" height="{height}" '
           f'viewBox="0 0 {WIDTH + 20} {height}" font-family="monospace" font-size="11">',
           f'<text x="10" y="16" font-size="13">{escape(title)} ({root["value"]} samples)</text>']
    for node, x, level, width in rows:
        y = height - (level + 1) * ROW - 4
        name = node["name"]
        share = node["value"] / root["value"]
        label = name if len(name) * 6.6 < width - 4 else name[:max(0, int((width - 4) / 6.6) - 1)] + "…"
        fill = "#e0e0e0" if node is root else colour(name)
        out.append(f'<g><title>{escape(name)} {node["value"]} ({share:.1%})</title>'
                   f'<rect x="{x:.1f}" y="{y}" width="{width:.1f}" height="{ROW - 1}" fill="{fill}" rx="2"/>'
                   + (f'<text x="{x + 3:.1f}" y="{y + 12}">{escape(label)}</text>' if width > 20 else "")
                   + "</g>")
    out.append("</svg>")
    return "\n".join(out) + "\n"
