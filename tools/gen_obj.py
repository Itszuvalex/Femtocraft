#!/usr/bin/env python3
"""
Converts v3's OBJ models (art/obj_models) into models NeoForge's OBJ loader (`neoforge:obj`) can use, and copies their
textures into the block atlas. Run from the repo root after changing the table below, and commit the outputs:

    python3 tools/gen_obj.py

The output OBJs are normalized, so model JSONs and renderers need no scaling or offset:
- Positions are in blocks, with the origin at the lowest corner of the block the model belongs to (for a multiblock,
  its anchor block). v3's models were centred on x/z = 0 (and some on y = 0), and the crystal cluster was drawn at 1/100
  scale; those transforms are applied here.
- Every face has a material from models/block/obj/femtocraft.mtl (the loader draws nothing for faces without one).
  `base` uses the model's `#texture` slot; `color` is v3's colour layer (`#color`, tint index 0, fullbright), added as
  a copy of the base faces pushed out along their normals so the two do not z-fight; `tinted` is `#texture` with tint
  index 0, fullbright; `glass` is `#glass` with tint index 0, fullbright (v3's glass: the colour texture at alpha 30,
  saved as art/obj_models/growth_chamber/growth chamber_glass.png).
- `o`/`g` nesting is flattened to top-level groups, named as in v3, for the model JSONs' `visibility` maps.
- Textures in FILLED had holes under their colour layer and labels beside the parts the model uses. The world showed
  through the slit between the layers, and the labels through rounding at the edges; both are filled from the nearest texel.
- Groups in BOXES are replaced by plain boxes, drawn from the same textures (DECISIONS D34).
- UVs keep v3's orientation; model JSONs set `flip_v` (v3's renderer drew `1 - v`).
"""
import os
import shutil

import gen_assets

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
ART = os.path.join(ROOT, "art", "obj_models")
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "femtocraft")
OBJ_OUT = os.path.join(ASSETS, "models", "block", "obj")
TEX_OUT = os.path.join(ASSETS, "textures", "block", "obj")

# Pushes the colour layer off the base faces, in blocks.
COLOR_OFFSET = 0.004


# The corners of a box's faces seen from outside, from the top left, anticlockwise: which end (0 from, 1 to) each axis has.
SIDES = {
    "north": ((1, 1, 0), (1, 0, 0), (0, 0, 0), (0, 1, 0)), "south": ((0, 1, 1), (0, 0, 1), (1, 0, 1), (1, 1, 1)),
    "west": ((0, 1, 0), (0, 0, 0), (0, 0, 1), (0, 1, 1)), "east": ((1, 1, 1), (1, 0, 1), (1, 0, 0), (1, 1, 0)),
    "up": ((0, 1, 0), (0, 1, 1), (1, 1, 1), (1, 1, 0)), "down": ((0, 0, 1), (0, 0, 0), (1, 0, 0), (1, 0, 1)),
}
WALLS = ("north", "south", "west", "east")


def quads(lo, hi, side, tile, material="base", density=1, start=(0, 0)):
    """
    One side of the box from [lo] to [hi] (pixels), covered with [tile] (u, v, width, height in the texture's units, [density]
    of them a pixel), which repeats and begins [start] units in. Returns (material, corners in pixels, their UVs) per quad.
    """
    tl, bl, br, _ = (tuple((lo, hi)[end][i] for i, end in enumerate(ends)) for ends in SIDES[side])
    wide, tall = (sum(abs(a - b) for a, b in zip(bl, x)) for x in (br, tl))

    def cuts(length, size, begin):
        """(from, to) along the side, and where in the tile that begins."""
        at, begin = 0, begin % size
        while at < length:
            step = min((size - begin) / density, length - at)
            yield at, at + step, begin
            at, begin = at + step, 0

    out = []
    for x0, x1, u in cuts(wide, tile[2], start[0]):
        for y0, y1, w in cuts(tall, tile[3], start[1]):
            corners, uvs = [], []
            for x, y in ((x0, y0), (x0, y1), (x1, y1), (x1, y0)):
                corners.append(tuple(tl[i] + (br[i] - bl[i]) * x / wide + (bl[i] - tl[i]) * y / tall for i in range(3)))
                uvs.append((tile[0] + u + (x - x0) * density, tile[1] + w + (y - y0) * density))
            out.append((material, corners, uvs))
    return out


def hive_core():
    """
    The blocky core of a nanite hive, in place of v3's ball: eight cells around a light that shows in the seams between
    them. Each face of a cell is one of the holes in the ball's texture.
    """
    out = []
    for x in (3, 9):
        for y in (3, 9):
            for z in (3, 9):
                out += [q for side in SIDES for q in quads((x, y, z), (x + 4, y + 4, z + 4), side, (37, 5, 4, 4))]
    # One texel of light over each whole face.
    return out + [q for side in SIDES for q in quads((4, 4, 4), (12, 12, 12), side, (44.4, 44.4, .2, .2), "color", .025)]


# The chamber's texture, in its units (two texels each, 128 a side). ROOF, SOIL and PLATE are made by [square_chamber].
ROOF, SOIL, PLATE = (0, 48, 32, 32), (32, 48, 32, 32), (0, 80, 32, 16)
VENT, BAND, EDGE, RIM = (72, 112, 16, 16), (8, 38, 16, 4), (8, 34, 16, 2), (8, 30, 16, 2)
GLASS, POST = (96, 0, 28, 52), (4, 80, 3, 16)


def chamber():
    """The germination chamber, squared off from v3's six sides: each of its groups as quads, in v3's textures."""
    base, middle, glass, top = [], [], [], []

    def walls(lo, hi, tile, *args, **kw):
        return [q for side in WALLS for q in quads(lo, hi, side, tile, *args, **kw)]

    # The base: the vents in the middle of each side, plates beside them and below.
    base += quads((0, 0, 0), (32, 16, 32), "down", PLATE)
    for a, b, tile in ((0, 8, PLATE), (8, 24, VENT), (24, 32, PLATE)):
        base += quads((a, 0, 0), (b, 16, 32), "south", tile) + quads((32 - b, 0, 0), (32 - a, 16, 32), "north", tile)
        base += quads((0, 0, a), (32, 16, b), "west", tile) + quads((0, 0, 32 - b), (32, 16, 32 - a), "east", tile)
    # The bed: a band around it, a rim on top, and the soil a pixel below the rim.
    middle += walls((0, 16, 0), (32, 20, 32), BAND)
    middle += quads((0, 16, 0), (32, 20, 2), "up", RIM) + quads((0, 16, 30), (32, 20, 32), "up", RIM)
    middle += quads((0, 16, 2), (2, 20, 30), "up", PLATE) + quads((30, 16, 2), (32, 20, 30), "up", PLATE)
    middle += quads((2, 16, 2), (30, 19, 30), "up", SOIL)
    # Posts at the corners, and the glass between them, set in two pixels: two panels a side.
    for x in (0, 29):
        for z in (0, 29):
            middle += walls((x, 20, z), (x + 3, 46, z + 3), POST)
    glass += walls((2, 20, 2), (30, 46, 30), GLASS, "glass", 2)
    top += walls((0, 46, 0), (32, 48, 32), EDGE)
    top += quads((0, 46, 0), (32, 48, 32), "up", ROOF) + quads((0, 46, 0), (32, 48, 32), "down", ROOF)
    groups = {"Base": base, "Middle": middle, "Glass": glass, "Top": top}
    # The sprinklers: three bars under the roof, side by side, which the renderer slides over the soil.
    sides = {"north": (42, 30, 16, 6), "south": (42, 30, 16, 6), "west": (42, 38, 2, 6), "east": (42, 38, 2, 6), "down": (42, 46, 16, 2)}
    for i, x in enumerate((3, 12, 21)):
        groups[f"Sprinkler{i + 1}"] = [q for side, tile in sides.items() for q in quads((x, 43, 15.5), (x + 8, 46, 16.5), side, tile, density=2)]
    return groups


# The mount's texture: the grips' dark metal, its light line, and the crystal (every face its own piece).
METAL, LINE, GEM = (32, 60, 5, 4), (0, 46, 15, 1), (34, 35, 20, 12)


def crystal_mount():
    """The crystal mount's grips and crystal as boxes, in v3's textures. Its plates were boxes already."""

    def turned(box):
        """[box] on each of the four sides."""
        x0, y0, z0, x1, y1, z1 = box
        return [(x0, y0, z0, x1, y1, z1), (16 - z1, y0, x0, 16 - z0, y1, x1), (16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0), (z0, y0, 16 - x1, z1, y1, 16 - x0)]

    # A stepped claw on each side, with a light end and a tooth towards the crystal.
    dark, light = [(6, 2, 1, 10, 4, 4), (6, 4, 1, 10, 7, 3), (7, 5, 3, 9, 7, 5)], [(6, 7, 1, 10, 8, 3)]

    def grip(flip):
        out = []
        for boxes, tile in ((dark, METAL), (light, LINE)):
            for x0, y0, z0, x1, y1, z1 in (b for box in boxes for b in turned(box)):
                lo, hi = ((x0, 16 - y1, z0), (x1, 16 - y0, z1)) if flip else ((x0, y0, z0), (x1, y1, z1))
                out += [q for side in SIDES for q in quads(lo, hi, side, tile)]
        return out

    crystal = []
    for lo, hi in (((6, 5, 6), (10, 11, 10)), ((7, 4, 7), (9, 5, 9)), ((7, 11, 7), (9, 12, 9))):
        for i, side in enumerate(SIDES):
            crystal += quads(lo, hi, side, GEM, start=(3 * i, i))
    return {"Crystal": crystal, "BottomGripBase": grip(False), "TopGripBase": grip(True)}


def square_rings(rings, texel):
    """Square rings of light: a group of boxes per (half the width, thickness, bottom) in [rings], each a pixel tall, all in one [texel]."""
    out = []
    for half, thick, y in rings:
        a, b = 8 - half, 8 + half
        bars = ((a, a, b, a + thick), (a, b - thick, b, b), (a, a + thick, a + thick, b - thick), (b - thick, a + thick, b, b - thick))
        out.append([q for x0, z0, x1, z1 in bars for side in SIDES
                    for q in quads((x0, y, z0), (x1, y + 1, z1), side, (*texel, .2, .2), "color", .01)])
    return out


def power_sink():
    """The sink's sphere and rings as square rings that shrink on the way down: the renderer draws the top one over and over, sinking."""
    return dict(zip(("OuterTorus", "InnerTorus", "Sphere"), square_rings(((6, 1.5, 12), (4.5, 1.1, 8), (3, .75, 4)), (3.4, 3.4))))


def power_pedestal():
    """The pedestal's rods as square rings around its waist, which the renderer draws climbing it."""
    return {**dict(zip(("Box002", "Box003", "Box004"), square_rings(((3, 1, 5), (3, 1, 7.5), (3, 1, 10)), (12.4, 61.4)))), "Box005": []}


def crystal_cluster():
    """
    The crystal cluster's ten crystals: a tall one and shoots around its foot, four of them leaning out at 45 degrees. Each is
    a square shaft with a narrower tip, in v3's texture.
    """
    def crystal(i, x, y, z, width, tall, tip, lean=None):
        """Standing on (x, y, z), its middle; [lean] is the axis (0 x, 2 z) and the way (1, -1) it leans."""
        half, top = width / 2, width / 4
        boxes = [((x - half, y, z - half), (x + half, y + tall, z + half))]
        if tip:
            boxes.append(((x - top, y + tall, z - top), (x + top, y + tall + tip, z + top)))
        out = [q for lo, hi in boxes for j, side in enumerate(SIDES)
               for q in quads(lo, hi, side, (0, 0, 64, 64), start=(7 * i + 11 * j, 13 * i + 5 * j))]
        if not lean:
            return out
        axis, way = lean
        foot, r = (x, y, z), .5 ** .5

        def leaning(at):
            across, up = at[axis] - foot[axis], at[1] - y
            at = list(at)
            at[axis], at[1] = foot[axis] + r * (across + way * up), y + r * (up - way * across)
            return tuple(at)

        return [(material, [leaning(at) for at in corners], uvs) for material, corners, uvs in out]

    crystals = [(8, 0, 8, 4, 12, 2), (6.5, 0, 6, 2, 7, 1), (10, 0, 10.5, 2, 6, 1), (5, 0, 11, 1, 4, 0), (11, 0, 5, 1, 3, 0), (11.5, 0, 11.5, 1, 2, 0),
                (10, .5, 8, 2, 6, 1, (0, 1)), (6, .5, 9, 2, 5, 1, (0, -1)), (8, .5, 10, 2, 5, 1, (2, 1)), (9, .5, 6, 2, 5, 1, (2, -1))]
    return {f"Gengon{i + 1:03d}": crystal(i, *row) for i, row in enumerate(crystals)}


# model -> group -> the quads that replace it (see [quads]); units a side of the model's texture.
BOXES = {"nanite_hive": {"Sphere001": hive_core()}, "swarm_cluster": {"Sphere001": hive_core()}, "germination_chamber": chamber(),
         "crystal_mount": crystal_mount(), "power_sink": power_sink(), "power_pedestal": power_pedestal(),
         "crystal_cluster": crystal_cluster()}
CENTRE = {"nanite_hive": (.5, 0, .5), "swarm_cluster": (.5, 0, .5), "germination_chamber": (1, 0, 1), "crystal_mount": (.5, 0, .5),
          "power_sink": (.5, 0, .5), "power_pedestal": (.5, 0, .5), "crystal_cluster": (.5, 0, .5)}
UNITS = {"nanite_hive": 64, "swarm_cluster": 64, "germination_chamber": 128, "crystal_mount": 64, "power_sink": 64, "power_pedestal": 64, "crystal_cluster": 64}

# Base textures whose holes and unused texels are filled: texture name -> the model whose UVs say what is used.
FILLED = {"nanite_hive": "nanite_hive", "germination_chamber": "germination_chamber",
          "power_pedestal": "power_pedestal", "power_sink": "power_sink"}

# The colour v3 marked UV edges with, still in the textures of the models it did not finish: never a base texture's own.
GUIDE = (0, 255, 0, 255)

# Textures drawn only as light, so in grey: the unfinished sink's white, with its guide lines as a darker shade.
GREY = {"power_sink_color"}

MTL = """# Generated by tools/gen_obj.py. Materials shared by Femtocraft's OBJ models; textures come from each model JSON.
newmtl base
Ka 0 0 0
Kd 1 1 1
map_Kd #texture

newmtl color
Ka 1 1 1
Kd 1 1 1
neoforge_TintIndex 0
map_Kd #color

newmtl tinted
Ka 1 1 1
Kd 1 1 1
neoforge_TintIndex 0
map_Kd #texture

newmtl glass
Ka 1 1 1
Kd 1 1 1
neoforge_TintIndex 0
map_Kd #glass
"""

# out name: (source obj, offset (x, y, z) added after scaling, scale, material per group, groups with a colour layer)
# Material per group: a function from group name to a material of femtocraft.mtl.
MODELS = {
    "crystal_mount": ("crystal_mount/crystal_mount.obj", (0.5, 0, 0.5), 1.0, lambda g: "tinted" if g == "Crystal" else "base", set()),
    "wire_thin": ("wire/wire_thin.obj", (0.5, 0.5, 0.5), 1.0, lambda g: "base", "all"),
    "frame": ("frame/frame.obj", (0.5, 0, 0.5), 1.0, lambda g: "base", set()),
    # Anchored at the lowest corner of the 2x3x2 chamber; v3 centred it on the 2x2 footprint.
    "germination_chamber": ("growth_chamber/growth chamber.obj", (1, 0, 1), 1.0, lambda g: "glass" if g == "Glass" else "base", {"Base", "Middle", "Top", "Sprinkler1", "Sprinkler2", "Sprinkler3"}),
    "crystal_cluster": ("crystal_cluster/crystals.obj", (0.5, 0, 0.5), 0.01, lambda g: "tinted", set()),
    "nanite_hive": ("nanite_hive_small/nanite hive small.obj", (0.5, 0, 0.5), 1.0, lambda g: "base", "all"),
    # The gates between wired and wireless power (DECISIONS D33): v3 modelled them for blocks it never made.
    "power_pedestal": ("power_pedestal/power_pedestal_2x_f.obj", (0.5, 0, 0.5), 1.0, lambda g: "base", {"Box002", "Box003", "Box004", "Box005"}),
    "power_sink": ("power_sink/power_sink_f.obj", (0.5, 0, 0.5), 1.0, lambda g: "base" if g == "Frame" else "color", set()),
    # The hive's model at half size.
    "swarm_cluster": ("nanite_hive_small/nanite hive small.obj", (0.5, 0, 0.5), 0.5, lambda g: "base", "all"),
}

# out texture name: source png (relative to art/obj_models)
TEXTURES = {
    "crystal_mount": "crystal_mount/crystal_mount.png",
    "wire_thin": "wire/wire_thin.png",
    "wire_thin_color": "wire/wire_thin_color.png",
    "wire_thin_power": "wire/wire_thin_power.png",
    "wire_thin_power_color": "wire/wire_thin_power_color.png",
    "wire_thin_computation": "wire/wire_thin_computation.png",
    "wire_thin_computation_color": "wire/wire_thin_computation_color.png",
    "frame": "frame/frame.png",
    "germination_chamber": "growth_chamber/growth chamber.png",
    "germination_chamber_color": "growth_chamber/growth chamber_color.png",
    "germination_chamber_glass": "growth_chamber/growth chamber_glass.png",
    "crystal_cluster": "crystal_cluster/crystals texture 64x64.png",
    "nanite_hive": "nanite_hive_small/nanite hive small.png",
    "nanite_hive_color": "nanite_hive_small/nanite hive small color.png",
    "power_pedestal": "power_pedestal/power_pedestal_2x.png",
    "power_pedestal_color": "power_pedestal/power_pedestal_2x_colored.png",
    "power_sink": "power_sink/power_sink.png",
    "power_sink_color": "power_sink/power_sink.png",
}


def parse(path):
    v, vt, vn, groups = [], [], [], []  # groups: [name, [faces]]; face: [(vi, ti, ni)] 0-based, None if absent
    current = None
    with open(path, encoding="utf-8", errors="replace") as f:
        for raw in f:
            p = raw.split()
            if not p:
                continue
            if p[0] == "v":
                v.append(tuple(float(x) for x in p[1:4]))
            elif p[0] == "vt":
                vt.append(tuple(float(x) for x in p[1:3]))
            elif p[0] == "vn":
                vn.append(tuple(float(x) for x in p[1:4]))
            elif p[0] in ("g", "o"):
                name = " ".join(p[1:]) or "default"
                # Repeated names continue the same group (v3's exporter wrote `o X` then `g X`).
                current = next((g for g in groups if g[0] == name), None)
                if current is None:
                    current = [name, []]
                    groups.append(current)
            elif p[0] == "f":
                if current is None:
                    current = ["default", []]
                    groups.append(current)
                face = []
                for corner in p[1:]:
                    parts = corner.split("/")
                    idx = [int(x) - 1 if x else None for x in parts] + [None] * (3 - len(parts))
                    face.append(tuple(idx[:3]))
                current[1].append(face)
    return v, vt, vn, groups


def normal(face, v, vn):
    if all(c[2] is not None for c in face) and vn:
        n = [sum(vn[c[2]][i] for c in face) for i in range(3)]
    else:
        a, b, c = (v[x[0]] for x in face[:3])
        u = [b[i] - a[i] for i in range(3)]
        w = [c[i] - a[i] for i in range(3)]
        n = [u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]]
    length = sum(x * x for x in n) ** 0.5 or 1.0
    return [x / length for x in n]


def used_texels(model, size):
    """The texels (x, y) that [model]'s faces draw any part of from its #texture."""
    v, vt, _, groups = parse(os.path.join(ART, MODELS[model][0]))
    used = set()
    steps = 4
    for gname, faces in groups:
        if MODELS[model][3](gname) in ("glass", "color"):
            continue  # drawn with #glass or #color
        for face in faces:
            uv = [(vt[c[1]][0] * size, (1 - vt[c[1]][1]) * size) for c in face]
            for i in range(1, len(uv) - 1):
                (ax, ay), (bx, by), (cx, cy) = uv[0], uv[i], uv[i + 1]
                area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)
                if abs(area) < 1e-9:
                    continue
                for y in range(int(min(ay, by, cy)), min(size, int(max(ay, by, cy)) + 1)):
                    for x in range(int(min(ax, bx, cx)), min(size, int(max(ax, bx, cx)) + 1)):
                        if (x, y) in used:
                            continue
                        for k in range(steps * steps):
                            px, py = x + (k % steps + .5) / steps, y + (k // steps + .5) / steps
                            s = ((px - ax) * (cy - ay) - (py - ay) * (cx - ax)) / area
                            t = ((bx - ax) * (py - ay) - (by - ay) * (px - ax)) / area
                            if s >= 0 and t >= 0 and s + t <= 1:
                                used.add((x, y))
                                break
    return used


def fill(rows, used):
    """[rows] opaque, with every hole and unused texel taking the colour of the nearest solid texel that is used."""
    size = len(rows)
    solid = {(x, y): rows[y][x] for x, y in used if rows[y][x][3] == 255 and tuple(rows[y][x]) != GUIDE}
    edge = sorted(solid, key=lambda p: (p[1], p[0]))
    while edge:
        following = []
        for x, y in edge:
            for at in ((x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1)):
                if 0 <= at[0] < size and 0 <= at[1] < size and at not in solid:
                    solid[at] = solid[(x, y)]
                    following.append(at)
        edge = following
    return [[solid[(x, y)] for x in range(size)] for y in range(size)]


def square_chamber(rows):
    """[rows], the chamber's texture or its colour layer, with square pictures made from v3's six-sided ones in its free space."""
    source = [list(row) for row in rows]

    def plate(x, y):
        """The roof's speckled metal, away from its lines: 12 x 16 texels, mirrored to repeat."""
        x, y = x % 24, y % 32
        return source[38 + min(y, 31 - y)][16 + min(x, 23 - x)]

    for y in range(64):
        for x in range(64):
            # The roof: the middle with its lines, which run on to a border in the colour of v3's, and plate around them.
            at, across = min(max(y - 4, 3), 52), min(max(x, 3), 60)
            lines = 28 < x < 35 or 24 < y < 39 or abs(x - 31.5) < 11 and abs(y - 31.5) < 11
            edge = x in (0, 63) or y in (0, 63)
            rows[96 + y][x] = source[0][20] if edge else source[at][across] if lines else plate(x, y)
            # The soil between its cut corners is 32 x 56.
            rows[96 + y][64 + x] = source[min(y, 110 - y)][84 + min(x, 63 - x)]
            if y < 32:
                rows[160 + y][x] = plate(x, y)
    return rows


def fmt(x):
    s = f"{x:.6f}".rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def convert(name, src, offset, scale, material, color_groups):
    v, vt, vn, groups = parse(os.path.join(ART, src))
    replaced = {}  # group -> [(material, face)]
    for gname, boxes in BOXES.get(name, {}).items():
        # Boxes count pixels from the model's corner; v3's models are centred on x/z = 0, and the cluster's is 100 times too big.
        unit = scale if name == "crystal_cluster" else 1
        replaced[gname] = []
        for kind, corners, uvs in boxes:
            v += [tuple((c / 16 - o) / unit for c, o in zip(at, CENTRE[name])) for at in corners]
            vt += [(u / UNITS[name], 1 - w / UNITS[name]) for u, w in uvs]
            replaced[gname].append((kind, [(len(v) - 4 + i, len(vt) - 4 + i, None) for i in range(4)]))
    v = [tuple(c * scale + offset[i] for i, c in enumerate(p)) for p in v]
    out = [f"# Generated by tools/gen_obj.py from art/obj_models/{src}; blocks, origin at the block's lowest corner.",
           "mtllib femtocraft.mtl"]
    out += [f"v {fmt(x)} {fmt(y)} {fmt(z)}" for x, y, z in v]
    out += [f"vt {fmt(a)} {fmt(b)}" for a, b in vt]
    out += [f"vn {fmt(x)} {fmt(y)} {fmt(z)}" for x, y, z in vn]
    extra = []  # pushed-out vertices for colour layers, appended after v
    body = []

    def corner(c, vi):
        t = "" if c[1] is None else str(c[1] + 1)
        n = "" if c[2] is None else str(c[2] + 1)
        if not t and not n:
            return str(vi + 1)
        return f"{vi + 1}/{t}/{n}" if n else f"{vi + 1}/{t}"

    for gname, faces in groups:
        if replaced.get(gname) == []:
            continue
        body.append(f"g {gname.replace(' ', '_')}")
        if gname in replaced:
            for kind in ("glass", "color"):
                only = [face for k, face in replaced[gname] if k == kind]
                body += [f"usemtl {kind}"] * bool(only) + ["f " + " ".join(corner(c, c[0]) for c in face) for face in only]
            faces = [face for k, face in replaced[gname] if k == "base"]
            if not faces:
                continue
        body.append(f"usemtl {material(gname)}")
        body += ["f " + " ".join(corner(c, c[0]) for c in face) for face in faces]
        if color_groups == "all" or gname in color_groups:
            body.append("usemtl color")
            for face in faces:
                n = normal(face, v, vn)
                corners = []
                for c in face:
                    p = v[c[0]]
                    extra.append(tuple(p[i] + n[i] * COLOR_OFFSET for i in range(3)))
                    corners.append(corner(c, len(v) + len(extra) - 1))
                body.append("f " + " ".join(corners))
    out += [f"v {fmt(x)} {fmt(y)} {fmt(z)}" for x, y, z in extra]
    out += body
    with open(os.path.join(OBJ_OUT, f"{name}.obj"), "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(out) + "\n")
    xs, ys, zs = zip(*v)
    print(f"{name}: {len(groups)} groups, bounds x[{min(xs):.2f},{max(xs):.2f}] y[{min(ys):.2f},{max(ys):.2f}] z[{min(zs):.2f},{max(zs):.2f}]")


def main():
    os.makedirs(OBJ_OUT, exist_ok=True)
    os.makedirs(TEX_OUT, exist_ok=True)
    with open(os.path.join(OBJ_OUT, "femtocraft.mtl"), "w", encoding="utf-8", newline="\n") as f:
        f.write(MTL)
    for name, spec in MODELS.items():
        convert(name, *spec)
    for name, src in TEXTURES.items():
        if name in FILLED:
            rows = gen_assets.read_png(os.path.join(ART, src))
            rows = fill(rows, used_texels(FILLED[name], len(rows)))
            gen_assets.write_png(os.path.join(TEX_OUT, f"{name}.png"), square_chamber(rows) if name == "germination_chamber" else rows, derived=True)
        elif name == "germination_chamber_color":
            gen_assets.write_png(os.path.join(TEX_OUT, f"{name}.png"), square_chamber(gen_assets.read_png(os.path.join(ART, src))), derived=True)
        elif name in GREY:
            rows = gen_assets.read_png(os.path.join(ART, src))
            grey = [[(v, v, v, a) for r, g, b, a in row for v in [round(.299 * r + .587 * g + .114 * b)]] for row in rows]
            gen_assets.write_png(os.path.join(TEX_OUT, f"{name}.png"), grey, derived=True)
        else:
            shutil.copyfile(os.path.join(ART, src), os.path.join(TEX_OUT, f"{name}.png"))


if __name__ == "__main__":
    main()
