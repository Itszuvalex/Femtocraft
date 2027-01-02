#!/usr/bin/env python3
"""
Generates Femtocraft's blockstates, block/item models, item model definitions, block loot tables, tags, the en_us
lang file, crafting/smelting recipes and placeholder textures from the tables below. Run from the repo root after
changing them, and commit the outputs:

    python3 tools/gen_assets.py

Everything under src/main/resources/{assets,data}/femtocraft that this script writes is overwritten on each run.
Textures drawn here are AI-generated and marked as such (tools/ai_art.py, docs/AI-ART.md); one that has lost its mark has
been replaced by real art and is left alone.
"""
import json
import os
import struct
import zlib

import ai_art

NS = "femtocraft"
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
ASSETS = os.path.join(ROOT, "assets", NS)
DATA = os.path.join(ROOT, "data", NS)


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(obj, f, indent=2, sort_keys=False)
        f.write("\n")


def png(path, rgba, size=16, border=None):
    """A solid placeholder texture (optionally with a 1px border)."""
    edge = (0, size - 1)
    write_png(path, [[border if border is not None and (x in edge or y in edge) else rgba for x in range(size)] for y in range(size)])


def read_png(path):
    """An 8-bit RGBA, non-interlaced PNG as rows of (r, g, b, a) tuples (zlib only, all five row filters)."""
    with open(path, "rb") as f:
        data = f.read()
    pos, idat, width, height = 8, b"", 0, 0
    while pos < len(data):
        length, kind = struct.unpack(">I4s", data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + length]
        if kind == b"IHDR":
            width, height, depth, color = struct.unpack(">IIBB", body[:10])
            assert depth == 8 and color == 6, f"{path}: only 8-bit RGBA is read"
        elif kind == b"IDAT":
            idat += body
        pos += 12 + length
    raw, stride, rows, prev = zlib.decompress(idat), width * 4, [], bytearray(width * 4)
    for y in range(height):
        kind, line = raw[y * (stride + 1)], bytearray(raw[y * (stride + 1) + 1:(y + 1) * (stride + 1)])
        for i in range(stride):
            a = line[i - 4] if i >= 4 else 0
            b = prev[i]
            c = prev[i - 4] if i >= 4 else 0
            if kind == 1:
                line[i] = (line[i] + a) & 0xFF
            elif kind == 2:
                line[i] = (line[i] + b) & 0xFF
            elif kind == 3:
                line[i] = (line[i] + (a + b) // 2) & 0xFF
            elif kind == 4:
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                line[i] = (line[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 0xFF
        rows.append([tuple(line[x * 4:x * 4 + 4]) for x in range(width)])
        prev = line
    return rows


def write_png(path, rows, derived=False):
    """
    Writes rows of (r, g, b, a) tuples as an RGBA PNG. Art drawn in this script is marked as AI-generated, and a file
    without the mark is art that replaced it, so it is kept. Pass derived=True only for textures made mechanically from
    existing art: they are not marked and always overwritten.
    """
    if not derived and os.path.exists(path) and not ai_art.is_marked(path):
        return
    os.makedirs(os.path.dirname(path), exist_ok=True)
    raw = b"".join(b"\x00" + b"".join(bytes(p) for p in row) for row in rows)
    data = ai_art.SIGNATURE + ai_art.chunk(b"IHDR", struct.pack(">IIBBBBB", len(rows[0]), len(rows), 8, 6, 0, 0, 0))
    data += ai_art.chunk(b"IDAT", zlib.compress(raw, 9)) + ai_art.chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(data if derived else ai_art.with_mark(data))


# The cubes a conduit draws for its chips (ChipNodes) wear their chip: the item texture's 8x6 chip (its pins, then the
# body with the light and the kind's coloured pads) on a dark square, 8x8 doubled to 16x16 (so the atlas keeps its mip
# levels), one per chip kind.
CHIP_NODES = {"item": "itemlogisticsitemchipbasic", "fluid": "itemlogisticsfluidchipbasic", "nanite": "itemlogisticsnanitechipbasic", "microstructure": "itemlogisticsmicrostructurechipbasic"}
CHIP_BODY = (4, 5, 12, 11)  # x0, y0, x1, y1 of the chip in its item texture


def packed_cubes():
    """Eight by eight small cubes in grey, side by side with dark gaps: what drawers' slots show, tinted (client/NaniteCubes.shelf)."""
    def pixel(x, y):
        if x % 8 == 7 or y % 8 == 7:
            return (40, 40, 40, 255)
        shade = 180 + (x // 8 * 37 + y // 8 * 61 + x // 8 * (y // 8) * 23) % 60 + (15 if y % 8 == 0 else 0)
        return (shade, shade, shade, 255)
    write_png(os.path.join(ASSETS, "textures", "block", "microstructure_cubes.png"), [[pixel(x, y) for x in range(64)] for y in range(64)])


def microstructure_chip():
    """The nanite chip with amethyst pads instead of gold ones."""
    pads = {(255, 255, 255): (230, 200, 255), (255, 255, 48): (180, 110, 240), (230, 161, 0): (110, 60, 170)}
    src = read_png(os.path.join(ASSETS, "textures", "item", "itemlogisticsnanitechipbasic.png"))

    def near(p):
        r, g, b = p[:3]
        if not p[3] or not (r > 200 and g > 140 and (b < 100 or min(r, g, b) > 240)):
            return p
        return min(pads.items(), key=lambda e: sum(abs(x - y) for x, y in zip(e[0], p[:3])))[1] + (255,)
    write_png(os.path.join(ASSETS, "textures", "item", "itemlogisticsmicrostructurechipbasic.png"), [[near(p) for p in row] for row in src], derived=True)


def chip_nodes():
    for kind, item in CHIP_NODES.items():
        src = read_png(os.path.join(ASSETS, "textures", "item", f"{item}.png"))
        x0, y0, x1, y1 = CHIP_BODY
        dark = src[y0 + 1][x0]
        face = [[dark] * 8]
        for y in range(y0, y1):
            face.append([p if p[3] else dark for p in src[y][x0:x1]])
        face.append([dark] * 8)
        doubled = [[p for p in row for _ in (0, 1)] for row in face for _ in (0, 1)]
        write_png(os.path.join(ASSETS, "textures", "block", f"chip_node_{kind}.png"), doubled, derived=True)


# The ore crystals, mechanically from the maintainer's alpha art (art/ItemCrystallite.png, a white cluster with a green rim):
# the cluster in the metal's colour with the rim darkened; the rift metals are speckled like their dusts.
ORE_CRYSTALS = {"iron": ((222, 170, 140), False), "gold": ((255, 222, 60), False), "riftiron": ((178, 122, 100), True), "phasemetal": ((232, 170, 30), True)}


def ore_crystal_textures():
    src = read_png(os.path.join(ROOT, "..", "..", "..", "art", "ItemCrystallite.png"))
    for name, (color, speckled) in ORE_CRYSTALS.items():
        def pixel(x, y):
            p = src[y][x]
            if not p[3]:
                return (0, 0, 0, 0)
            if max(p[:3]) - min(p[:3]) > 60:
                return tuple(c // 4 for c in color) + (255,)
            if speckled and (x * 5 + y * 3) % 11 == 0:
                return (70, 70, 74, 255)
            return tuple(min(255, c * p[0] // 235) for c in color) + (255,)
        write_png(os.path.join(ASSETS, "textures", "item", f"{name}_ore_crystal.png"), [[pixel(x, y) for x in range(16)] for y in range(16)], derived=True)


# The machine lights' textures (machine_lights_model): the colour layer's ring grown by one texel. The renderer draws
# that layer a hair behind the baked base cube, whose holes match the ring exactly, and the two passes round the shared
# edges differently, so an exact fit leaves one-pixel cracks. Grown, the ring reaches under the base around each hole.
MACHINE_LIGHTS = {"machine_lights_side": "blockmachineblock_side_color", "machine_lights_front": "blockmachineblock_front_color"}


def machine_lights_textures():
    for name, source in MACHINE_LIGHTS.items():
        src = read_png(os.path.join(ASSETS, "textures", "block", f"{source}.png"))
        h, w = len(src), len(src[0])
        lit = next(p for row in src for p in row if p[3])

        def near(x, y):
            return any(src[j][i][3] for j in range(max(y - 1, 0), min(y + 2, h)) for i in range(max(x - 1, 0), min(x + 2, w)))

        rows = [[src[y][x] if src[y][x][3] else lit if near(x, y) else (0, 0, 0, 0) for x in range(w)] for y in range(h)]
        write_png(os.path.join(ASSETS, "textures", "block", f"{name}.png"), rows, derived=True)


# The power cubes' textures (DECISIONS D33), split mechanically from the maintainer's 1.7.10 alpha originals
# (art/power_cubes, whose blue and green are part of the picture): the base with holes where any frame has colour, and the
# colour as light, relative to its brightest shade (PowerCubes.kt's COLORs) and keeping the original's animation, for the
# renderer to tint. The light layer is grown by a texel, as the machine lights' is.
POWER_CUBES = {"micro_cube": "MicroCube_output", "orbital_equalizer": "BlockOrbitalEqualizer", "nano_cube_port": "BlockNanoCubePort_output",
               **{f"nano_cube_{p}": f"BlockNanoCubeFrame_{p}"
                  for p in ("top_left", "top", "top_right", "left", "right", "bot_left", "bot", "bot_right")}}
POWER_CUBE_BRIGHTEST = {"micro_cube": 0xCD, "orbital_equalizer": 0xCD, "nano_cube": 0xC3}


def power_cube_textures():
    for name, source in POWER_CUBES.items():
        path = os.path.join(ROOT, "..", "..", "..", "art", "power_cubes", f"{source}.png")
        src = read_png(path)
        w = len(src[0])
        frames = [src[y:y + w] for y in range(0, len(src), w)]
        brightest = next(v for k, v in POWER_CUBE_BRIGHTEST.items() if name.startswith(k))
        cells = [(x, y) for y in range(w) for x in range(w)]

        def lit(p):
            return max(p[:3]) - min(p[:3]) > 60
        # Coloured in any frame; the frames differ nowhere else.
        colored = {(x, y) for f in frames for x, y in cells if lit(f[y][x])}
        assert all(f[y][x] == frames[0][y][x] for f in frames for x, y in cells if (x, y) not in colored), source
        base = [[(0, 0, 0, 0) if (x, y) in colored else frames[0][y][x] for x in range(w)] for y in range(w)]
        rows = []
        for f in frames:
            def level(x, y):
                return min(255, round(max(f[y][x][:3]) * 255 / brightest))
            for y in range(w):
                row = []
                for x in range(w):
                    near = [level(i, j) for j in range(y - 1, y + 2) for i in range(x - 1, x + 2) if (i, j) in colored]
                    v = level(x, y) if (x, y) in colored else max(near, default=None)
                    row.append((0, 0, 0, 0) if v is None else (v, v, v, 255))
                rows.append(row)
        out = os.path.join(ASSETS, "textures", "block")
        write_png(os.path.join(out, f"{name}.png"), base, derived=True)
        write_png(os.path.join(out, f"{name}_lights.png"), rows, derived=True)
        if len(frames) > 1:
            with open(f"{path}.mcmeta", encoding="utf-8") as f:
                write(os.path.join(out, f"{name}_lights.png.mcmeta"), json.load(f))


# Which way a face's picture runs, seen from outside: for (x, y, z) of 0 to 2 in the Nano Cube, its column from the left
# and its row from the top (as vanilla lays a texture on each side).
CUBE_FACES = {
    "north": lambda x, y, z: (2 - x, 2 - y) if z == 0 else None,
    "south": lambda x, y, z: (x, 2 - y) if z == 2 else None,
    "west": lambda x, y, z: (z, 2 - y) if x == 0 else None,
    "east": lambda x, y, z: (2 - z, 2 - y) if x == 2 else None,
    "up": lambda x, y, z: (x, z) if y == 2 else None,
    "down": lambda x, y, z: (x, 2 - z) if y == 0 else None,
}
CUBE_PARTS = [["top_left", "top", "top_right"], ["left", "port", "right"], ["bot_left", "bot", "bot_right"]]


def nano_cube_cell(cell):
    """The outer faces of block [cell] (FrameMultiblock.CELL: x + 3y + 9z) and the texture of each."""
    at = (cell % 3, cell // 3 % 3, cell // 9)
    faces = {}
    for d, place in CUBE_FACES.items():
        where = place(*at)
        if where:
            faces[d] = f"nano_cube_{CUBE_PARTS[where[1]][where[0]]}"
    return faces


def cube_lights(faces, inset, origin=(0, 0, 0), size=16):
    """The colour layer of a cube's [faces] (direction to texture): a plane each, [inset] inside its face, tinted."""
    x, y, z = origin
    s = size
    planes = {"north": [x, y, z + inset, x + s, y + s, z + inset], "south": [x, y, z + s - inset, x + s, y + s, z + s - inset],
              "west": [x + inset, y, z, x + inset, y + s, z + s], "east": [x + s - inset, y, z, x + s - inset, y + s, z + s],
              "down": [x, y + inset, z, x + s, y + inset, z + s], "up": [x, y + s - inset, z, x + s, y + s - inset, z + s]}
    return [{"from": [round(v, 4) for v in planes[d][:3]], "to": [round(v, 4) for v in planes[d][3:]], "shade": False,
             "faces": {d: {"texture": f"#{t}_lights", "uv": [0, 0, 16, 16], "tintindex": 0}}} for d, t in faces.items()]


def cube_base(faces, origin=(0, 0, 0), size=16, cull=True):
    """A cube's [faces] (direction to texture), without its colour."""
    return [{"from": [round(v, 4) for v in origin], "to": [round(v + size, 4) for v in origin],
             "faces": {d: {"texture": f"#{t}", "uv": [0, 0, 16, 16], **({"cullface": d} if cull else {})} for d, t in faces.items()}}]


def cube_model(elements, particle):
    used = sorted({f["texture"][1:] for e in elements for f in e["faces"].values()})
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex(particle), **{t: tex(t) for t in used}}, "elements": elements}


# Single blocks made like the cubes: one texture on every side, its colour drawn by the block's renderer.
LIT_CUBES = ["micro_cube", "orbital_equalizer"]


def lit_cube_faces(name):
    return {d: name for d in CUBE_FACES}


def tex(name):
    return f"{NS}:block/{name}"


MACHINE_SIDE = "blockmachineblock_side_base"
MACHINE_FRONT = "blockmachineblock_front_base"
# v3 drew the machine's colour through the holes in the base textures: a solid layer tinted with the block's colour
# (tint index 0; black when it has none, FemtoTints.MACHINE_DEFAULT).
MACHINE_SIDE_COLOR = "blockmachineblock_side_color"
MACHINE_FRONT_COLOR = "blockmachineblock_front_color"
MACHINE_TINT = 0xFF000000

def drop_count(name, item, lo, hi):
    """Drops lo..hi of item, plus 0..fortune more (v3 quantityDroppedWithBonus)."""
    return {"type": "minecraft:block", "random_sequence": f"{NS}:blocks/{name}", "pools": [{
        "rolls": 1.0, "bonus_rolls": 0.0,
        "entries": [{"type": "minecraft:item", "name": item, "functions": [
            {"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": lo, "max": hi}, "add": False},
            {"function": "minecraft:apply_bonus", "enchantment": "minecraft:fortune", "formula": "minecraft:uniform_bonus_count",
             "parameters": {"bonusMultiplier": 1}},
            {"function": "minecraft:explosion_decay"}]}]}]}


# Block model kinds:
#   ("lit_cube",), ("nano_cube",)     the power cubes (and others of LIT_CUBES): their faces without the colour, which their renderer draws; the Nano
#                                     Cube's picture spans its 3x3x3 blocks, so it has a model per block (nano_cube_cell)
#   ("gate_obj", groups)              the OBJ model named like the block, of which [groups] stand still (the renderer
#                                     turns the rest) and the item shows all
#   ("cube_all", tex)                 one texture
#   ("machine", front_overlay)        v3 machine: tinted colour cube, base cube with holes over it, the machine's front
#                                     overlay; horizontal facing
#   ("orientable", front, side, top)  front/side/top textures, horizontal facing
#   ("column", side, end)             log-like with an axis property
#   ("leaves", tex)
#   ("cross", tex)                    crossed planes
#   ("box", tex, [x0,y0,z0,x1,y1,z1], ...)   one or more boxes with one texture
#   ("pillar", side, end, [x0,y0,z0,x1,y1,z1][, bottom])   one box: [side] stretched over each side face, [end] on top
#                                     and bottom (or [bottom] on the bottom)
#   ("cube_bottom_top", side, top, bottom)
#   ("boxes", {slot: texture path}, [(box, {face or "*": slot}), ...])   boxes with a texture for each face
#   ("lantern",)                      a lantern that burns as a soul lantern while lit=true
#   ("charging_base",)                the 1.7.10 alpha's atmospheric charging base (RenderChargingBase): cutout planes
#                                     layered at several depths, whose textures each show only their part
#   ("charging_coil", side, top)      the alpha's charging coils (RenderChargingCoil): two 8-high segments, [side] on each
#                                     segment's sides and a full-block [top] plane (coloured in its middle) at each end
#   ("charging_capacitor",)           the alpha's capacitor (RenderChargingCapacitor): a 12-pixel body on a connector stub
#   ("arcing_horn",)                  four horns leaning out from a stub, in the capacitor's and coil's textures
#   ("windowed", side, top, bottom, particle)   cube_bottom_top with see-through (cutout) windows; [particle] also names
#                                     the opaque texture a renderer draws behind the windows
# drops: "self", "none", or a loot table dict
def around(box):
    """The box, and turned to the other three sides of its block."""
    x0, y0, z0, x1, y1, z1 = box
    return [[x0, y0, z0, x1, y1, z1], [16 - z1, y0, x0, 16 - z0, y1, x1], [16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0], [z0, y0, 16 - x1, z1, y1, 16 - x0]]



CARTRIDGE = [
    ([3.5, 0, 3.5, 12.5, 4, 12.5], {"up": "top", "*": "base"}), ([3.5, 14, 3.5, 12.5, 15, 12.5], {"*": "base"}), ([5.5, 15, 5.5, 10.5, 16, 10.5], {"*": "side"}),
    *[(box, {"*": "side"}) for box in around([3.5, 4, 3.5, 4.5, 14, 4.5])], *[(box, {"*": "screen"}) for box in around([4.5, .3, 3.4, 11.5, 3.7, 3.5])]]

# A derrick, in pixels over its 3x3x3 blocks: four feet, a tower, and a deck with the drill's housing under it and a hub on it. Its drill is a part
# (part_models). MiningRigBlock.SHAPES has the solid ones of these.
def derrick(box):
    x0, y0, z0, x1, y1, z1 = box
    return [box, [48 - z1, y0, x0, 48 - z0, y1, x1], [48 - x1, y0, 48 - z1, 48 - x0, y1, 48 - z0], [z0, y0, 48 - x1, z1, y1, 48 - x0]]


MINING_RIG = [
    *[(box, {"*": "base"}) for box in derrick([0, 0, 0, 12, 5, 12]) + derrick([12, 0, 2, 36, 3, 6]) + derrick([8, 20, 3, 40, 23, 6])],
    *[(box, {"*": "side"}) for box in derrick([2, 5, 2, 8, 40, 8])], *[(box, {"*": "gem"}) for box in derrick([4, 9, 1.6, 6, 36, 2]) + derrick([1.6, 9, 4, 2, 36, 6])],
    ([0, 40, 0, 48, 44, 48], {"up": "top", "*": "side"}), ([14, 44, 14, 34, 48, 34], {"up": "top", "*": "base"}),
    *[(box, {"*": "gem"}) for box in derrick([18, 45, 13.6, 30, 47, 14])], *[(box, {"*": "base"}) for box in derrick([1, 44, 1, 9, 47, 9])],
    ([16, 26, 16, 32, 40, 32], {"*": "side"}), *[(box, {"*": "gem"}) for box in derrick([20, 30, 15.6, 28, 36, 16])]]
RIG_TEXTURES = {"side": "femtocraft:block/blocknanoweave", "base": "femtocraft:block/substrate", "top": "femtocraft:block/standin_frame",
                "gem": "minecraft:block/amethyst_block", "screen": "minecraft:block/black_concrete", "metal": "minecraft:block/iron_block",
                "tip": "minecraft:block/diamond_block"}
# What moves, around the middle of a block: the drill (its tip a little below the rig's foot) and a ring that climbs it.
RIG_PARTS = {
    "mining_rig_drill": [([5.5, 8, 5.5, 10.5, 32, 10.5], {"*": "screen"}), ([4, 12, 4, 12, 15, 12], {"*": "base"}), *[(box, {"*": "gem"}) for box in around([6, 13, 3.6, 10, 14, 4])],
                         ([2, 4, 2, 14, 9, 14], {"*": "metal"}), ([4, 1, 4, 12, 4, 12], {"*": "metal"}), ([6, -3, 6, 10, 1, 10], {"*": "tip"})],
    "mining_rig_ring": [(box, {"*": "gem"}) for box in around([2, 0, 2, 12, 1.5, 4])],
}


# A mast three blocks tall, in pixels: a foot, the mast with lit grooves, and a housing that its arm comes out of. FieldTenderBlock.SHAPES has the solid ones of these.
FIELD_TENDER = [
    ([1, 0, 1, 15, 4, 15], {"*": "base", "up": "top"}), ([4, 4, 4, 12, 37, 12], {"*": "side"}),
    *[(box, {"*": "gem"}) for box in around([7, 6, 3.6, 9, 34, 4])], *[(box, {"*": "base"}) for box in around([3, 15, 3, 13, 17, 4]) + around([3, 31, 3, 13, 33, 4])],
    ([2, 37, 2, 14, 45, 14], {"*": "base", "up": "top"}), *[(box, {"*": "screen"}) for box in around([4, 39, 1.6, 12, 43, 2])], ([5, 45, 5, 11, 48, 11], {"*": "gem"})]
# What moves: a block's length of its arm, and the head that hangs from it over a plot.
TENDER_PARTS = {
    "field_tender_rail": [([0, 7, 6, 16, 11, 10], {"*": "side"}), ([0, 8.4, 5.8, 16, 9.6, 10.2], {"*": "gem"})],
    "field_tender_head": [([4, 6, 4, 12, 12, 12], {"*": "base", "up": "top"}), *[(box, {"*": "gem"}) for box in around([6, 8, 3.7, 10, 10, 4])],
                          ([6.5, 3, 6.5, 9.5, 6, 9.5], {"*": "screen"}), *[(box, {"*": "metal"}) for box in around([4.5, 1, 4.5, 6, 6, 6])], ([5, 2, 5, 11, 3, 11], {"*": "metal"})],
}


def box_elements(boxes):
    """Elements of (box, {side: texture}) pairs; a side of None is left out."""
    els = []
    for box, sides in boxes:
        faces = {d: {"texture": f"#{t}"} for d in ["north", "south", "east", "west", "up", "down"] if (t := sides.get(d, sides["*"]))}
        if faces:
            els.append({"from": [round(v, 4) for v in box[:3]], "to": [round(v, 4) for v in box[3:]], "faces": faces})
    return els


def boxes_model(textures, boxes):
    elements = box_elements(boxes)
    used = {f["texture"][1:] for e in elements for f in e["faces"].values()}
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": {"particle": next(iter(textures.values())), **{k: v for k, v in textures.items() if k in used}}, "elements": elements}


def boxes_cell(boxes, cell):
    """What of [boxes], over 3x3x3 blocks, is in block [cell] (FrameMultiblock.CELL), open where a box goes on into the next."""
    at = [cell % 3 * 16, cell // 3 % 3 * 16, cell // 9 * 16] * 2
    part = []
    for box, sides in boxes:
        whole = [v - o for v, o in zip(box, at)]
        cut = [min(16, max(0, v)) for v in whole]
        if any(cut[i] >= cut[i + 3] for i in range(3)):
            continue
        open_sides = {d: None for i, d in enumerate(["west", "down", "north", "east", "up", "south"]) if cut[i] != whole[i]}
        part.append((cut, {**sides, **open_sides}))
    return part


BLOCKS = {
    # name: (display name, model, drops, tool)
    # --- power ---
    "crystal_mount": ("Crystal Mount", ("mount_obj",), "self", "pickaxe"),
    "crystal_charging_array": ("Crystal Charging Array", ("machine", "crystalchargingarray_front"), "self", "pickaxe"),
    "crystal_storage_array": ("Crystal Storage Array", ("machine", "crystalstoragearray_front"), "self", "pickaxe"),
    "crystal_heat_exchanger": ("Crystal Heat Exchanger", ("machine", "crystalheatexchanger_front"), "self", "pickaxe"),
    # Wired power storage (DECISIONS D33), the 1.7.10 alpha's; the Nano Cube is placed by frames or its packed item.
    "micro_cube": ("Micro Cube", ("lit_cube",), "self", "pickaxe"),
    "nano_cube": ("Nano Cube", ("nano_cube",), "none", "pickaxe", False),
    # The one-way gates between wired and wireless power (DECISIONS D33), on models v3 made for blocks it never finished.
    "power_pedestal": ("Power Pedestal", ("gate_obj", ["Box001"]), "self", "pickaxe"),
    "power_sink": ("Power Sink", ("gate_obj", ["Frame"]), "self", "pickaxe"),
    "orbital_equalizer": ("Orbital Equalizer", ("lit_cube",), "self", "pickaxe"),
    "power_conduit_crystal": ("Crystal Power Conduit", ("conduit_obj", "wire_thin_power", "wire_thin_power_color"), "self", "pickaxe"),
    "glow_stick": ("Glow Stick", ("glow_stick",), "self", None),
    # The 1.7.10 alpha's cryo-endothermal generator (DECISIONS D21), with its textures.
    "atmospheric_charging_base": ("Atmospheric Charging Base", ("charging_base",), "self", "pickaxe"),
    "atmospheric_charging_coil": ("Atmospheric Charging Coil", ("charging_coil", "atmospheric_charging_coil", "atmospheric_charging_coil_top"), "self", "pickaxe"),
    "atmospheric_charging_capacitor": ("Atmospheric Charging Capacitor", ("charging_capacitor",), "self", "pickaxe"),
    "atmospheric_arcing_horn": ("Atmospheric Arcing Horn", ("arcing_horn",), "self", "pickaxe"),
    "cryo_endothermal_charging_base": ("Cryo-Endothermal Charging Base", ("cube_all", "cryo_endothermal_charging_base"), "self", "pickaxe"),
    "cryo_endothermal_charging_coil": ("Cryo-Endothermal Charging Coil", ("charging_coil", "cryo_endothermal_charging_coil", "cryo_endothermal_charging_coil_top"), "self", "pickaxe"),
    # --- industry ---
    "nano_furnace": ("Nano Furnace", ("machine", "nanofurnace_front"), "self", "pickaxe"),
    "demolisher": ("Demolisher", ("machine", "demolisher_front"), "self", "pickaxe"),
    "autocrafter": ("Autocrafter", ("machine", "autocrafter_front"), "self", "pickaxe"),
    # --- nanite ---
    "nanite_extractor": ("Nanite Extractor", ("machine", "naniteextractor_front"), "self", "pickaxe"),
    "field_tender": ("Field Tender", ("tall_boxes", RIG_TEXTURES, FIELD_TENDER), "none", "pickaxe", False),
    "mining_rig": ("Mining Rig", ("big_boxes", RIG_TEXTURES, MINING_RIG), "none", "pickaxe", False),
    "crystallizer": ("Crystallizer", ("machine", "crystallizer_front"), "self", "pickaxe"),
    "nanite_infuser": ("Nanite Infuser", ("machine", "naniteinfuser_front"), "self", "pickaxe"),
    # --- hive --- (the frame and textures of v3's model for a small nanite hive, which v3 never used, around a blocky core: D34)
    "hive": ("Nanite Hive", ("obj", "nanite_hive", {"texture": "nanite_hive", "color": "nanite_hive_color"}), "self", "pickaxe"),
    # The core a swarm pushed out, as the same model at half size; hives place it.
    "swarm_cluster": ("Nanite Swarm", ("obj", "swarm_cluster", {"texture": "nanite_hive", "color": "nanite_hive_color"}), "none", None, False),
    # --- arts --- (built from vanilla's and v3's textures)
    # A plate (client/Dismantling draws what hovers over it), and a frame with a screen on each side (client/NaniteCubes fills it): D38.
    "dismantling_plate": ("Dismantling Plate", ("boxes", {"side": tex("refinedsubstrate"), "base": tex("substrate"), "rim": tex("standin_frame"), "top": tex("blocknaniterepository_top"), "light": "minecraft:block/sea_lantern"}, [
        ([0, 0, 0, 16, 3, 16], {"up": "rim", "*": "base"}), ([2, 3, 2, 14, 4, 14], {"up": "top", "*": "side"}),
        *[(box, {"*": slot}) for slot, part in (("side", [0, 3, 0, 2, 5.5, 2]), ("light", [.5, 5.5, .5, 1.5, 6, 1.5])) for box in around(part)]]), "self", "pickaxe"),
    "microstructure_vessel": ("Microstructure Vessel", ("boxes", {"side": tex("refinedsubstrate"), "base": tex("substrate"), "top": tex("standin_frame"), "screen": "minecraft:block/black_concrete"}, [
        ([2, 0, 2, 14, 4, 14], {"up": "top", "*": "base"}), *[(box, {"*": "side"}) for part in ([2, 4, 2, 3, 15.6, 3], [3, 14.6, 2, 13, 15.6, 3]) for box in around(part)],
        # A screen on each side (ArtsRenderers.VesselRenderer writes on them).
        *[(box, {"*": "screen"}) for box in around([4.5, .3, 1.9, 11.5, 3.7, 2])]]), "self", None),
    # Smaller, with a lid and a cube for each one in it behind its posts (ArtsRenderers.VesselRenderer); D40.
    "microstructure_cartridge": ("Microstructure Cartridge", ("boxes", {"side": tex("refinedsubstrate"), "base": tex("substrate"), "top": tex("standin_frame"), "screen": "minecraft:block/black_concrete"}, CARTRIDGE), "self", None),
    # Front to the north: rails around four dark slots, each a screen with a shelf over it (ArtsRenderers.DrawersRenderer fills them). An edge has a trim, or half a
    # rail where it runs on into other drawers (blockstate joined_<edge>; left and right as seen from the front).
    "microstructure_drawers": ("Microstructure Drawers", ("drawers", {"side": tex("blocknanoweave"), "trim": tex("substrate"), "screen": "minecraft:block/black_concrete"}, {
        "body": [([0, 0, 4, 16, 16, 16], {"*": "side"}), ([.5, .5, 3.9, 15.5, 15.5, 4], {"*": "screen"}),
                 *[([x, y, .9, x + 7, top, 4], {"*": "screen", "up": "side"}) for x in (.5, 8.5) for y, top in ((.5, 3.8), (8.5, 11.3))],
                 ([7.5, .5, 0, 8.5, 15.5, 4], {"*": "side"}), *[([x, 7.5, 0, x + 7, 8.5, 4], {"*": "side"}) for x in (.5, 8.5)]],
        **{f"{edge}{part}": [(box, {"*": slot})] for part, slot, w, z in (("", "trim", 1, -.4), ("_joined", "side", .5, 0)) for edge, box in {
            "up": [0, 16 - w, z, 16, 16, 4], "down": [0, 0, z, 16, w, 4], "left": [16 - w, 0, z, 16, 16, 4], "right": [0, 0, z, w, 16, 4]}.items()}}), "self", "pickaxe"),
    "drawer_port": ("Drawer Port", ("boxes", {"side": tex("blocknanoweave"), "trim": tex("substrate"), "gem": "minecraft:block/amethyst_block"}, [
        ([0, 0, 0, 16, 16, 16], {"*": "side"}),
        ([4, 4, -.4, 12, 12, 16.4], {"*": "trim"}), ([-.4, 4, 4, 16.4, 12, 12], {"*": "trim"}), ([4, -.4, 4, 12, 16.4, 12], {"*": "trim"}),
        ([6, 6, -.8, 10, 10, 16.8], {"*": "gem"}), ([-.8, 6, 6, 16.8, 10, 10], {"*": "gem"}), ([6, -.8, 6, 10, 16.8, 10], {"*": "gem"})]), "self", "pickaxe"),
    "nanite_port": ("Nanite Port", ("boxes", {"side": tex("blocknanoweave"), "trim": tex("substrate"), "gem": "minecraft:block/sea_lantern"}, [
        ([0, 0, 0, 16, 16, 16], {"*": "side"}),
        ([4, 4, -.4, 12, 12, 16.4], {"*": "trim"}), ([-.4, 4, 4, 16.4, 12, 12], {"*": "trim"}), ([4, -.4, 4, 12, 16.4, 12], {"*": "trim"}),
        ([6, 6, -.8, 10, 10, 16.8], {"*": "gem"}), ([-.8, 6, 6, 16.8, 10, 10], {"*": "gem"}), ([6, -.8, 6, 10, 16.8, 10], {"*": "gem"})]), "self", "pickaxe"),
    "lattice_head": ("Lattice Head", ("boxes", {"cage": tex("substrate"), "core": "minecraft:block/sea_lantern", "nozzle": "minecraft:block/copper_block"}, [
        *(([x, 6, z, x + 3, 16, z + 3], {"*": "cage"}) for x in (1, 12) for z in (1, 12)),
        *(([4, y, z, 12, y + 2, z + 3], {"*": "cage"}) for y in (6, 14) for z in (1, 12)), *(([x, y, 4, x + 3, y + 2, 12], {"*": "cage"}) for y in (6, 14) for x in (1, 12)),
        ([4.5, 7, 4.5, 11.5, 14, 11.5], {"*": "core"}), ([5, 2, 5, 11, 7, 11], {"*": "nozzle"}), ([6.5, 0, 6.5, 9.5, 2, 9.5], {"*": "core"})]), "self", "pickaxe"),
    "lattice_pump": ("Lattice Pump", ("boxes", {"cage": tex("substrate"), "core": "minecraft:block/amethyst_block", "nozzle": "minecraft:block/copper_block"}, [
        ([1, 0, 1, 15, 2, 15], {"*": "cage"}), ([1, 14, 1, 15, 16, 15], {"*": "cage"}), ([6, 2, 6, 10, 14, 10], {"*": "core"}),
        *(([x, 2, z, x + 3, 14, z + 3], {"*": "nozzle"}) for x in (2, 11) for z in (2, 11))]), "self", "pickaxe"),
    # A frame over the pit, in many blocks (arts/LatticeGantry.kt).
    "lattice_gantry": ("Lattice Gantry", ("gantry", {"side": tex("blocknanoweave"), "cage": tex("substrate"), "plate": "minecraft:block/copper_block"}), "self", "pickaxe"),
    "pressure_clamp": ("Pressure Clamp", ("boxes", {"cage": tex("substrate"), "core": "minecraft:block/redstone_block", "jaw": "minecraft:block/iron_block"}, [
        ([1, 0, 1, 15, 3, 15], {"*": "cage"}), ([4, 3, 4, 12, 11, 12], {"*": "core"}), ([1, 11, 1, 15, 14, 15], {"*": "jaw"}), ([5, 14, 5, 11, 16, 11], {"*": "cage"}),
        *(([x, 3, z, x + 3, 11, z + 3], {"*": "jaw"}) for x in (1, 12) for z in (1, 12))]), "self", "pickaxe"),
    "catalyst_stand": ("Catalyst Stand", ("boxes", {"side": tex("blocknanoweave"), "pot": "minecraft:block/terracotta", "top": "minecraft:block/amethyst_block"}, [
        ([4, 0, 4, 12, 2, 12], {"*": "pot"}), ([6, 2, 6, 10, 10, 10], {"*": "side"}), ([4, 10, 4, 12, 12, 12], {"*": "pot"}), ([6, 12, 6, 10, 12.5, 10], {"*": "top"})]), "self", "pickaxe"),
    "integration_table": ("Integration Table", ("boxes", {"side": tex("blocknanoweave"), "base": tex("substrate"), "top": "minecraft:block/crafting_table_top", "gem": "minecraft:block/amethyst_block"}, [
        ([1, 0, 1, 15, 4, 15], {"*": "base"}), ([4, 4, 4, 12, 10, 12], {"*": "side"}), ([0, 10, 0, 16, 14, 16], {"up": "top", "*": "side"}),
        ([5, 14, 5, 11, 14.5, 11], {"*": "gem"}), *[([x, 7, z, x + 2, 10, z + 2], {"*": "gem"}) for x in (1, 13) for z in (1, 13)]]), "self", "axe"),
    "wary_lantern": ("Wary Lantern", ("lantern",), "self", "pickaxe"),
    # --- logistics ---
    "item_repository": ("Item Repository", ("orientable", "blockitemrepository_front", "blockitemrepository_side", "blockitemrepository_top"), "self", "pickaxe"),
    "fluid_repository": ("Fluid Repository", ("orientable", "blockfluidrepository_front", "blockfluidrepository_side", "blockfluidrepository_top"), "self", "pickaxe"),
    "nanite_repository": ("Nanite Repository", ("orientable", "blocknaniterepository_front", "blocknaniterepository_side", "blocknaniterepository_top"), "self", "pickaxe"),
    "conduit": ("Logistics Conduit", ("conduit_obj", "wire_thin", "wire_thin_color"), "self", "pickaxe"),
    # --- computation ---
    "computation_conduit_crystal": ("Crystal Computation Conduit", ("conduit_obj", "wire_thin_computation", "wire_thin_computation_color"), "self", "pickaxe"),
    "mainframe": ("Mainframe", ("machine", "mainframe_front"), "self", "pickaxe"),
    "archive_interface": ("Archive Interface", ("machine", "archive_interface_front"), "self", "pickaxe"),
    # --- cyber ---
    "substrate": ("Substrate", ("cube_all", "substrate"), "self", "pickaxe"),
    "refined_substrate": ("Refined Substrate", ("cube_all", "refinedsubstrate"), "self", "pickaxe"),
    "cyberwood": ("Cyberwood", ("column", "log_cyber", "log_cyber_top"), "self", "axe"),
    "cyberleaves": ("Cyberleaves", ("leaves", "cyberleaf"), drop_count("cyberleaves", f"{NS}:cyberleaf", 3, 5), "hoe"),
    "nanoweave": ("Nanoweave", ("cube_all", "blocknanoweave"), drop_count("nanoweave", f"{NS}:nanoweave_thread", 3, 5), "pickaxe"),
    "riftiron": ("Riftiron", ("cube_all", "blockriftiron"), "self", "pickaxe"),
    "phasemetal": ("Phasemetal", ("cube_all", "blockphasemetal"), "self", "pickaxe"),
    "redstonereplacement": ("Redstone Replacement", ("cube_all", "blockredstonereplacement"), drop_count("redstonereplacement", f"{NS}:redstonereplacement_dust", 3, 5), "pickaxe"),
    "lapisreplacement": ("Lapis Replacement", ("cube_all", "blocklapisreplacement"), drop_count("lapisreplacement", f"{NS}:lapisreplacement_dust", 3, 5), "pickaxe"),
    "diamondreplacement": ("Diamond Replacement", ("cube_all", "blockdiamondreplacement"), "self", "pickaxe"),
    # --- worldgen --- (the crystal cluster's block entity drops crystals and dust)
    "crystal_cluster": ("Crystal Cluster", ("animated_obj", "crystal_cluster"), "none", None),
    # Placed by the frame item and by frame building; they drop through their teardown, not loot tables.
    "frame": ("Frame", ("animated_obj", "frame"), "none", "pickaxe", False),
    "germination_chamber": ("Germination Chamber", ("chamber_obj", "germination_chamber"), "none", "pickaxe", False),
    "crystal_focusing_chamber": ("Crystal Focusing Chamber", ("cube_all", "crystal_focusing_chamber"), "none", "pickaxe", False),
    "archive": ("Archive", ("cube_all", "archive"), "none", "pickaxe", False),
    # A top over nine blocks: a corner, an edge and the middle, turned by where they stand (FrameMultiblock.COLUMN).
    "integration_bench": ("Integration Bench", ("bench", {"side": tex("blocknanoweave"), "base": tex("substrate"), "top": tex("refinedsubstrate"), "gem": "minecraft:block/amethyst_block"}, {
        "corner": [([2, 0, 2, 7, 10, 7], {"*": "side"}), ([0, 10, 0, 16, 13, 16], {"*": "base", "up": "top"}), ([0, 13, 0, 16, 14, 2], {"*": "side"}),
                   ([0, 13, 2, 2, 14, 16], {"*": "side"}), ([3, 13, 3, 6, 16, 6], {"*": "gem"})],
        "edge": [([0, 10, 0, 16, 13, 16], {"*": "base", "up": "top"}), ([0, 13, 0, 16, 14, 2], {"*": "side"}), ([0, 7, 3, 16, 10, 5], {"*": "side"})],
        "middle": [([4, 0, 4, 12, 10, 12], {"*": "side"}), ([0, 10, 0, 16, 13, 16], {"*": "base", "up": "top"}), ([3, 13, 3, 13, 14, 13], {"*": "gem"})],
    }), "none", "pickaxe", False),
    # A rim around a floor three blocks wide (arts/LatticePit.kt).
    "lattice_pit": ("Lattice Pit", ("pit", {"side": tex("blocknanoweave"), "base": tex("substrate"), "top": tex("refinedsubstrate")}, {
        "floor": [([0, 0, 0, 16, 3, 16], {"*": "base", "up": "top"})],
        "rim": [([0, 0, 0, 16, 10, 16], {"*": "side"}), ([0, 10, 0, 16, 12, 16], {"*": "base", "up": "top"})],
    }), "none", "pickaxe", False),
    # Frame-built storage multiblocks, in the repositories' textures.
    "item_vault": ("Item Vault", ("cube_bottom_top", "blockitemrepository_side", "blockitemrepository_top", "blockitemrepository_top"), "none", "pickaxe", False),
    "fluid_reservoir": ("Fluid Reservoir", ("windowed", "blockfluidrepository_side", "blockfluidrepository_top", "blockfluidrepository_top", "blockfluidrepository_side_empty"), "none", "pickaxe", False),
    "nanite_vault": ("Nanite Vault", ("cube_bottom_top", "blocknaniterepository_side", "blocknaniterepository_top", "blocknaniterepository_top"), "none", "pickaxe", False),
}

# Items held like tools.
HANDHELD = {"cutting_edge"}

ITEMS = {
    # name: (display name, texture); block items are generated from BLOCKS. A texture "block:<name>" uses that block
    # model; None means a special model below.
    "power_crystal": ("Power Crystal", None),
    "codex": ("Archive Codex", "codex"),
    "hive_core_shell": ("Hive Core Shell", "hive_core_shell"),
    "capillary_bucket": ("Capillary Bucket", "capillary_bucket"),
    "cutting_edge": ("Cutting Edge", "cutting_edge"),
    "core_housing": ("Core Housing", "core_housing"), "machine_core": ("Machine Core", "machine_core"),
    "mining_head_blank": ("Blank Mining Head", "mining_head_blank"), "mining_head": ("Mining Head", "mining_head"),
    "lattice_link": ("Lattice Link", None),
    "lattice_brace": ("Lattice Brace", None),
    "gel_cell": ("Gel Cell", None),
    "lattice_channel": ("Lattice Channel", None),
    "crystal_seed": ("Crystal Seed", None),
    "hive_core": ("Hive Core", None),
    "crackling_dust": ("Crackling Dust", "dust_crystal"),
    "riftiron_dust": ("Riftiron Dust", "dust_riftiron"),
    "phasemetal_dust": ("Phasemetal Dust", "dust_phasemetal"),
    "iron_dust": ("Iron Dust", "dust_iron"),
    "gold_dust": ("Gold Dust", "dust_gold"),
    "diamond_dust": ("Diamond Dust", "dust_diamond"),
    **{f"{x}_ore_crystal": (f"{x.capitalize()} Ore Crystal", f"{x}_ore_crystal") for x in ("iron", "gold", "riftiron", "phasemetal")},
    "redstonereplacement_dust": ("Redstone Replacement Dust", "dust_redstonereplacement"),
    "lapisreplacement_dust": ("Lapis Replacement Dust", "dust_lapisreplacement"),
    "diamondreplacement_dust": ("Diamond Replacement Dust", "dust_diamondreplacement"),
    "riftiron_ingot_devoid": ("Devoid Riftiron Ingot", "ingot_riftiron_devoid"),
    "riftiron_ingot_activated": ("Activated Riftiron Ingot", "ingot_riftiron_activated"),
    "phasemetal_ingot_devoid": ("Devoid Phasemetal Ingot", "ingot_phasemetal_devoid"),
    "phasemetal_ingot_activated": ("Activated Phasemetal Ingot", "ingot_phasemetal_activated"),
    "basic_circuit": ("Basic Circuit", "itembasiccircuit"),
    "energy_regulator": ("Energy Regulator", "itemenergyregulator"),
    "crystal_battery": ("Crystal Battery", "itemcrystalbattery"),
    "nanite_beacon": ("Nanite Beacon", "itemnanitebeacon"),
    "nano_channel": ("Nano Channel", "itemnanochannel"),
    "solar_panel": ("Solar Panel", "itemsolarpanel"),
    "frame": ("Frame", "block:frame_full"),
    "configurator": ("Configurator", None),
    "wrench": ("Wrench", "itemwrench"),
    # Storage multiblocks as items: the whole machine, drawn at the size of one block (see packed_model).
    "item_vault": ("Item Vault", "packed:item_vault"),
    "fluid_reservoir": ("Fluid Reservoir", "packed:fluid_reservoir"),
    "nanite_vault": ("Nanite Vault", "packed:nanite_vault"),
    "nano_cube": ("Nano Cube", "packed:nano_cube"),
    "mining_rig": ("Mining Rig", "packed:mining_rig"),
    "field_tender": ("Field Tender", "packed:field_tender"),
    "shift_test": ("Shift Device", "itemshifttest"),
    "nano_lash": ("Nano Lash", "itemnanolash"),
    "logistics_item_chip_basic": ("Basic Item Logistics Chip", "itemlogisticsitemchipbasic"),
    "logistics_fluid_chip_basic": ("Basic Fluid Logistics Chip", "itemlogisticsfluidchipbasic"),
    "logistics_nanite_chip_basic": ("Basic Nanite Logistics Chip", "itemlogisticsnanitechipbasic"),
    "logistics_microstructure_chip_basic": ("Basic Microstructure Chip", "itemlogisticsmicrostructurechipbasic"),
    "nano_pack": ("Nano Pack", "itemnanopack"),
    "dumb_dust": ("Dumb Dust", "dust_dumb"),
    "cyberleaf": ("Cyberleaf", "itemcyberleaf"),
    "nanoweave_thread": ("Nanoweave Thread", "nanoweave_thread"),
    "nanoweave_sheet": ("Nanoweave Sheet", "nanoweave_sheet"),
    # The 1.7.10 alpha's textures.
    "micro_logic_core": ("Micro Logic Core", "micro_logic_core"),
    "orpheus_processor": ("Orpheus Processor", "orpheus_processor"),
    "crafting_template": ("Crafting Template", "crafting_template"),
}

# Placeholder textures for blocks/items v3 had no flat texture for (it rendered them with OBJ models or TESRs).
PLACEHOLDERS = {
    "block/crystal_focusing_chamber": ((120, 90, 200, 255), (70, 50, 120, 255)),
    "block/archive": ((40, 60, 80, 255), (90, 200, 220, 255)),
    "item/codex": ((30, 45, 60, 255), (90, 230, 255, 255)),
    "item/itemwrench": ((0, 0, 0, 0), (190, 195, 210, 255)),
    "item/crafting_template": ((40, 60, 80, 255), (102, 255, 153, 255)),
}

# Machine fronts drawn as the v3 fronts are: a 10x10 dark panel in the middle of the face ("#"), the glyph cut out of
# it ("."), so the machine base and its tinted colour layer show through.
FRONT_DARK = (37, 38, 38, 255)
FRONT_GLYPHS = {
    # A cluster of crystals growing from the floor of a tank.
    "crystallizer_front": [
        "##########",
        "#........#",
        "#...##...#",
        "#...##...#",
        "#.#.##...#",
        "#.#.##.#.#",
        "#.#.##.#.#",
        "#.######.#",
        "##########",
        "##########",
    ],
    # A server rack: three drive bays, each with its light, over a vent grille.
    "mainframe_front": [
        "##########",
        "#.....#..#",
        "##########",
        "#.....#..#",
        "##########",
        "#.....#..#",
        "##########",
        "#.#.#.#.##",
        "##.#.#.#.#",
        "##########",
    ],
    # A crafting grid: three by three cells.
    "autocrafter_front": [
        "##########",
        "#..#..#..#",
        "#..#..#..#",
        "##########",
        "#..#..#..#",
        "#..#..#..#",
        "##########",
        "#..#..#..#",
        "#..#..#..#",
        "##########",
    ],
    # A socket into the Archive: rings around its core.
    "archive_interface_front": [
        "##########",
        "#........#",
        "#.######.#",
        "#.#....#.#",
        "#.#.##.#.#",
        "#.#.##.#.#",
        "#.#....#.#",
        "#.######.#",
        "#........#",
        "##########",
    ],
}


def front_glyphs():
    for name, glyph in FRONT_GLYPHS.items():
        rows = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
        for y, line in enumerate(glyph):
            for x, c in enumerate(line):
                if c == "#":
                    rows[3 + y][3 + x] = FRONT_DARK
        write_png(os.path.join(ASSETS, "textures", "block", f"{name}.png"), rows)


CORE_COLOURS = {"d": (38, 40, 46, 255), "m": (84, 90, 102, 255), "l": (150, 158, 172, 255), "h": (18, 19, 23, 255), "c": (90, 226, 255, 255)}


def core_glyph(inside):
    """A square housing with claws at its corners, and six rows [inside]."""
    middle = [f"..dml{row}lmd.." for row in inside]
    return ["................", ".dddd......dddd.", ".dmmmddddddmmmd.", ".dmllllllllllmd.", ".dmlddddddddlmd."] + middle + [".dmlddddddddlmd.", ".dmllllllllllmd.", ".dmmmddddddmmmd.", ".dddd......dddd.", "................"]


HEAD_COLOURS = {**CORE_COLOURS, "t": (150, 245, 235, 255)}


def head_glyph(groove, tip):
    """A drill bit, its [groove]s winding down to the [tip]."""
    return [row.replace("g", groove).replace("t", tip) for row in [
        "................", ".....dddddd.....", ".....dmllmd.....", ".....dmllmd.....", "..dddddddddddd..", "..dmmllllllmmd..", "..dggmlllllmmd..", "...dmggllllmd...",
        "...dmmlggllmd...", "....dmllggmd....", "....dggllmgd....", ".....dmggmd.....", ".....dmlggd.....", "......dttd......", "......dttd......", ".......dd......."]]


# Item icons drawn here until they have art: a character per pixel, coloured by the item's palette ("." is empty).
ITEM_GLYPHS = {
    # A dark pickaxe, its edge lit from inside.
    "cutting_edge": ({"d": (30, 34, 42, 255), "m": (92, 102, 118, 255), "l": (170, 184, 200, 255), "c": (90, 226, 255, 255), "h": (52, 58, 70, 255), "k": (24, 27, 34, 255)}, [
        "................",
        ".....ddddd......",
        "....dcccccdd....",
        ".....ddllmccdk..",
        ".......ddlmhkk..",
        ".........hhkcd..",
        "........hhkmlcd.",
        ".......hhkdmlcd.",
        "......hhk..dlcd.",
        ".....hhk...dlcd.",
        "....hhk....dccd.",
        "...hhk......dcd.",
        "..hhk.......dd..",
        ".hhk............",
        ".kk.............",
        "................",
    ]),
    # A square metal frame around a hollow, and the same one holding a lit lattice.
    "core_housing": (CORE_COLOURS, core_glyph(["hhhhhh"] * 6)),
    "machine_core": (CORE_COLOURS, core_glyph(["hchhch", "cccccc", "hchhch", "hchhch", "cccccc", "hchhch"])),
    # A drill bit pointing down, dull, and the same one with lit grooves and a diamond tip.
    "mining_head_blank": (HEAD_COLOURS, head_glyph("h", "l")),
    "mining_head": (HEAD_COLOURS, head_glyph("c", "t")),
    # An empty hexagonal husk, and the same husk around a grey heart that the item model tints with the archetype.
    "hive_core_shell": ({"d": (38, 40, 46, 255), "m": (84, 90, 102, 255), "l": (150, 158, 172, 255), "h": (18, 19, 23, 255)}, [
        "................",
        "......llll......",
        "....llmmmmll....",
        "..llmmddddmmll..",
        "..lmddhhhhddml..",
        "..lmdhhhhhhdml..",
        "..lmdhhhhhhdml..",
        "..lmdhhhhhhdmm..",
        "..lmdhhhhhhdmm..",
        "..lmdhhhhhhdmm..",
        "..lmdhhhhhhdmm..",
        "..mmddhhhhddmm..",
        "..mmmmddddmmmm..",
        "....mmmmmmmm....",
        "......mmmm......",
        "................",
    ]),
    # A bucket with red veins running up it.
    "capillary_bucket": ({"d": (52, 54, 60, 255), "m": (120, 126, 136, 255), "l": (190, 196, 206, 255), "i": (30, 32, 38, 255), "r": (230, 80, 90, 255), "p": (150, 40, 52, 255)}, [
        "................",
        "................",
        "................",
        "...dddddddddd...",
        "..dlliiiiiilld..",
        "..dliiiiiiiild..",
        "..dlllliillllm..",
        "..dmrlllllrlmd..",
        "...dmrllrlrmd...",
        "...dmrlrllrmd...",
        "...dmmrrlrpmd...",
        "....dmlrrpmd....",
        "....dmmrpmmd....",
        ".....dmrpmd.....",
        "......dddd......",
        "................",
    ]),
    "hive_core_heart": ({"w": (255, 255, 255, 255), "g": (205, 205, 205, 255), "s": (140, 140, 140, 255)}, [
        "................",
        "................",
        "................",
        "................",
        "......gggg......",
        ".....gwwwgg.....",
        ".....gwwggg.....",
        ".....gwgggs.....",
        ".....gggggs.....",
        ".....gggsss.....",
        ".....ggssss.....",
        "......ssss......",
        "................",
        "................",
        "................",
        "................",
    ]),
}


def item_glyphs():
    for name, (palette, lines) in ITEM_GLYPHS.items():
        write_png(os.path.join(ASSETS, "textures", "item", f"{name}.png"), [[palette.get(c, (0, 0, 0, 0)) for c in line] for line in lines])


LANG = {
    # --- arts ---
    "message.femtocraft.plate.unknown": "Your hives have not studied this yet: %s",
    "message.femtocraft.plate.no_nanites": "The nanites are spent. Stand near it as a host, or let a hive fill it",
    "message.femtocraft.plate.full": "No room for more: put microstructure vessels or a drawer port within 3 blocks",
    "message.femtocraft.plate.empty": "Put something on it that your hives have studied, or lead a creature here",
    "message.femtocraft.plate.busy": "The nanites are still busy with %s",
    "message.femtocraft.plate.holds": "Holds %s (of %s)",
    "message.femtocraft.cartridge.filled": "Filled with %s: %s",
    "message.femtocraft.cartridge.poured": "Poured in %s: %s",
    "message.femtocraft.cartridge.no_room": "No room for %s here",
    "message.femtocraft.cartridge.nothing": "Nothing in here to fill a cartridge with",
    "message.femtocraft.vessel.labelled": "This vessel is for %s",
    "message.femtocraft.vessel.holds": "%s: %s / %s",
    "message.femtocraft.vessel.cleared": "This vessel takes anything again",
    "message.femtocraft.vessel.for": "Empty, for %s. Sneak and use it to clear that",
    "message.femtocraft.drawers.empty": "Empty. A drawer port in the same wall lets plates and tables reach it",
    "message.femtocraft.drawer_port.alone": "No drawers touch this port",
    "message.femtocraft.drawer_port.empty": "Drawer blocks connected: %s, all empty",
    "message.femtocraft.drawer_port.holds": "Drawer blocks connected: %s. %s",
    "message.femtocraft.nanite_port.alone": "No nanite tank or hive touches this port",
    "message.femtocraft.nanite_port.empty": "Nanite tanks connected: %s, all empty",
    "message.femtocraft.vessel.empty": "Empty. A plate nearby fills it; use something dissolvable on it to say with what",
    # AI-DESIGN: arts-lattice
    "gui.femtocraft.lattice.title": "Open lattice",
    "gui.femtocraft.lattice.room": "Room %s/%s",
    "gui.femtocraft.lattice.add": "Add",
    "gui.femtocraft.lattice.add.tip": "Takes one of your Archive nanites, then draws what it is made of bit by bit from vessels, drawer ports and nanite ports within 4 blocks. What goes in stays in. From the first one on, nanites from a port hold the item open",
    "gui.femtocraft.lattice.close": "Close item",
    "gui.femtocraft.lattice.close.tip": "Finishes the item as it is and hands it to you. Strain that nothing holds becomes a flaw, and what is still being drawn in is lost and leaves heat",
    "gui.femtocraft.lattice.take": "Take",
    "gui.femtocraft.lattice.take.tip": "Hands you the item without closing it. It does nothing until it is closed on a bench, and letting go of one you have worked on leaves heat",
    "gui.femtocraft.lattice.calm": "Calm",
    "gui.femtocraft.lattice.infusing": "Drawing in. Another adds heat",
    "gui.femtocraft.lattice.drawing": "Drawing in, %s%%",
    "gui.femtocraft.lattice.stuck": "Waiting for materials, %s%%",
    "gui.femtocraft.lattice.breaking": "Another now shatters it!",
    "gui.femtocraft.lattice.pick": "Pick something to add. Abilities strain the item, supports hold strain. From then on nanites hold it open",
    "gui.femtocraft.lattice.strain": "+%s %s",
    "gui.femtocraft.lattice.holds": "Holds %s %s",
    "gui.femtocraft.lattice.needs": "Needs %s",
    "gui.femtocraft.lattice.gauge": "%s %s, held %s",
    "gui.femtocraft.lattice.looking": "Just looking: costs nothing",
    "gui.femtocraft.lattice.held": "Held open, at no cost",
    "gui.femtocraft.lattice.holding": "Held open: %s nanites every %s s",
    "gui.femtocraft.lattice.holding.one": "Held open: a nanite every %s s",
    "gui.femtocraft.lattice.starving": "No nanites to hold it! Closes in %s s",
    "gui.femtocraft.lattice.in": "In the item",
    "lattice.femtocraft.hint": "Your nanites can open this on an integration bench",
    "lattice.femtocraft.open": "Open: useless until it is closed on an integration bench",
    "lattice.femtocraft.strain.heat": "Heat",
    "lattice.femtocraft.strain.tension": "Tension",
    "lattice.femtocraft.flaw.heat": "Runs hot: burns you now and then",
    "lattice.femtocraft.flaw.tension": "Brittle: wears faster",
    "lattice.femtocraft.copper_veins": "Copper Veins",
    "lattice.femtocraft.aligned_grain": "Aligned Grain",
    "lattice.femtocraft.swift_edge": "Swift Edge",
    "lattice.femtocraft.cooling_fins": "Cooling Fins",
    "lattice.femtocraft.braced_lattice": "Braced Lattice",
    "lattice.femtocraft.self_mending": "Self-mending",
    "lattice.femtocraft.keen_edge": "Keen Edge",
    "lattice.femtocraft.phase_core": "Phase Core",
    "message.femtocraft.lattice.not_host": "It takes a nanite host to open this: touch a crystal cluster first",
    "message.femtocraft.bench.open": "Use to open it",
    "message.femtocraft.bench.take": "Sneak and use to take it",
    "message.femtocraft.bench.close": "Sneak and use to close and take it",
    "message.femtocraft.bench.add": "Use to add it",
    "femtocraft.configuration.title": "Femtocraft",
    "femtocraft.configuration.section.femtocraft.client.toml": "Display",
    "femtocraft.configuration.section.femtocraft.client.toml.title": "Display",
    "femtocraft.configuration.section.femtocraft.server.toml": "Server",
    "femtocraft.configuration.section.femtocraft.server.toml.title": "Server",
    "femtocraft.configuration.strip_mining": "Strip mining",
    "femtocraft.configuration.strip_mining.tooltip": "Let players switch mining rigs to strip mining, which takes every block below a rig and leaves a pit. If off, rigs take only ores and leave the rock.",
    "femtocraft.configuration.in_world_indicators": "In-world indicators",
    "femtocraft.configuration.in_world_indicators.tooltip": "Show what a nanite host sees floating in the world, such as the inside of an item on an integration bench. If off, screens show it instead.",
    "femtocraft.configuration.pit_texts": "Lattice pit texts",
    "femtocraft.configuration.pit_texts.tooltip": "Where to show what you look at in a lattice pit.",
    "femtocraft.configuration.pit_texts.screen": "On the screen",
    "femtocraft.configuration.pit_texts.spot": "At the spot",
    "femtocraft.configuration.pit_texts.pit": "Over the pit",
    # AI-DESIGN: arts-grid
    "message.femtocraft.pit.gantry_there": "This pit has a gantry already",
    "message.femtocraft.pit.gantry_blocked": "Something is in the way above the pit",
    "message.femtocraft.pit.no_gantry": "That goes on a Lattice Gantry: use one on the pit first",
    "message.femtocraft.pit.no_room": "No free place for it on the gantry",
    "message.femtocraft.pit.lost": "Lost again: %s",
    "message.femtocraft.pit.last_chance": "About to shatter! Press down what rose",
    "message.femtocraft.pit.saved": "Saved, and locked in: %s",
    "message.femtocraft.pit.ending": "Almost done! Press down a node and what leads to it to wake it too",
    "message.femtocraft.pit.shattered": "%s has shattered",
    "message.femtocraft.pit.empty": "Use an iron pickaxe on it to make a Cutting Edge, or a core housing to make a Machine Core, or a blank mining head to make a Mining Head",
    "message.femtocraft.pit.look": "Look at a spot in the grid, and use",
    "message.femtocraft.pit.complete": "There is nothing left to add to %s",
    "pit.femtocraft.hint": "Your nanites can work on it in a lattice pit",
    "pit.femtocraft.say.into": "Made from: %s",
    "pit.femtocraft.say.has": "It can do that already",
    "pit.femtocraft.cutting_edge": "Cutting Edge",
    "pit.femtocraft.machine_core": "Machine Core",
    "pit.femtocraft.mining_head": "Mining Head",
    "pit.femtocraft.adds.wide": "Wide head: the rig reaches 12 blocks out instead of 8",
    "pit.femtocraft.adds.drill": "Quick head: the rig works half as fast again",
    "pit.femtocraft.adds.whole": "Whole head: ores come up whole instead of as raw ore",
    "weave.femtocraft.wide_head": "Wide", "weave.femtocraft.wide_head.desc": "The rig reaches 12 blocks out instead of 8",
    "weave.femtocraft.quick_head": "Quick", "weave.femtocraft.quick_head.desc": "The rig works half as fast again",
    "weave.femtocraft.whole_head": "Whole", "weave.femtocraft.whole_head.desc": "Ores come up whole instead of as raw ore",
    "gui.femtocraft.mining_rig.no_head": "A nanite host makes one from a blank mining head in a lattice pit",
    "gui.femtocraft.mining_rig.full": "No room",
    "gui.femtocraft.mining_rig.full.tip": "What came up does not fit: empty it, or connect a chest or conduit",
    "gui.femtocraft.mining_rig.done": "Nothing left",
    "gui.femtocraft.mining_rig.done.tip": "It looks again after ten minutes. Move it, or give it a wide head",
    "gui.femtocraft.mining_rig.depth": "Y %s",
    "gui.femtocraft.mining_rig.mined": "Taken: %s",
    "gui.femtocraft.mining_rig.taking": "Taking: %s",
    "gui.femtocraft.mining_rig.tab": "Dig",
    "gui.femtocraft.mining_rig.title": "What to dig",
    "gui.femtocraft.mining_rig.from_top": "From the top",
    "gui.femtocraft.mining_rig.from_top.tip": "Works down layer by layer. Click to start with the deepest layer",
    "gui.femtocraft.mining_rig.from_bottom": "From the bottom",
    "gui.femtocraft.mining_rig.from_bottom.tip": "Works up from the deepest layer. Click to start at the top",
    "gui.femtocraft.mining_rig.needs": "Works down layer by layer. To start with the deepest layer, research %s",
    "gui.femtocraft.mining_rig.zone_on": "Zone shown",
    "gui.femtocraft.mining_rig.zone_off": "Zone hidden",
    "gui.femtocraft.mining_rig.zone.tip": "Marks what the rig reaches with a glow stick at each corner and beams between them, for everybody near",
    "gui.femtocraft.mining_rig.list.allow": "Takes only:",
    "gui.femtocraft.mining_rig.list.deny": "Leaves:",
    "gui.femtocraft.mining_rig.list.all": "No list: takes all",
    "gui.femtocraft.mining_rig.list.allow.tip": "Takes only what is listed. Click to leave what is listed instead",
    "gui.femtocraft.mining_rig.list.deny.tip": "Leaves what is listed. Click to take only that instead",
    "gui.femtocraft.mining_rig.list.cell": "Click with a block to list it, or with an ore or what comes of it for every ore of that kind. Click empty-handed to clear",
    "gui.femtocraft.mining_rig.ores": "Ores only",
    "gui.femtocraft.mining_rig.ores.tip": "Takes only ores and leaves the rock. Click for strip mining, which takes every block and leaves a pit",
    "gui.femtocraft.mining_rig.strip": "Strip mine",
    "gui.femtocraft.mining_rig.strip.tip": "Takes every block below, also built ones, and leaves a pit. Machines and chests stay. Click to take only ores",
    "gui.femtocraft.mining_rig.not_allowed": "Takes only ores and leaves the rock. Strip mining is turned off on this server",
    "pit.femtocraft.adds.thrifty": "Thrifty core: the machine uses half the power",
    "pit.femtocraft.adds.quick": "Quick core: the machine works half as fast again",
    "pit.femtocraft.adds.fertile": "Fertile core: each nanite seeds two jobs",
    "weave.femtocraft.thrifty_core": "Thrifty", "weave.femtocraft.thrifty_core.desc": "The machine uses half the power",
    "weave.femtocraft.quick_core": "Quick", "weave.femtocraft.quick_core.desc": "The machine works half as fast again",
    "weave.femtocraft.fertile_core": "Fertile", "weave.femtocraft.fertile_core.desc": "Each nanite seeds two jobs",
    "gui.femtocraft.machine.no_core": "A nanite host makes one from a core housing in a lattice pit",
    "pit.femtocraft.piece.link": "Carries pressure from the core. Leaks through open sides, and loose ends spark.",
    "pit.femtocraft.piece.brace": "Closes the sides of what it touches and steadies it. Takes 1 pressure off the core.",
    "pit.femtocraft.piece.cell": "Links touching it do not leak at all. Creeps into empty spots.",
    "pit.femtocraft.piece.channel": "Carries pressure without leaking. Bursts unless a brace is next to it.",
    "pit.femtocraft.piece.seed": "Adds 1 pressure to nodes touching it. Needs an empty spot next to it to grow.",
    "pit.femtocraft.say.risk.link": "Loose end: will spark",
    "pit.femtocraft.say.risk.cell": "Has room to creep",
    "pit.femtocraft.say.risk.channel": "Needs a brace next to it: will burst",
    "pit.femtocraft.say.risk.seed": "No room to grow: will push something out",
    "pit.femtocraft.adds.supple": "Supple edge: lasts twice as long",
    "pit.femtocraft.adds.swift": "Swift edge: digs half as fast again",
    "pit.femtocraft.adds.crystalline": "Crystalline edge: mines what diamond does",
    "pit.femtocraft.say.empty": "Empty. Hold a lattice piece to put it here",
    "pit.femtocraft.say.put": "Use to put a %s here",
    "pit.femtocraft.say.take": "Use to take it out",
    "pit.femtocraft.say.needs": "Empty: takes %s %s",
    "pit.femtocraft.say.chance.item": "About to shatter!",
    "pit.femtocraft.say.chance.end": "Almost done",
    "pit.femtocraft.say.chance.press": "Press down what rose: %s left",
    "pit.femtocraft.say.starved": "Waiting for %s: none nearby",
    "pit.femtocraft.say.lacking": "Not enough in reach: %s (%s / %s)",
    "pit.femtocraft.say.nanites": "%s nanites",
    "pit.femtocraft.say.takes": "Also takes %s %s",
    "pit.femtocraft.say.press": "Use to press it down!",
    "pit.femtocraft.say.no_head": "Needs a Lattice Gantry with a Lattice Head: use them on the pit",
    "pit.femtocraft.say.push": "Pressure %s, safe up to %s",
    "pit.femtocraft.say.strain": "More than the pit holds: anything can go wrong",
    "pit.femtocraft.say.last": "Nothing left to lose but the %s",
    "pit.femtocraft.say.scroll": "Scroll to change the pressure",
    "pit.femtocraft.say.stop": "Use to stop here and keep what is locked in: %s",
    "pit.femtocraft.say.pressure": "Pressure %s, needs %s",
    "pit.femtocraft.say.pressure.range": "Pressure %s, needs %s to %s",
    "pit.femtocraft.say.too_much": "Too much pressure: lose some on the way here",
    "pit.femtocraft.say.holds": "Pressure %s",
    "pit.femtocraft.say.leaks": "Pressure %s, leaks %s here",
    "pit.femtocraft.say.slot": "Catalyst slot: takes a %s",
    "pit.femtocraft.say.slot_empty": "Empty",
    "pit.femtocraft.say.slot_waits": "The catalyst slot is not awake yet",
    "pit.femtocraft.say.inclusion": "Inclusion",
    "pit.femtocraft.say.inclusion.about": "Stuck. Closes the sides of what touches it",
    "pit.femtocraft.say.crack": "Crack",
    "pit.femtocraft.say.crack.about": "Stuck. Links touching it leak twice as much there",
    "pit.femtocraft.say.awake": "Awake",
    "pit.femtocraft.say.too_little": "Not enough pressure to wake",
    "pit.femtocraft.say.unlinked": "Lead pressure here from the core",
    "pit.femtocraft.say.nothing_awake": "No node with something new is awake yet",
    "pit.femtocraft.say.run": "Use to fill and fuse it: %s of %s nodes awake",
    "pit.femtocraft.say.running": "Fusing: %s / %s",
    "pit.femtocraft.say.clear": "Sneak and use to give it up: fused pieces are lost",
    "tooltip.femtocraft.lattice_piece": "Empty: a lattice pit fills it with %s %s",
    "message.femtocraft.bench.empty": "Lay a pickaxe on it to work on what is inside",
    "message.femtocraft.lattice.unknown": "The nanites cannot find a way in: research Nanite Arts",
    "message.femtocraft.lattice.shattered": "Too much at once: your %s shattered",
    "message.femtocraft.conversion.unknown": "The nanites do not know what to make of this: research Nanite Arts",
    "message.femtocraft.conversion.nanites": "This takes %s Archive nanites, and you carry %s",
    "message.femtocraft.table.not_yours": "This table belongs to another team",
    "message.femtocraft.integration.done": "Integrated: %s",
    "message.femtocraft.integration.slipped": "The integration slipped. The catalysts are gone; your %s is safe",
    "message.femtocraft.integration.ruined": "The integration collapsed and took your %s with it",
    "tooltip.femtocraft.contents.microstructures": "Microstructures: %s / %s",
    "tooltip.femtocraft.capillary_bucket.empty": "Empty: holds %s buckets of a fluid",
    "tooltip.femtocraft.capillary_bucket.holds": "%s: %s / %s buckets",
    "tooltip.femtocraft.capillary_bucket.use": "Use to fill, sneak and use to pour",
    "gui.femtocraft.table.status.empty": "Put something on the table",
    "gui.femtocraft.table.status.useless": "Nothing to be made of this",
    "gui.femtocraft.table.status.no_catalysts": "Needs catalysts on stands nearby",
    "gui.femtocraft.table.status.no_microstructures": "Needs microstructures in vessels or drawers nearby",
    "gui.femtocraft.table.status.no_nanites": "Needs nanites from you or a hive nearby",
    "gui.femtocraft.table.status.no_power": "Needs power from a crystal mount",
    "gui.femtocraft.table.status.ready": "Ready",
    "gui.femtocraft.table.start": "Start",
    "gui.femtocraft.table.start.tip": "The table spends what it needs as it goes, and waits when something runs short",
    "gui.femtocraft.table.stop": "Stop",
    "gui.femtocraft.table.next.tip": "Something else that can be made of this item",
    "gui.femtocraft.table.power": "Power",
    "gui.femtocraft.table.nanites": "%s nanites",
    "gui.femtocraft.table.risk.none": "Steady: it cannot fail",
    "gui.femtocraft.table.risk": "%s%% to fail, %s%% to lose the item",
    "gui.femtocraft.table.risk.title": "Instability: %s%%",
    "gui.femtocraft.table.risk.base": "The integration itself: +%s",
    "gui.femtocraft.table.risk.catalysts": "Other things on stands nearby: +%s",
    "gui.femtocraft.table.risk.weaves": "What is woven into the item already: +%s",
    "gui.femtocraft.table.risk.crystals": "Crystal clusters nearby: -%s (%s of %s)",
    "gui.femtocraft.table.risk.hives": "Your hives nearby: -%s (%s of %s)",
    "gui.femtocraft.table.risk.explain": "A failure uses up the catalysts. A bad one destroys the item too",
    "jei.femtocraft.conversion": "Nanite Touch",
    "jei.femtocraft.conversion.hint": "Sneak and touch: %s Archive nanites",
    "jei.femtocraft.dissolution": "Dismantling Plate",
    "jei.femtocraft.dissolution.creature": "The creature itself, once it falls in",
    "jei.femtocraft.integration": "Integration",
    "jei.femtocraft.integration.cost": "%s power, %s",
    "jei.femtocraft.integration.risk": "Instability %s%%",
    "itemGroup.femtocraft": "Femtocraft",
    "jei.femtocraft.crushing": "Crushing",
    "jei.femtocraft.bonus": "%s%% chance of one more",
    "jei.femtocraft.crystallizing": "Crystallizing",
    "jei.femtocraft.germination": "Germination",
    "jei.femtocraft.nanite_infusion": "Nanite Infusion",
    "jei.femtocraft.nanite_extraction": "Nanite Extraction",
    "jei.femtocraft.count_range": "Yields %s-%s",
    "jei.femtocraft.seconds": "%ss",
    "jei.femtocraft.power": "%s DE",
    "jei.femtocraft.nanite_amount": "%s nanites",
    "jei.femtocraft.nanites_consumed": "Uses %s %s nanites",
    "jei.femtocraft.nanites_produced": "Yields %s %s nanites",
    "item.femtocraft.power_crystal.named": "%s %s",
    "item.femtocraft.power_crystal.type.small": "Small",
    "item.femtocraft.power_crystal.type.medium": "Medium",
    "item.femtocraft.power_crystal.type.large": "Large",
    "tooltip.femtocraft.crystal.type": "Crystal Type: %s",
    "tooltip.femtocraft.crystal.passive": "Passive Gen: %s",
    "tooltip.femtocraft.crystal.transfer": "Transfer Rate: %s",
    "tooltip.femtocraft.power": "Power: %s/%s",
    "gui.femtocraft.power_per_tick": "%s DE/t",
    "gui.femtocraft.power_unit": "DE",
    "gui.femtocraft.power_tab.tab": "Pwr",
    "gui.femtocraft.color.from_crystal": "From crystal",
    "gui.femtocraft.power_tab.title": "Power networks",
    "gui.femtocraft.power_tab.wireless": "Wireless network",
    "gui.femtocraft.power_tab.wired": "Wired network",
    "gui.femtocraft.power_tab.not_connected": "%s: none",
    "gui.femtocraft.power_tab.wireless.blocks": "Crystal mounts",
    "gui.femtocraft.power_tab.wired.blocks": "Conduits",
    "gui.femtocraft.power_tab.members": "Make / store / use",
    "gui.femtocraft.power_tab.produced": "Produced",
    "gui.femtocraft.power_tab.consumed": "Consumed",
    "gui.femtocraft.power_tab.trend": "Storage trend",
    "gui.femtocraft.power_tab.stored": "Stored",
    "gui.femtocraft.power_tab.stored_value": "%s / %s DE",
    "femtocraft.subtitle.shiftsound": "Nanites shift",
    "femtocraft.subtitle.crystalbreak": "Crystal shatters",
    "femtocraft.subtitle.riftloop": "Rift hums",
    "fluid.femtocraft.gritty_slurry": "Gritty Slurry",
    "multiblock.femtocraft.germination_chamber": "Germination Chamber",
    "multiblock.femtocraft.integration_bench": "Integration Bench",
    "multiblock.femtocraft.lattice_pit": "Lattice Pit",
    "multiblock.femtocraft.crystal_focusing_chamber": "Crystal Focusing Chamber",
    "multiblock.femtocraft.item_vault": "Item Vault",
    "multiblock.femtocraft.fluid_reservoir": "Fluid Reservoir",
    "multiblock.femtocraft.nanite_vault": "Nanite Vault",
    "multiblock.femtocraft.nano_cube": "Nano Cube",
    "multiblock.femtocraft.mining_rig": "Mining Rig",
    "multiblock.femtocraft.field_tender": "Field Tender",
    "gui.femtocraft.field_tender.tab": "Field",
    "gui.femtocraft.field_tender.title": "The field",
    "gui.femtocraft.field_tender.size": "%s by %s plots",
    "gui.femtocraft.field_tender.size.tip": "How much land around it is its field. Click to change",
    "gui.femtocraft.field_tender.tends_on": "Helps crops grow",
    "gui.femtocraft.field_tender.tends_off": "Only harvests",
    "gui.femtocraft.field_tender.tends.tip": "Between harvests its nanites help crops to grow, which takes power and nanites. It always harvests and plants",
    "gui.femtocraft.field_tender.zone_on": "Field marked",
    "gui.femtocraft.field_tender.zone_off": "Field not marked",
    "gui.femtocraft.field_tender.zone.tip": "Marks the field with a glow stick at each corner and beams between them, for everybody near",
    "gui.femtocraft.field_tender.north": "N",
    "gui.femtocraft.field_tender.map": "The seed slots are a map of the field with north at the top. Each plants its ninth of it; an empty one leaves that part as it is, and what grows there is still harvested and replanted",
    "gui.femtocraft.field_tender.harvested": "Harvests: %s",
    "gui.femtocraft.field_tender.full": "No room",
    "gui.femtocraft.field_tender.full.tip": "The harvest does not fit: empty it, or connect a chest or conduit",
    "gui.femtocraft.field_tender.idle": "Nothing to do",
    "gui.femtocraft.field_tender.idle.tip": "Nothing grows in the field that it can tend. Put seeds in the slots on the left: they need soil at about the height of its foot, and light",
    "gui.femtocraft.power_cube.stored": "%s / %s DE",
    "gui.femtocraft.power_cube.rate": "Up to %s DE/t",
    "gui.femtocraft.power_gate.to_wireless": "Wired to wireless",
    "gui.femtocraft.power_gate.to_wired": "Wireless to wired",
    "block.femtocraft.power_pedestal.tooltip": "Sends wired power into the wireless network",
    "block.femtocraft.power_pedestal.tooltip.conduits": "Conduits attach to its top and bottom",
    "block.femtocraft.power_sink.tooltip": "Draws wireless power into the wired network",
    "block.femtocraft.power_sink.tooltip.conduits": "Conduits attach to its bottom",
    "block.femtocraft.orbital_equalizer.tooltip": "Evens out wired and wireless power, keeping itself half charged",
    "block.femtocraft.orbital_equalizer.tooltip.conduits": "Conduits attach to every side",
    "gui.femtocraft.orbital_equalizer.to_wired": "Wireless to wired: %s DE/t",
    "gui.femtocraft.orbital_equalizer.to_wireless": "Wired to wireless: %s DE/t",
    "gui.femtocraft.orbital_equalizer.balanced": "Balanced",
    "tooltip.femtocraft.contents.power": "Power: %s / %s DE",
    "multiblock.femtocraft.archive": "Archive",
    "archive.femtocraft.contact.title": "WE ARE THE ARCHIVE",
    # AI-DESIGN: flavour-text
    "archive.femtocraft.contact": "Something old and broken settles behind your eyes. It hums, and the dust it brought hums with it.",
    "archive.femtocraft.researched": "The Archive remembers: %s",
    "archive.femtocraft.team_changed": "Your Archives (%s) now research for %s.",
    "gui.femtocraft.research.focus": "Focus: %s",
    "gui.femtocraft.research.drop": "Click to drop from the queue",
    "gui.femtocraft.research.drop.also": "Also drops, as they need it:",
    "gui.femtocraft.research.clear": "Clear",
    "gui.femtocraft.research.clear.tooltip": "Drop everything from your team's queue",
    "gui.femtocraft.research.nothing_queued": "Nothing queued. Click a technology to queue it, right-click to remove.",
    "gui.femtocraft.research.blocked": "Nothing queued can be researched yet.",
    "gui.femtocraft.research.archives": "Archives: %s",
    "gui.femtocraft.research.more": "  and %s more",
    "gui.femtocraft.archive.this": "This Archive: %s",
    "gui.femtocraft.archive.status.idle": "Idle",
    "gui.femtocraft.archive.status.researching": "Researching",
    "gui.femtocraft.archive.status.no_host": "Needs a nanite host nearby or computation",
    "gui.femtocraft.archive.status.needs_items": "Waiting for items: offer them from the Archive or Codex",
    "gui.femtocraft.research.offer": "Offer items",
    "gui.femtocraft.research.offer.tooltip": "Hand in the items the focus still needs from your inventory",
    "gui.femtocraft.archive.host": "Your Archive nanites: %s / %s",
    "gui.femtocraft.archive.not_host": "You are not a nanite host. Touch a crystal cluster.",
    "hud.femtocraft.host.nanites": "Archive nanites %s / %s",
    "hud.femtocraft.host.regrowing": "Regrowing",
    "hud.femtocraft.host.hungry": "Too hungry to regrow",
    "tooltip.femtocraft.none": "none",
    "gui.femtocraft.conduit.mode": "Mode",
    "gui.femtocraft.conduit.interface": "Side",
    "gui.femtocraft.conduit.mode.tip": "Cycle the selected chip between pulling in and pushing out (shift: backwards)",
    "gui.femtocraft.conduit.interface.tip": "Cycle which face of the neighbouring block the selected chip uses (shift: backwards)",
    "gui.femtocraft.conduit.chips.tab": "Chips",
    "gui.femtocraft.conduit.chips.title": "Configure chips",
    "gui.femtocraft.conduit.chips.none": "Click a chip to configure it",
    "gui.femtocraft.conduit.chips.settings": "Face %s: %s, via %s side",
    "key.category.femtocraft.femtocraft": "Femtocraft",
    "key.femtocraft.host": "Nanite host",
    "key.femtocraft.turn_multiblock": "Turn multiblock to place",
    "message.femtocraft.multiblock.north": "%s: facing north",
    "message.femtocraft.multiblock.east": "%s: facing east",
    "message.femtocraft.multiblock.south": "%s: facing south",
    "message.femtocraft.multiblock.west": "%s: facing west",
    "message.femtocraft.multiblock.no_front": "%s looks the same from every side",
    "tooltip.femtocraft.multiblock.turn": "Faces you when placed; press %s to turn it",
    "gui.femtocraft.host.title": "Nanite Host",
    "gui.femtocraft.host.points": "Talent points: %s / %s",
    "gui.femtocraft.host.integrate": "Integrate",
    "gui.femtocraft.host.integrate.tip": "Unlock the selected talent in this strain. Your body and the machines you feed use it at once",
    "gui.femtocraft.host.reset": "Reset",
    "gui.femtocraft.host.reset.tip": "Forget every talent of this archetype and get its points back",
    "gui.femtocraft.host.not_host": "You are not a nanite host. Touch a crystal cluster with a bare hand to let the Archive in.",
    "gui.femtocraft.host.not_host.short": "not a host",
    "gui.femtocraft.host.excludes": "Only one of this and:",
    "gui.femtocraft.host.excluded": "Ruled out by %s",
    "gui.femtocraft.host.hive_only": "A hive grows this by itself, once your team has these aspects. Nothing to click",
    "gui.femtocraft.host.hive_only.short": "Grown by hives",
    "gui.femtocraft.host.taught": "A hive learns this by itself, from studying something rare. Nothing to click",
    "gui.femtocraft.host.tab.count": "%s of %s talents unlocked",
    "gui.femtocraft.host.effect": "%s %s",
    "gui.femtocraft.host.unlocked": "Unlocked",
    "gui.femtocraft.host.cost": "Cost: %s (you have %s)",
    "gui.femtocraft.host.cost.short": "Cost: %s",
    "gui.femtocraft.host.requires": "Requires:",
    "gui.femtocraft.host.nanites.tab": "Nanites",
    "gui.femtocraft.host.nanites.title": "Nanites carried",
    "gui.femtocraft.host.nanites.tank": "Tank: %s / %s",
    "gui.femtocraft.host.nanites.none": "None",
    "gui.femtocraft.host.nanites.more": "and %s more kinds",
    "gui.femtocraft.host.body.tab": "Body",
    "gui.femtocraft.host.body.title": "Host body",
    "gui.femtocraft.host.body.archive": "Archive nanites",
    "gui.femtocraft.host.body.regen": "Breeds one every",
    "gui.femtocraft.host.body.seconds": "%s s",
    "gui.femtocraft.host.body.hunger": "Food per nanite",
    "gui.femtocraft.host.body.reach": "Reach for machines",
    "gui.femtocraft.host.body.tank": "Tank capacity",
    "gui.femtocraft.host.body.research": "Research per nanite",
    "gui.femtocraft.host.body.research_rate": "Research speed",
    "gui.femtocraft.chip.face": "In the conduit's %s face",
    "tooltip.femtocraft.chip.item": "Buffer: %s",
    "tooltip.femtocraft.chip.flops": "Flops: %s/%s",
    "tooltip.femtocraft.chip.channel": "Channel: %s",
    "tooltip.femtocraft.chip.mode": "Mode: %s",
    "tooltip.femtocraft.chip.filter": "Allows %s:",
    "tooltip.femtocraft.chip.filter.deny": "Keeps out %s:",
    "tooltip.femtocraft.chip.interface": "Interface: %s",
    "tooltip.femtocraft.frame.type": "Frame: %s",
    "tooltip.femtocraft.wrench": "Sneak and use on a machine to break it at once",
    "tooltip.femtocraft.packed.size": "Builds a %sx%sx%s machine where placed",
    "tooltip.femtocraft.frame.selected": "Selected: %s",
    "tooltip.femtocraft.frame.needs": "Needs:",
    "tooltip.femtocraft.frame.needs.frames": "  %s frames",
    "tooltip.femtocraft.frame.needs.item": "  %s × %s",
    "gui.femtocraft.frame.needs_nothing": "Needs nothing more",
    "gui.femtocraft.frame.held": "In the frame: %s / %s",
    "tooltip.femtocraft.configurator.mode": "Interaction: %s",
    "tooltip.femtocraft.configurator.item": "Items",
    "tooltip.femtocraft.configurator.fluid": "Fluids",
    "tooltip.femtocraft.configurator.nanite": "Nanites",
    "gui.femtocraft.multiblock_selection": "Select Multiblock",
    "gui.femtocraft.multiblock_selection.size": "%s×%s×%s, %s frames",
    "gui.femtocraft.constructing": "Constructing...",
    "gui.femtocraft.nanite.fill": "Fill",
    "gui.femtocraft.nanite.drain": "Drain",
    "gui.femtocraft.nanite.tank": "Nanites: %s/%s",
    "gui.femtocraft.nanite.player": "Yours: %s",
    "gui.femtocraft.nanite_vault.nanites": "%s: %s",
    "gui.femtocraft.conduit.filter.set": "Click holding an item (item chips) a filled bucket (fluid chips) or a filled cartridge (microstructure chips) to list it, empty-handed to clear",
    "gui.femtocraft.reservoir.lock": "Lock",
    "gui.femtocraft.reservoir.unlock": "Unlock",
    "gui.femtocraft.reservoir.lock.tip": "Lock this tank to its fluid, so it takes nothing else (hold a filled bucket to lock an empty tank)",
    "gui.femtocraft.reservoir.unlock.tip": "Let this tank take any fluid once it is empty",
    "gui.femtocraft.reservoir.locked": "Locked to %s",
    "gui.femtocraft.reservoir.unlocked": "Takes any fluid",
    "gui.femtocraft.reservoir.linked": "%s tanks linked as one",
    "gui.femtocraft.reservoir.link": "Link tanks %s and %s into one",
    "gui.femtocraft.reservoir.unlink": "Split tanks %s and %s apart",
    "gui.femtocraft.reservoir.link.blocked": "Tanks %s and %s hold different fluids or locks",
    "gui.femtocraft.nanite_vault.more": "... and %s more kinds",
    "entity.femtocraft.nano_lash": "Nano Lash",
    "tooltip.femtocraft.contents.nanites": "Nanites: %s / %s",
    "tooltip.femtocraft.processor.flops": "%s FLOPS/t",
    "tooltip.femtocraft.processor.power": "%s DE per FLOP",
    "gui.femtocraft.mainframe.flops": "FLOPS: %s/t",
    "gui.femtocraft.autocrafter.set": "Set",
    "gui.femtocraft.autocrafter.set.tooltip": "Set recipe: writes the grid's recipe onto the blank template (click grid slots with items to choose it; nothing is taken). Real items in the grid count before ghosts and stay as the first craft.",
    "gui.femtocraft.autocrafter.clear": "Clear",
    "gui.femtocraft.autocrafter.clear.tooltip": "Clear recipe: blanks the template and hands the buffered items back.",
    "gui.femtocraft.autocrafter.flops": "FLOPS: %s/%s for the next craft",
    "tooltip.femtocraft.crafting_template.blank": "Blank: set a recipe in an autocrafter",
    "tooltip.femtocraft.crafting_template.crafts": "Crafts %sx %s",
    "tooltip.femtocraft.crafting_template.needs": "%sx %s",
    "gui.femtocraft.mainframe.capacity": "Max: %s/t",
    "gui.femtocraft.mainframe.temperature": "Heat: %s °C",
    "gui.femtocraft.mainframe.ambient": "Ambient: %s °C",
    "gui.femtocraft.mainframe.throttle": "Slows from %s °C, stops at %s °C",
    "gui.femtocraft.archive.computed": "Computed points waiting: %s",
    "gui.femtocraft.cryo.coils": "Coils: %s / %s",
    "gui.femtocraft.atmospheric.coils": "Coils: %s / %s",
    "gui.femtocraft.atmospheric.capped": "Capped by a capacitor",
    "gui.femtocraft.atmospheric.uncapped": "No capacitor on top",
    "gui.femtocraft.atmospheric.strikes": "Lightning strikes: %s",
    # AI-DESIGN: flavour-text
    "gui.femtocraft.atmospheric.horned": "Horned, poles in reach: %s",
    "gui.femtocraft.atmospheric.strikes_arcs": "Strikes: %s, arcs: %s",
    "message.femtocraft.needs_research": "Your team has not researched %s",
    "tooltip.femtocraft.arcing_horn.use": "On a capacitor: arcs with another horn within %s blocks",
    "tooltip.femtocraft.needs_research": "Needs research: %s",
    "gui.femtocraft.machine.no": "No %s",
    "gui.femtocraft.machine.nanites": "%s nanites",
    "gui.femtocraft.machine.no_nanites": "A hive beside it can push them in, or carry some from a hive yourself",
    "gui.femtocraft.machine.no_microstructures": "Keep some in a vessel, or in drawers with a port, within %s blocks",
    "gui.femtocraft.machine.no_water": "%s mB for each ore: pipe it in, or use a bucket on the machine",
    "gui.femtocraft.cryo.generation": "Generating %s DE/t",
    "tooltip.femtocraft.hive_core_shell": "Archive nanites: %s / %s",
    "tooltip.femtocraft.hive_core_shell.use": "Put it in a hive: it draws on a nanite host nearby",
    "tooltip.femtocraft.hive_core.kind": "%s core %s",
    "tooltip.femtocraft.hive_core.archive": "Place it in a hive to found a strain",
    "tooltip.femtocraft.hive_core.talent": "  %s",
    "tooltip.femtocraft.hive_core.studied": "Subjects studied: %s",
    "message.femtocraft.hive.not_yours": "This hive belongs to another team",
    "message.femtocraft.hive.discovered": "Your hive has studied something new: %s (%s)",
    "message.femtocraft.hive.founded": "Your hive has taken its shape: a %s core",
    "message.femtocraft.hive.learned": "Your hive has learned a talent: %s",
    "gui.femtocraft.hive.core": "%s core %s",
    "message.femtocraft.hive.restless": "Your %s hive at %s is restless: it will swarm soon and gain a talent",
    "message.femtocraft.hive.swarmed.new_stays": "Your %1$s hive at %2$s has swarmed. A new core with %3$s has taken it over, and the old one hangs at %4$s. Catch it within %5$s minutes to keep it",
    "message.femtocraft.hive.swarmed.old_stays": "Your %1$s hive at %2$s has swarmed. The old core kept it, and a new one with %3$s hangs at %4$s. Catch it within %5$s minutes to keep it",
    "message.femtocraft.swarm.not_host": "The swarm slips through your fingers: only a nanite host can catch it",
    "message.femtocraft.swarm.caught": "Caught a %s core %s. Put it in a hive before it dies",
    "tooltip.femtocraft.hive_core.loose": "Dies in %s unless you put it in a hive",
    "tooltip.femtocraft.hive_core.dead": "It has died",
    "tooltip.femtocraft.hive_core.eat": "Hold use to eat it, which destroys it",
    "hud.femtocraft.hive_core.eating": "You are DESTROYING this %s core %s",
    "hud.femtocraft.hive_core.eating.keep": "Let go to keep it",
    "message.femtocraft.hive_core.not_host": "Only a nanite host can eat a hive core",
    "message.femtocraft.hive_core.eaten": "You ate the %s core %s. Only its shell is left",
    "message.femtocraft.hive_core.eaten.nanites": "You ate the %s core %s: %s Archive nanites come back to you",
    "gui.femtocraft.hive.restless": "restless",
    "gui.femtocraft.hive.restless.tip": "Your team's aspects can carry another talent, so this hive will swarm within minutes. A copy of its core gains one of these, and one of the two cores is pushed out for you to catch:",
    "gui.femtocraft.hive.loose": "swarm %s",
    "gui.femtocraft.hive.loose.tip": "A core hangs near this hive. Catch it with a click before its time runs out, and put it in a hive of its own. This hive will not swarm again until it is caught or gone",
    "gui.femtocraft.hive.no_core": "No core",
    "gui.femtocraft.hive.status.empty": "Needs a hive core",
    "gui.femtocraft.hive.status.unclaimed": "Unclaimed: use the hive",
    "gui.femtocraft.hive.status.searching": "Looking around...",
    "gui.femtocraft.hive.status.studying": "Studying: %s",
    "gui.femtocraft.hive.status.nothing": "Nothing to study nearby",
    "gui.femtocraft.hive.status.all_studied": "Studied everything nearby",
    "gui.femtocraft.hive.status.saving": "Saving nanites to study: %s/%s",
    "gui.femtocraft.hive.status.locked": "What is nearby needs research",
    "gui.femtocraft.hive.shell": "Core shell %s / %s",
    "gui.femtocraft.hive.status.filling": "Drawing Archive nanites",
    "gui.femtocraft.hive.status.no_host": "Needs a host with Archive nanites",
    "gui.femtocraft.hive.status.no_nanites": "Needs %s nanites: %s",
    "gui.femtocraft.hive.fed": "Archive nanites from %s",
    "gui.femtocraft.hive.fed.none": "Runs on a nearby host's Archive nanites",
    "gui.femtocraft.hive.eats": "Eats %s",
    "gui.femtocraft.hive.needs": "Needs %s",
    "gui.femtocraft.hive.power": "Power %s/%s",
    "gui.femtocraft.hive.food.growth": "plants",
    "gui.femtocraft.hive.food.growth.tip": "Growth nanites are made of growing things: seeds, saplings, leaves, flowers and crops, and best of all whole bales and blocks",
    "gui.femtocraft.hive.food.fauna": "meat, hide",
    "gui.femtocraft.hive.food.fauna.tip": "Fauna nanites are made of animals: feathers, eggs, bones, hide, wool, fish and meat",
    "gui.femtocraft.hive.food.industry": "metal",
    "gui.femtocraft.hive.food.industry.tip": "Industry nanites are made of metal: nuggets, raw ore and ingots",
    "gui.femtocraft.hive.food.energy.tip": "Energy nanites are made of power. The hive draws it from a crystal mount in range",
    "gui.femtocraft.talents.key.have": "Has",
    "gui.femtocraft.talents.key.choose": "Click to choose",
    "gui.femtocraft.talents.key.locked": "Locked",
    "gui.femtocraft.talents.key.grows": "Gained by itself",
    "gui.femtocraft.talents.key.swarm": "This swarm",
    "gui.femtocraft.talents.key.taught": "Rare finds",
    "gui.femtocraft.hive.nanites": "%s %s/%s",
    "gui.femtocraft.hive.bred": "Bred %s/%s",
    "gui.femtocraft.hive.bred.kind": "%s nanites: %s",
    "gui.femtocraft.hive.next_nanite": "Next nanite: %s%%",
    "gui.femtocraft.hive.bred.tip": "A hive breeds nanites of its core's kind",
    "message.femtocraft.hive.taken": "+%s %s nanites",
    "gui.femtocraft.hive.take": "Take",
    "gui.femtocraft.hive.take.tip": "Take up to 10 of the bred nanites, shown at the left, into your body",
    "gui.femtocraft.hive.founding": "An Archive core becomes the kind of the first thing it studies. Click a kind to block it:",
    "gui.femtocraft.hive.founding.blocked": "%s (blocked)",
    "gui.femtocraft.hive.founding.block": "Click so that this hive never becomes %s",
    "gui.femtocraft.hive.founding.allow": "Click to let this hive become %s again",
    "gui.femtocraft.hive.status.blocked": "All that is nearby is blocked",
    "gui.femtocraft.hive.status.study_off": "Told not to study",
    "gui.femtocraft.hive.status.feed_off": "Told not to feed",
    "gui.femtocraft.hive.not_feeding": "Not feeding",
    "gui.femtocraft.hive.studies.on": "Study: on",
    "gui.femtocraft.hive.studies.off": "Study: off",
    "gui.femtocraft.hive.studies.tip": "Whether this hive looks for things to study. Off, a study under way waits",
    "gui.femtocraft.hive.feeds.on": "Feed: on",
    "gui.femtocraft.hive.feeds.off": "Feed: off",
    "gui.femtocraft.hive.feeds.tip": "Whether this hive feeds. Off, it takes no Archive nanites from you, and no food or power to breed from",
    "gui.femtocraft.hive.skip": "Skip",
    "gui.femtocraft.hive.skip.tip": "Stop studying this and leave it alone from now on. Undo it in the Skipped tab",
    "gui.femtocraft.hive.skipped.tab": "Skip",
    "gui.femtocraft.hive.skipped.title": "Skipped",
    "gui.femtocraft.hive.skipped.none": "Nothing. Skip what the hive is studying and it looks for something else",
    "gui.femtocraft.hive.skipped.allow": "Click to let this hive study %s again",
    "gui.femtocraft.hive.founding.open": "%s",
    "gui.femtocraft.hive.founding.locked": "%s (research %s)",
    "gui.femtocraft.hive.talent.held": "This core has it",
    "gui.femtocraft.hive.talent.coming": "The coming swarm may bring it",
    "gui.femtocraft.hive.talent.choose": "The coming swarm may bring it. Click to make sure it does",
    "gui.femtocraft.hive.talent.chosen": "The coming swarm will bring it. Click to leave it to chance",
    "gui.femtocraft.hive.talent.within_reach": "Your team's aspects can carry it: the next swarm may bring it",
    "gui.femtocraft.hive.aspects.tab": "Asp",
    "gui.femtocraft.hive.aspects.title": "Aspects used",
    "gui.femtocraft.hive.aspects.none": "Nothing discovered yet",
    "gui.femtocraft.hive.machines.tab": "Mach",
    "gui.femtocraft.hive.machines.title": "Linked machines",
    "gui.femtocraft.hive.machines.supported": "Supported",
    "gui.femtocraft.hive.machines.empty": "None. A machine in range that holds nanites of this hive's kind links by itself, or pick this hive in the machine's Hive tab",
    "gui.femtocraft.hive.machines.unloaded": "A machine far away",
    "gui.femtocraft.hive.machines.unsupported": "Gets nothing from this hive now: it supports no more machines, or no longer reaches this one",
    "gui.femtocraft.machine_hive.tab": "Hive",
    "gui.femtocraft.machine_hive.title": "Hive",
    "gui.femtocraft.machine_hive.nanites": "%s nanites %s/%s",
    "gui.femtocraft.machine_hive.give": "Give",
    "gui.femtocraft.machine_hive.give.tip": "Put up to %s of the nanites you carry in. This machine works without any, but faster with them",
    "gui.femtocraft.machine_hive.take": "Take",
    "gui.femtocraft.machine_hive.take.tip": "Take up to %s of its nanites into your body",
    "gui.femtocraft.machine_hive.carried": "You carry",
    "gui.femtocraft.machine_hive.speed": "Speed with nanites",
    "gui.femtocraft.machine_hive.lasts": "One nanite lasts",
    "gui.femtocraft.machine_hive.seconds": "%s s of work",
    "gui.femtocraft.machine_hive.state.linked": "Linked to a hive",
    "gui.femtocraft.machine_hive.state.none": "Not linked to a hive",
    "gui.femtocraft.machine_hive.state.off": "Told to use no hive",
    "gui.femtocraft.machine_hive.state.full": "Its hive is full",
    "gui.femtocraft.machine_hive.state.far": "Its hive is out of range",
    "gui.femtocraft.machine_hive.state.no_core": "Its hive has no such core",
    "gui.femtocraft.machine_hive.automatic": "Automatic",
    "gui.femtocraft.machine_hive.automatic.tip": "Once it has nanites, it links to the nearest hive with room, and to another if that one stops working",
    "gui.femtocraft.machine_hive.none": "No hive",
    "gui.femtocraft.machine_hive.none.tip": "Use nanites without a hive's talents, and leave its place to another machine",
    "gui.femtocraft.machine_hive.source.tip": "Click to use this hive's talents. It supports %s of %s machines",
    "gui.femtocraft.machine_hive.source.full": "Full: it supports %s of %s machines",
    "gui.femtocraft.hive.stats.tab": "Stats",
    "gui.femtocraft.hive.stats.title": "This hive",
}

TAGS = {
    # AI-DESIGN: arts-grid
    ("item", NS, "takes_machine_core"): [f"{NS}:core_housing", f"{NS}:machine_core"],
    ("item", NS, "takes_mining_head"): [f"{NS}:mining_head_blank", f"{NS}:mining_head"],
    # Ores that mining rigs leave alone (industry/MiningRig.kt).
    ("block", NS, "mining_rig_spares"): [],
    # What field tenders know besides crops and stems (industry/Farming.kt, docs/COMPAT.md).
    ("block", NS, "tender_crops"): ["minecraft:nether_wart", "minecraft:cocoa", "minecraft:sweet_berry_bush"],
    ("block", NS, "tender_stalks"): ["minecraft:sugar_cane", "minecraft:cactus", "minecraft:bamboo"],
    ("block", NS, "tender_grown"): ["minecraft:torchflower"],
    ("block", NS, "tender_tills"): ["minecraft:dirt", "minecraft:grass_block"],
    ("block", NS, "tender_spares"): [],
    ("item", NS, "takes_cutting_edge"): ["minecraft:iron_pickaxe", f"{NS}:cutting_edge"],
    ("item", "minecraft", "pickaxes"): [f"{NS}:cutting_edge"],
    # (registry, namespace, path): values
    # What steadies an integration table nearby (arts/IntegrationTable.kt).
    ("block", NS, "steadies_integration"): ["minecraft:amethyst_cluster", f"{NS}:crystal_cluster"],
    ("item", NS, "power_crystals"): [f"{NS}:power_crystal"],
    # Empty tags for other mods and packs to fill (docs/COMPAT.md); itszulib's block exists only in dev runs and stands in for
    # another mod's in the game tests.
    ("block", NS, "hive_study/industry"): [{"id": "itszulib:dev_frag_block", "required": False}],
    **{("block", NS, f"hive_study/{a}"): [] for a in ("growth", "fauna", "energy")},
    **{("entity_type", NS, f"hive_study/{a}"): [] for a in ("growth", "fauna", "industry", "energy")},
    # ItszuLib: a sneaking player using one of these on a machine breaks it at once.
    ("item", "itszulib", "wrenches"): [f"{NS}:wrench"],
    # Ore dictionary names (v3 registerOre) become common tags; the demolisher grinds c:ores/<x> into c:dusts/<x>.
    ("item", "c", "dusts/riftiron"): [f"{NS}:riftiron_dust"],
    ("item", "c", "dusts/phasemetal"): [f"{NS}:phasemetal_dust"],
    ("item", "c", "dusts/iron"): [f"{NS}:iron_dust"],
    ("item", "c", "dusts/gold"): [f"{NS}:gold_dust"],
    ("item", "c", "dusts/diamond"): [f"{NS}:diamond_dust"],
    ("item", "c", "dusts/redstonereplacement"): [f"{NS}:redstonereplacement_dust"],
    ("item", "c", "dusts/lapisreplacement"): [f"{NS}:lapisreplacement_dust"],
    ("item", "c", "dusts/diamondreplacement"): [f"{NS}:diamondreplacement_dust"],
    ("item", "c", "dusts"): [f"#c:dusts/{x}" for x in ["riftiron", "phasemetal", "redstonereplacement", "lapisreplacement", "diamondreplacement"]],
    # What the crystallizer grows from c:ores/<x>, three of them, and the demolisher grinds into a dust each.
    **{("item", NS, f"ore_crystals/{x}"): [f"{NS}:{x}_ore_crystal"] for x in ("iron", "gold", "riftiron", "phasemetal")},
    ("item", "c", "ingots/riftiron_devoid"): [f"{NS}:riftiron_ingot_devoid"],
    ("item", "c", "ingots/riftiron_activated"): [f"{NS}:riftiron_ingot_activated"],
    ("item", "c", "ingots/phasemetal_devoid"): [f"{NS}:phasemetal_ingot_devoid"],
    ("item", "c", "ingots/phasemetal_activated"): [f"{NS}:phasemetal_ingot_activated"],
    ("item", "c", "ores/riftiron"): [f"{NS}:riftiron"],
    ("item", "c", "ores/phasemetal"): [f"{NS}:phasemetal"],
    ("item", "c", "ores/nanoweave"): [f"{NS}:nanoweave"],
    ("item", "c", "ores/redstonereplacement"): [f"{NS}:redstonereplacement"],
    ("item", "c", "ores/lapisreplacement"): [f"{NS}:lapisreplacement"],
    ("item", "c", "ores/diamondreplacement"): [f"{NS}:diamondreplacement"],
    ("block", "c", "ores/riftiron"): [f"{NS}:riftiron"],
    ("block", "c", "ores/phasemetal"): [f"{NS}:phasemetal"],
    ("block", "c", "ores/nanoweave"): [f"{NS}:nanoweave"],
    ("block", "c", "ores/redstonereplacement"): [f"{NS}:redstonereplacement"],
    ("block", "c", "ores/lapisreplacement"): [f"{NS}:lapisreplacement"],
    ("block", "c", "ores/diamondreplacement"): [f"{NS}:diamondreplacement"],
    # v3 registered cyberwood as logWood and cyberleaf as treeLeaves; substrate sustained plains and beach plants.
    ("block", "minecraft", "logs"): [f"{NS}:cyberwood"],
    ("item", "minecraft", "logs"): [f"{NS}:cyberwood"],
    ("block", "minecraft", "leaves"): [f"{NS}:cyberleaves"],
    ("item", "minecraft", "leaves"): [f"{NS}:cyberleaves"],
    ("block", "minecraft", "supports_vegetation"): [f"{NS}:substrate"],
    ("block", "minecraft", "supports_sugar_cane"): [f"{NS}:substrate"],
}


def shaped(pattern, key, result, count=1):
    return {"type": "minecraft:crafting_shaped", "category": "misc", "pattern": pattern, "key": key,
            "result": {"id": result, "count": count}}


def shapeless(ingredients, result, count=1):
    return {"type": "minecraft:crafting_shapeless", "category": "misc", "ingredients": ingredients,
            "result": {"id": result, "count": count}}


def smelting(ingredient, result, xp=0.1):
    return {"type": "minecraft:smelting", "category": "misc", "ingredient": ingredient, "result": {"id": result},
            "experience": xp, "cookingtime": 200}


# v3's assets/femtocraft/recipes/*.json and FemtoRecipes smelting, translated to 26.1 ids and recipe formats.
RECIPES = {
    # AI-DESIGN: recipes
    "wrench": shaped(["I I", " I ", " I "], {"I": "minecraft:iron_ingot"}, f"{NS}:wrench"),
    # FemtoRecipes.addSmeltingRecipes (dusts; the ore blocks are added with the cyber area)
    "smelting/riftiron_ingot_from_dust": smelting(f"{NS}:riftiron_dust", f"{NS}:riftiron_ingot_devoid"),
    "smelting/phasemetal_ingot_from_dust": smelting(f"{NS}:phasemetal_dust", f"{NS}:phasemetal_ingot_devoid"),
    "smelting/iron_ingot_from_dust": smelting(f"{NS}:iron_dust", "minecraft:iron_ingot"),
    "smelting/gold_ingot_from_dust": smelting(f"{NS}:gold_dust", "minecraft:gold_ingot"),
    "smelting/riftiron_ingot_from_ore": smelting(f"{NS}:riftiron", f"{NS}:riftiron_ingot_devoid"),
    "smelting/phasemetal_ingot_from_ore": smelting(f"{NS}:phasemetal", f"{NS}:phasemetal_ingot_devoid"),
    # v3 crafting recipes
    # AI-DESIGN: arts-content
    "dismantling_plate": shaped(["A A", "III"], {"A": "minecraft:amethyst_shard", "I": "minecraft:iron_ingot"}, f"{NS}:dismantling_plate"),
    "microstructure_vessel": shapeless(["minecraft:glass_bottle", "minecraft:amethyst_shard"], f"{NS}:microstructure_vessel"),
    "microstructure_cartridge": shaped(["I", "G", "I"], {"I": "minecraft:iron_ingot", "G": "minecraft:glass_bottle"}, f"{NS}:microstructure_cartridge", 2),
    "microstructure_drawers": shaped(["IBI", "BAB", "IBI"], {"I": "minecraft:iron_ingot", "B": "minecraft:glass_bottle", "A": "minecraft:amethyst_shard"}, f"{NS}:microstructure_drawers"),
    "drawer_port": shaped([" A ", "IHI", " A "], {"I": "minecraft:iron_ingot", "H": "minecraft:hopper", "A": "minecraft:amethyst_shard"}, f"{NS}:drawer_port"),
    "nanite_port": shaped([" R ", "IHI", " R "], {"I": "minecraft:iron_ingot", "H": "minecraft:hopper", "R": "minecraft:redstone"}, f"{NS}:nanite_port"),
    "lattice_link": shaped(["NCN"], {"N": "minecraft:iron_nugget", "C": "minecraft:copper_ingot"}, f"{NS}:lattice_link", 8),
    "lattice_brace": shaped(["N N", " I ", "N N"], {"N": "minecraft:iron_nugget", "I": "minecraft:iron_ingot"}, f"{NS}:lattice_brace", 8),
    "gel_cell": shaped(["NGN", "G G", "NGN"], {"N": "minecraft:iron_nugget", "G": "minecraft:glass_pane"}, f"{NS}:gel_cell", 4),
    "lattice_channel": shaped(["NCN", "N N", "NCN"], {"N": "minecraft:iron_nugget", "C": "minecraft:copper_ingot"}, f"{NS}:lattice_channel", 4),
    "crystal_seed": shaped([" N ", "NAN", " N "], {"N": "minecraft:iron_nugget", "A": "minecraft:amethyst_shard"}, f"{NS}:crystal_seed", 4),
    # AI-DESIGN: arts-pit-head
    "lattice_head": shaped(["IRI", "IAI", " C "], {"I": "minecraft:iron_ingot", "R": "minecraft:redstone", "A": "minecraft:amethyst_shard", "C": "minecraft:copper_ingot"}, f"{NS}:lattice_head"),
    "lattice_gantry": shaped(["III", "N N", "N N"], {"I": "minecraft:iron_ingot", "N": "minecraft:iron_bars"}, f"{NS}:lattice_gantry"),
    "pressure_clamp": shaped(["III", "PRP", "III"], {"I": "minecraft:iron_block", "P": "minecraft:piston", "R": "minecraft:redstone_block"}, f"{NS}:pressure_clamp"),
    "lattice_pump": shaped(["ICI", "CPC", "ICI"], {"I": "minecraft:iron_ingot", "P": "minecraft:piston", "C": "minecraft:copper_ingot"}, f"{NS}:lattice_pump"),
    "catalyst_stand": shapeless(["minecraft:flower_pot", "minecraft:amethyst_shard"], f"{NS}:catalyst_stand"),
    "integration_table": shaped([" A ", "ACA"], {"A": "minecraft:amethyst_shard", "C": "minecraft:crafting_table"}, f"{NS}:integration_table"),
    "conduit": shaped(["SSS", "CCC", "SSS"], {"C": f"{NS}:nano_channel", "S": f"{NS}:nanoweave_sheet"}, f"{NS}:conduit", 6),
    "crystal_charging_array": shaped(["RMR", "CFC", "RMR"], {"R": f"{NS}:energy_regulator", "C": f"{NS}:basic_circuit", "M": f"{NS}:nanoweave_sheet", "F": f"{NS}:frame"}, f"{NS}:crystal_charging_array"),
    "crystal_heat_exchanger": shaped(["ERE", "CMC", "BFB"], {"R": f"{NS}:energy_regulator", "B": f"{NS}:crystal_battery", "C": f"{NS}:basic_circuit", "M": f"{NS}:frame", "E": f"{NS}:riftiron_ingot_devoid", "F": "minecraft:furnace"}, f"{NS}:crystal_heat_exchanger"),
    "crystal_mount": shaped([" S ", "RFR", "CSC"], {"S": f"{NS}:nanoweave_sheet", "R": f"{NS}:riftiron_ingot_devoid", "F": f"{NS}:frame", "C": f"{NS}:basic_circuit"}, f"{NS}:crystal_mount"),
    "crystal_storage_array": shaped(["BMB", "CFC", "BMB"], {"B": f"{NS}:crystal_battery", "C": f"{NS}:basic_circuit", "M": f"{NS}:nanoweave_sheet", "F": f"{NS}:frame"}, f"{NS}:crystal_storage_array"),
    "demolisher": shaped(["SSS", "CMC", "RPR"], {"S": f"{NS}:nanoweave_sheet", "C": f"{NS}:basic_circuit", "P": "minecraft:piston", "R": f"{NS}:riftiron_ingot_devoid", "M": f"{NS}:frame"}, f"{NS}:demolisher"),
    "nano_furnace": shaped(["SSS", "CMC", "RFR"], {"S": f"{NS}:nanoweave_sheet", "C": f"{NS}:basic_circuit", "F": "minecraft:furnace", "R": f"{NS}:riftiron_ingot_devoid", "M": f"{NS}:frame"}, f"{NS}:nano_furnace"),
    # AI-DESIGN: recipes
    "nanite_infuser": shaped(["SVS", "CMC", "RNR"], {"S": f"{NS}:nanoweave_sheet", "V": f"{NS}:microstructure_vessel", "C": f"{NS}:basic_circuit", "M": f"{NS}:frame", "R": f"{NS}:riftiron_ingot_devoid", "N": f"{NS}:nano_channel"}, f"{NS}:nanite_infuser"),
    "core_housing": shaped(["SRS", "RAR", "SRS"], {"S": f"{NS}:nanoweave_sheet", "R": f"{NS}:riftiron_ingot_activated", "A": "minecraft:amethyst_block"}, f"{NS}:core_housing"),
    "mining_head_blank": shaped(["RMR", "RIR", " R "], {"R": f"{NS}:riftiron_ingot_activated", "M": f"{NS}:nanoweave_sheet", "I": "minecraft:iron_block"}, f"{NS}:mining_head_blank"),
    "crystallizer": shaped(["SWS", "CMC", "RER"], {"S": f"{NS}:nanoweave_sheet", "W": "minecraft:cauldron", "C": f"{NS}:basic_circuit", "M": f"{NS}:frame", "R": f"{NS}:riftiron_ingot_activated", "E": f"{NS}:energy_regulator"}, f"{NS}:crystallizer"),
    "basic_circuit": shaped(["NRN", "SIS"], {"N": f"{NS}:nanoweave_thread", "R": "minecraft:redstone", "S": f"{NS}:substrate", "I": "minecraft:iron_ingot"}, f"{NS}:basic_circuit"),
    "crystal_battery": shaped([" R ", "ICI", "DCD"], {"R": f"{NS}:cyberleaf", "I": "minecraft:iron_ingot", "C": f"{NS}:crackling_dust", "D": f"{NS}:riftiron_ingot_devoid"}, f"{NS}:crystal_battery"),
    "energy_regulator": shaped(["LIL", "ICI", "LIL"], {"L": f"{NS}:cyberleaf", "I": "minecraft:iron_ingot", "C": f"{NS}:crackling_dust"}, f"{NS}:energy_regulator"),
    # AI-DESIGN: recipes
    "atmospheric_charging_base": shaped(["SCS", "IFI", "SRS"], {"S": f"{NS}:nanoweave_sheet", "C": f"{NS}:basic_circuit", "I": "minecraft:iron_ingot", "F": f"{NS}:frame", "R": f"{NS}:energy_regulator"}, f"{NS}:atmospheric_charging_base"),
    "atmospheric_charging_coil": shaped([" I ", "CRC", " I "], {"I": "minecraft:iron_ingot", "C": "minecraft:copper_ingot", "R": "minecraft:redstone"}, f"{NS}:atmospheric_charging_coil", 2),
    "atmospheric_charging_capacitor": shaped(["CRC", "RBR", "CRC"], {"C": "minecraft:copper_ingot", "R": "minecraft:redstone", "B": f"{NS}:crystal_battery"}, f"{NS}:atmospheric_charging_capacitor"),
    "atmospheric_arcing_horn": shaped(["C C", "CRC", " I "], {"C": "minecraft:copper_ingot", "R": f"{NS}:energy_regulator", "I": "minecraft:iron_ingot"}, f"{NS}:atmospheric_arcing_horn"),
    "cryo_endothermal_charging_base": shaped(["SBS", "CFC", "SRS"], {"S": f"{NS}:nanoweave_sheet", "B": f"{NS}:crystal_battery", "C": f"{NS}:basic_circuit", "F": f"{NS}:frame", "R": f"{NS}:energy_regulator"}, f"{NS}:cryo_endothermal_charging_base"),
    "cryo_endothermal_charging_coil": shaped([" I ", "RCR", " I "], {"I": "minecraft:packed_ice", "R": f"{NS}:riftiron_ingot_devoid", "C": f"{NS}:nano_channel"}, f"{NS}:cryo_endothermal_charging_coil", 2),
    "computation_conduit_crystal": shaped(["SSS", "RCR", "SSS"], {"S": f"{NS}:nanoweave_sheet", "R": f"{NS}:redstonereplacement_dust", "C": f"{NS}:basic_circuit"}, f"{NS}:computation_conduit_crystal", 6),
    "micro_logic_core": shaped(["RCR", "CDC", "RCR"], {"R": "minecraft:redstone", "C": f"{NS}:basic_circuit", "D": f"{NS}:crackling_dust"}, f"{NS}:micro_logic_core"),
    "orpheus_processor": shaped(["PMP", "MDM", "PMP"], {"P": f"{NS}:phasemetal_ingot_devoid", "M": f"{NS}:micro_logic_core", "D": f"{NS}:diamond_dust"}, f"{NS}:orpheus_processor"),
    "mainframe": shaped(["SCS", "CFC", "SRS"], {"S": f"{NS}:nanoweave_sheet", "C": f"{NS}:basic_circuit", "F": f"{NS}:frame", "R": f"{NS}:energy_regulator"}, f"{NS}:mainframe"),
    "autocrafter": shaped(["SCS", "TFT", "SRS"], {"S": f"{NS}:nanoweave_sheet", "C": f"{NS}:basic_circuit", "T": "minecraft:crafting_table", "F": f"{NS}:frame", "R": f"{NS}:energy_regulator"}, f"{NS}:autocrafter"),
    "crafting_template": shaped([" P ", "PCP", " P "], {"P": "minecraft:paper", "C": f"{NS}:basic_circuit"}, f"{NS}:crafting_template", 4),
    "archive_interface": shaped(["SDS", "CFC", "SCS"], {"S": f"{NS}:nanoweave_sheet", "D": f"{NS}:crackling_dust", "C": f"{NS}:basic_circuit", "F": f"{NS}:frame"}, f"{NS}:archive_interface"),
    "power_conduit_crystal": shaped(["SSS", "DRD", "SSS"], {"S": f"{NS}:nanoweave_sheet", "D": f"{NS}:crackling_dust", "R": f"{NS}:energy_regulator"}, f"{NS}:power_conduit_crystal", 6),
    # The alpha's pattern (batteries and tempered titanium).
    "power_pedestal": shaped(["SRS", " M ", "SCS"], {"S": f"{NS}:riftiron_ingot_devoid", "R": f"{NS}:energy_regulator", "M": f"{NS}:crystal_mount", "C": f"{NS}:power_conduit_crystal"}, f"{NS}:power_pedestal"),
    "power_sink": shaped(["SMS", "R R", "SCS"], {"S": f"{NS}:riftiron_ingot_devoid", "R": f"{NS}:energy_regulator", "M": f"{NS}:crystal_mount", "C": f"{NS}:power_conduit_crystal"}, f"{NS}:power_sink"),
    "orbital_equalizer": shaped(["PSP", "MLM", "PDP"], {"P": f"{NS}:phasemetal_ingot_devoid", "S": f"{NS}:power_sink", "M": f"{NS}:micro_cube", "L": f"{NS}:micro_logic_core", "D": f"{NS}:power_pedestal"}, f"{NS}:orbital_equalizer"),
    "micro_cube": shaped(["BTB", "TBT", "BTB"], {"B": f"{NS}:crystal_battery", "T": f"{NS}:riftiron_ingot_devoid"}, f"{NS}:micro_cube"),
    "codex": shapeless(["minecraft:book", f"{NS}:crackling_dust"], f"{NS}:codex"),
    "hive_core_shell": shaped([" S ", "NDN", " S "], {"S": f"{NS}:nanoweave_sheet", "N": f"{NS}:nano_channel", "D": f"{NS}:crackling_dust"}, f"{NS}:hive_core_shell"),
    "hive": shaped(["SCS", "NFN", "SCS"], {"S": f"{NS}:nanoweave_sheet", "C": f"{NS}:basic_circuit", "N": f"{NS}:nano_channel", "F": f"{NS}:frame"}, f"{NS}:hive"),
    "frame": shaped(["CIC", "I I", "CIC"], {"C": f"{NS}:substrate", "I": "minecraft:iron_ingot"}, f"{NS}:frame"),
    "logistics_fluid_chip_basic": shaped([" C ", "RBR"], {"R": f"{NS}:lapisreplacement_dust", "C": f"{NS}:nanite_beacon", "B": f"{NS}:basic_circuit"}, f"{NS}:logistics_fluid_chip_basic", 8),
    "logistics_item_chip_basic": shaped([" C ", "RBR"], {"R": f"{NS}:redstonereplacement_dust", "C": f"{NS}:nanite_beacon", "B": f"{NS}:basic_circuit"}, f"{NS}:logistics_item_chip_basic", 8),
    "logistics_nanite_chip_basic": shaped([" C ", "RBR"], {"R": f"{NS}:phasemetal_dust", "C": f"{NS}:nanite_beacon", "B": f"{NS}:basic_circuit"}, f"{NS}:logistics_nanite_chip_basic", 8),
    # The "reset" recipes: a recipe result has no components, so crafting a chip alone clears its connection.
    "logistics_microstructure_chip_basic": shaped([" C ", "RBR"], {"R": "minecraft:amethyst_shard", "C": f"{NS}:microstructure_cartridge", "B": f"{NS}:basic_circuit"}, f"{NS}:logistics_microstructure_chip_basic", 8),
    "logistics_microstructure_chip_basic_reset": shapeless([f"{NS}:logistics_microstructure_chip_basic"], f"{NS}:logistics_microstructure_chip_basic"),
    "logistics_fluid_chip_basic_reset": shapeless([f"{NS}:logistics_fluid_chip_basic"], f"{NS}:logistics_fluid_chip_basic"),
    "logistics_item_chip_basic_reset": shapeless([f"{NS}:logistics_item_chip_basic"], f"{NS}:logistics_item_chip_basic"),
    "logistics_nanite_chip_basic_reset": shapeless([f"{NS}:logistics_nanite_chip_basic"], f"{NS}:logistics_nanite_chip_basic"),
    "nanite_beacon": shaped(["SCS", "RCR", "EDE"], {"S": "minecraft:redstone", "C": f"{NS}:basic_circuit", "R": f"{NS}:riftiron_ingot_devoid", "E": f"{NS}:energy_regulator", "D": f"{NS}:diamond_dust"}, f"{NS}:nanite_beacon", 4),
    "nano_channel": shapeless([f"{NS}:cyberwood"], f"{NS}:nano_channel", 2),
    "nanoweave_sheet": shaped(["TT", "TT"], {"T": f"{NS}:nanoweave_thread"}, f"{NS}:nanoweave_sheet"),
}


# Worldgen data (paths under data/): the rift feature, 1 in 333 overworld chunks (v3 CHANCE_PER_CHUNK .003), placed last so
# ores and trees exist to be converted.
WORLDGEN = {
    f"{NS}/worldgen/configured_feature/rift.json": {"type": f"{NS}:rift", "config": {}},
    f"{NS}/worldgen/placed_feature/rift.json": {"feature": f"{NS}:rift", "placement": [
        {"type": "minecraft:rarity_filter", "chance": 333}, {"type": "minecraft:biome"}]},
    f"{NS}/neoforge/biome_modifier/rift.json": {"type": "neoforge:add_features", "biomes": "#minecraft:is_overworld",
                                                "features": f"{NS}:rift", "step": "top_layer_modification"},
}


def element(box, texture="#all"):
    x0, y0, z0, x1, y1, z1 = box
    return {"from": [x0, y0, z0], "to": [x1, y1, z1],
            "faces": {d: {"texture": texture} for d in ["north", "south", "east", "west", "up", "down"]}}


def obj_tex(name):
    return f"{NS}:block/obj/{name}"


def obj_model(obj, textures, visibility=None, particle=None):
    """A `neoforge:obj` model of models/block/obj/<obj>.obj (see tools/gen_obj.py); textures name obj textures."""
    model = {"parent": "minecraft:block/block", "loader": "neoforge:obj", "model": f"{NS}:models/block/obj/{obj}.obj",
             "flip_v": True, "textures": {"particle": obj_tex(particle or next(iter(textures.values())))}}
    model["textures"].update({slot: obj_tex(t) for slot, t in textures.items()})
    if visibility is not None:
        model["visibility"] = visibility
    return model


def obj_groups(obj):
    """Group names of a converted OBJ (tools/gen_obj.py output)."""
    with open(os.path.join(ASSETS, "models", "block", "obj", f"{obj}.obj"), encoding="utf-8") as f:
        return [line.split()[1] for line in f if line.startswith("g ")]


def show(obj, groups):
    """A visibility map showing only [groups] of [obj]."""
    return {g: g in groups for g in obj_groups(obj)}


# The chamber's facings besides north, and how far each turns its model about the vertical axis (degrees).
CHAMBER_TURNS = {"east": -90, "south": 180, "west": 90}


def chamber_facings(name, kind):
    """
    The chamber's model turned towards each facing. A blockstate's "y" turns a model about its own block's middle, which
    would swing this 2x2 wide model out of the structure, so these turn it about the chamber's middle with a NeoForge
    root transform (whose origin counts from the middle of the block: the chamber's middle is half a block further).
    """
    return {f"{name}_{f}": {**block_model(name, kind), "transform": {"rotation": {"y": turn}, "origin": [0.5, 0, 0.5]}}
            for f, turn in CHAMBER_TURNS.items()}


CHAMBER_TEXTURES = {"texture": "germination_chamber", "color": "germination_chamber_color", "glass": "germination_chamber_glass"}


def gate_textures(name):
    return {"texture": name, "color": f"{name}_color"}


def part_models():
    """
    Models of single OBJ groups that block entity renderers draw (client/ObjParts.kt), at models/block/part/<name>.json:
    the parts that move, and the frame edges (drawn per block).
    """
    mount = {"texture": "crystal_mount"}
    parts = {
        "crystal_mount_crystal": ("crystal_mount", mount, ["Crystal"]),
        "crystal_mount_bottom_grip": ("crystal_mount", mount, ["BottomGripBase"]),
        "crystal_mount_top_grip": ("crystal_mount", mount, ["TopGripBase"]),
    }
    for part, obj, groups in [("power_pedestal_ring", "power_pedestal", ["Box002"]), ("power_sink_ring", "power_sink", ["OuterTorus"])]:
        parts[part] = (obj, gate_textures(obj), groups)
    for i in range(1, 4):
        parts[f"germination_chamber_sprinkler{i}"] = ("germination_chamber", CHAMBER_TEXTURES, [f"Sprinkler{i}"])
    for i in range(1, 11):
        parts[f"crystal_cluster_{i}"] = ("crystal_cluster", {"texture": "crystal_cluster"}, [f"Gengon{i:03d}"])
    for g in obj_groups("frame"):
        parts[f"frame_{g.lower()}"] = ("frame", {"texture": "frame"}, [g])
    models = {name: obj_model(obj, textures, show(obj, groups)) for name, (obj, textures, groups) in parts.items()}
    for facing in ("north", "east", "south", "west"):
        models[f"machine_lights_{facing}"] = machine_lights_model(facing)
    for name in LIT_CUBES:
        models[f"{name}_lights"] = cube_model(cube_lights(lit_cube_faces(name), 0.01), name)
    for cell in range(27):
        if nano_cube_cell(cell):
            models[f"nano_cube_lights_{cell}"] = cube_model(cube_lights(nano_cube_cell(cell), 0.01), "nano_cube_port")
    for name, boxes in [*RIG_PARTS.items(), *TENDER_PARTS.items()]:
        models[name] = boxes_model(RIG_TEXTURES, boxes)
    models["zone_marker"] = block_model("glow_stick", ("glow_stick",))
    return models


# Block items whose item model is not the block model.
# The frame's and mount's block models leave their renderers' parts out, so their items show the whole thing.
ITEM_MODELS = {"crystal_cluster": "crystal_cluster_full", "frame": "frame_full", "crystal_mount": "crystal_mount_item",
               **{name: f"{name}_item" for name in LIT_CUBES}, "power_pedestal": "power_pedestal_item", "power_sink": "power_sink_item"}

# Machines with lights (DECISIONS D32): a colour effect drawn by their block entity renderer
# (client/FemtoRenderers.MachineLightsRenderer), so the block model leaves the colour layer out and the item has its own.
LIT_MACHINES = ["nano_furnace", "demolisher", "crystallizer", "autocrafter",
                "crystal_charging_array", "crystal_storage_array", "crystal_heat_exchanger", "nanite_extractor",
                "nanite_infuser", "mainframe"]
ITEM_MODELS.update({name: f"{name}_item" for name in LIT_MACHINES})

CONDUIT_ARMS = ["north", "south", "east", "west", "up", "down"]
WIRE_GROUPS = ["Core_Cube"] + [f"{d.capitalize()}_Cube" for d in CONDUIT_ARMS]


def machine_model(front, with_color=True):
    """v3's machine: a tinted colour cube, the base cube with holes over it, and the machine's front."""
    faces = ["north", "south", "east", "west", "up", "down"]
    base = {"from": [0, 0, 0], "to": [16, 16, 16],
            "faces": {d: {"texture": "#front_base" if d == "north" else "#side", "cullface": d} for d in faces}}
    color = {"from": [0, 0, 0], "to": [16, 16, 16],
             "faces": {d: {"texture": "#front_color" if d == "north" else "#side_color", "cullface": d, "tintindex": 0} for d in faces}}
    overlay = {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {"north": {"texture": "#front", "cullface": "north"}}}
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex(MACHINE_SIDE), "side": tex(MACHINE_SIDE), "front_base": tex(MACHINE_FRONT),
                         "side_color": tex(MACHINE_SIDE_COLOR), "front_color": tex(MACHINE_FRONT_COLOR), "front": tex(front)},
            "elements": ([color] if with_color else []) + [base, overlay]}


def machine_lights_model(facing):
    """
    The lit machines' colour layer alone (client/ObjParts.machineLights), its front colour towards [facing], drawn by
    their renderer in the effect's colour. A hair inside the block, so it never fights the baked base cube in front of it,
    with its ring grown by a texel (machine_lights_textures) so no crack opens at the edges of the base's holes.
    """
    faces = ["north", "south", "east", "west", "up", "down"]
    e = 0.01
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex(MACHINE_SIDE_COLOR), "side_color": tex("machine_lights_side"), "front_color": tex("machine_lights_front")},
            "elements": [{"from": [e, e, e], "to": [16 - e, 16 - e, 16 - e], "shade": False,
                          "faces": {d: {"texture": "#front_color" if d == facing else "#side_color", "tintindex": 0} for d in faces}}]}


# Where each block of the gantry is, in the order of Gantry.PARTS, and where its plates are.
GANTRY = [(x, y, z) for y in (1, 2, 3) for z in (0, 4) for x in (0, 4)] + [(x, 4, z) for z in range(5) for x in range(5) if x in (0, 2, 4) or z in (0, 2, 4)]
GANTRY_MOUNTS = {(2, 2), (1, 2), (3, 2), (2, 1), (2, 3)}


def gantry_part(x, y, z):
    """The boxes of one of its blocks: a post, or a beam with an arm to each neighbour."""
    if y < 4:
        return [([4, 0, 4, 12, 16, 12], {"*": "side"}), ([3, 0, 3, 13, 2, 13], {"*": "cage"}), ([3, 14, 3, 13, 16, 13], {"*": "cage"})]
    arms = {(-1, 0): [0, 6, 4, 3, 14, 12], (1, 0): [13, 6, 4, 16, 14, 12], (0, -1): [4, 6, 0, 12, 14, 3], (0, 1): [4, 6, 13, 12, 14, 16]}
    boxes = [(box, {"*": "side"}) for (dx, dz), box in arms.items() if (x + dx, 4, z + dz) in GANTRY]
    if (x, z) in GANTRY_MOUNTS or (x in (0, 4) and z in (0, 4)):
        return boxes + [([3, 2, 3, 13, 14, 13], {"*": "cage"}), ([2, 14, 2, 14, 16, 14], {"*": "plate"}), ([4, 0, 4, 12, 2, 12], {"*": "plate"})]
    return boxes + [([3, 5, 3, 13, 15, 13], {"*": "cage"})]


def extra_models(name, kind):
    """Models besides <name>.json that a block's blockstate uses."""
    k = kind[0]
    if k == "machine" and name in LIT_MACHINES:
        return {ITEM_MODELS[name]: machine_model(kind[1])}
    if k == "lit_cube":
        return {ITEM_MODELS[name]: cube_model(cube_base(lit_cube_faces(name)) + cube_lights(lit_cube_faces(name), 0.05), name)}
    if k == "big_boxes":
        return {f"{name}_{cell}": boxes_model(kind[1], boxes_cell(kind[2], cell)) for cell in range(27)}
    if k == "tall_boxes":
        return {f"{name}_{storey}": boxes_model(kind[1], boxes_cell(kind[2], storey * 3)) for storey in range(3)}
    if k == "nano_cube":
        return {f"{name}_{cell}": cube_model(cube_base(nano_cube_cell(cell)), "nano_cube_port") if nano_cube_cell(cell)
                else {"textures": {"particle": tex("nano_cube_port")}} for cell in range(27)}
    if k == "mount_obj":
        # The item: the bottom plate with its grip and the crystal's shape, as a lone mount looks in the world (where the
        # renderer turns the grip and draws the crystal).
        return {f"{name}_top": obj_model("crystal_mount", {"texture": "crystal_mount"}, show("crystal_mount", ["TopMount"])),
                ITEM_MODELS[name]: obj_model("crystal_mount", {"texture": "crystal_mount"}, show("crystal_mount", ["BottomMount", "BottomGripBase", "Crystal"]))}
    if k == "gate_obj":
        return {ITEM_MODELS[name]: obj_model(name, gate_textures(name))}
    if k == "animated_obj" and name in ITEM_MODELS:
        return {ITEM_MODELS[name]: obj_model(kind[1], {"texture": kind[1]})}
    if k == "conduit_obj":
        textures = {"texture": kind[1], "color": kind[2]}
        return {f"{name}_{d}": obj_model("wire_thin", textures, {g: g == f"{d.capitalize()}_Cube" for g in WIRE_GROUPS})
                for d in CONDUIT_ARMS}
    if k == "drawers":
        return {f"{name}_{part}": block_model(name, ("boxes", kind[1], boxes)) for part, boxes in kind[2].items()}
    if k == "bench":
        return {f"{name}_{part}": block_model(name, ("boxes", kind[1], boxes)) for part, boxes in kind[2].items() if part != "middle"}
    if k == "gantry":
        return {f"{name}_{i}": block_model(name, ("boxes", kind[1], gantry_part(*at))) for i, at in enumerate(GANTRY)}
    if k == "pit":
        return {f"{name}_floor": block_model(name, ("boxes", kind[1], kind[2]["floor"]))}
    if k == "chamber_obj":
        # Blocks other than the home block draw nothing; the home block's model covers the whole chamber.
        return {f"{name}_part": {"textures": {"particle": obj_tex(kind[1])}}, **chamber_facings(name, kind)}
    return {}


def plane(axis_box, face, texture, uv=(0, 0, 16, 16), cull=None):
    """A flat element (zero thickness along one axis) showing one [face], as the alpha's single quads."""
    f = {"texture": texture, "uv": list(uv)}
    if cull:
        f["cullface"] = cull
    x0, y0, z0, x1, y1, z1 = axis_box
    return {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": {face: f}}


def charging_base():
    """
    The alpha's RenderChargingBase: outer sides (cut out to an I-beam) and a top with a hole, over planes set in at
    1, 2 and 3 pixels (coil, coil column and side insets) and horizontal planes inside (the recess's ceiling and floor,
    and three coil rings), with a pillar stub on top.
    """
    els = []
    sides = {"north": lambda d: [0, 0, d, 16, 16, d], "south": lambda d: [0, 0, 16 - d, 16, 16, 16 - d],
             "west": lambda d: [d, 0, 0, d, 16, 16], "east": lambda d: [16 - d, 0, 0, 16 - d, 16, 16]}
    for face, box in sides.items():
        els.append(plane(box(0), face, "#side", cull=face))
        els.append(plane(box(3), face, "#side_inset"))
        els.append(plane(box(1), face, "#coil_inset"))
        els.append(plane(box(2), face, "#coil_column_inset"))
    els.append(plane([0, 0, 0, 16, 0, 16], "down", "#bottom", cull="down"))
    els.append(plane([0, 14, 0, 16, 14, 16], "up", "#top"))
    els.append(plane([0, 12, 0, 16, 12, 16], "down", "#top_inset"))
    els.append(plane([0, 2, 0, 16, 2, 16], "up", "#top_inset"))
    for y in (3, 6, 9):
        els.append(plane([0, y, 0, 16, y, 16], "down", "#coil_top_inset"))
    for y in (5, 8, 11):
        els.append(plane([0, y, 0, 16, y, 16], "up", "#coil_top_inset"))
    els.append(plane([0, 16, 0, 16, 16, 16], "up", "#pillar_top", cull="up"))
    pillar = {d: {"texture": "#pillar_side", "uv": [0, 0, 6, 16]} for d in ["north", "south", "east", "west"]}
    els.append({"from": [4, 13, 4], "to": [12, 16, 12], "faces": pillar})
    p = "atmospheric_charging_base"
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex(f"{p}_bottom"), "side": tex(f"{p}_side"), "top": tex(f"{p}_top"), "bottom": tex(f"{p}_bottom"),
                         "side_inset": tex(f"{p}_side_inset"), "coil_inset": tex(f"{p}_coil_inset"),
                         "coil_column_inset": tex(f"{p}_coil_column_inset"), "top_inset": tex(f"{p}_top_inset"),
                         "coil_top_inset": tex(f"{p}_coil_top_inset"), "pillar_top": tex(f"{p}_pillar_top"), "pillar_side": tex(f"{p}_pillar_side")},
            "elements": els}


def charging_coil(side, top):
    """The alpha's RenderChargingCoil: two 8-high segments, each with [side] on its sides and [top] planes at its ends."""
    els = []
    for y0 in (0, 8):
        y1 = y0 + 8
        els.append({"from": [4, y0, 4], "to": [12, y1, 12],
                    "faces": {d: {"texture": "#side"} for d in ["north", "south", "east", "west"]}})
        els.append(plane([0, y0, 0, 16, y0, 16], "down", "#end", cull="down" if y0 == 0 else None))
        els.append(plane([0, y1, 0, 16, y1, 16], "up", "#end", cull="up" if y1 == 16 else None))
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex(top), "side": tex(side), "end": tex(top)}, "elements": els}


def charging_capacitor():
    """
    The alpha's RenderChargingCapacitor: a body from 2 to 14 on every axis (each face the middle 12 pixels of its
    texture, the sides upside down) on a connector stub from 4 to 12, 2 pixels high.
    """
    p = "atmospheric_charging_capacitor"
    body = {d: {"texture": "#side", "uv": [2, 14, 14, 2]} for d in ["north", "south", "east", "west"]}
    body["up"] = {"texture": "#top", "uv": [2, 2, 14, 14]}
    body["down"] = {"texture": "#bottom", "uv": [2, 2, 14, 14]}
    stub = {d: {"texture": "#connector", "uv": [0, 12, 16, 16]} for d in ["north", "south", "east", "west"]}
    stub["down"] = {"texture": "#connector_bottom", "cullface": "down"}
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex(f"{p}_top"), "side": tex(f"{p}_side"), "top": tex(f"{p}_top"), "bottom": tex(f"{p}_bottom"),
                         "connector": tex(f"{p}_connector"), "connector_bottom": tex(f"{p}_connector_bottom")},
            "elements": [{"from": [2, 2, 2], "to": [14, 14, 14], "faces": body}, {"from": [4, 0, 4], "to": [12, 2, 12], "faces": stub}]}


def arcing_horn():
    """
    The arcing horn: a stub on the capacitor, and four rods that lean outwards towards where another pole may stand,
    each two boxes stepping out, with a knob at the end. Drawn in the capacitor's and coil's textures.
    """
    p = "atmospheric_charging_capacitor"
    faces = ["north", "south", "east", "west", "up", "down"]
    def part(box, texture, uv):
        return {"from": box[:3], "to": box[3:], "faces": {d: {"texture": texture, "uv": uv} for d in faces}}
    els = [part([5, 0, 5, 11, 3, 11], "#stub", [4, 12, 12, 16])]
    def turned(x0, y0, z0, x1, y1, z1):
        """The box on the north side, and turned to the other three."""
        return [[x0, y0, z0, x1, y1, z1], [16 - z1, y0, x0, 16 - z0, y1, x1], [16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0], [z0, y0, 16 - x1, z1, y1, 16 - x0]]
    for box, texture, uv in [((7, 2, 4.5, 9, 7, 6.5), "#rod", [6, 4, 10, 14]), ((7, 6, 3, 9, 11, 5), "#rod", [6, 4, 10, 14]),
                             ((6.5, 11, 2, 9.5, 14, 5), "#knob", [5, 5, 11, 11])]:
        els += [part(b, texture, uv) for b in turned(*box)]
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex(f"{p}_top"), "stub": tex(f"{p}_connector"), "rod": tex("atmospheric_charging_coil"), "knob": tex(f"{p}_top")},
            "elements": els}


def block_model(name, kind):
    k = kind[0]
    if k == "arcing_horn":
        return arcing_horn()
    if k == "lit_cube":
        return cube_model(cube_base(lit_cube_faces(name)), name)
    if k == "nano_cube":
        # The whole cube, a third as big: what its item shows.
        elements = []
        for cell in range(27):
            origin = [v * 16 / 3 for v in (cell % 3, cell // 3 % 3, cell // 9)]
            faces = nano_cube_cell(cell)
            if faces:
                elements += cube_base(faces, origin, 16 / 3, cull=False) + cube_lights(faces, 0.05, origin, 16 / 3)
        return cube_model(elements, "nano_cube_port")
    if k == "charging_base":
        return charging_base()
    if k == "charging_coil":
        return charging_coil(kind[1], kind[2])
    if k == "charging_capacitor":
        return charging_capacitor()
    if k == "obj":
        return obj_model(kind[1], kind[2])
    if k == "glow_stick":
        # v3's GlowStickRenderer (never registered): a 4x4 stick, sides from texture columns 6-10 and ends from the
        # 4x4 corner at the bottom left, with the colored texture over the same faces in the stick's color.
        def stick(texture, tint):
            sides = {d: {"texture": texture, "uv": [6, 0, 10, 16], **tint} for d in ["north", "south", "east", "west"]}
            ends = {d: {"texture": texture, "uv": [0, 12, 4, 16], **tint} for d in ["up", "down"]}
            return {"from": [6, 0, 6], "to": [10, 16, 10], "faces": {**sides, **ends}}
        return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
                "textures": {"particle": tex("blockglowstick_colored"), "side": tex("blockglowstick"), "colored": tex("blockglowstick_colored")},
                "elements": [stick("#side", {}), stick("#colored", {"tintindex": 0})]}
    if k == "animated_obj":
        # Drawn entirely by the block entity renderer; the block model only gives the particle texture.
        return {"textures": {"particle": obj_tex(kind[1])}}
    if k == "mount_obj":
        # The bottom plate (also drawn when nothing is above or below), as in v3; the grips and crystal are drawn by
        # the renderer.
        return obj_model("crystal_mount", {"texture": "crystal_mount"}, show("crystal_mount", ["BottomMount"]))
    if k == "gate_obj":
        return obj_model(name, gate_textures(name), show(name, kind[1]))
    if k == "conduit_obj":
        return obj_model("wire_thin", {"texture": kind[1], "color": kind[2]}, {g: g == "Core_Cube" for g in WIRE_GROUPS})
    if k == "chamber_obj":
        return obj_model("germination_chamber", CHAMBER_TEXTURES, show("germination_chamber", ["Base", "Middle", "Top", "Glass"]))
    if k == "cube_all":
        return {"parent": "minecraft:block/cube_all", "textures": {"all": tex(kind[1])}}
    if k == "machine":
        # A machine with lights has its colour layer drawn by its renderer (DECISIONS D32); its item keeps it.
        return machine_model(kind[1], name not in LIT_MACHINES)
    if k == "orientable":
        return {"parent": "minecraft:block/orientable", "textures": {"front": tex(kind[1]), "side": tex(kind[2]), "top": tex(kind[3])}}
    if k == "column":
        return {"parent": "minecraft:block/cube_column", "textures": {"side": tex(kind[1]), "end": tex(kind[2])}}
    if k == "leaves":
        return {"parent": "minecraft:block/leaves", "textures": {"all": tex(kind[1])}, "render_type": "minecraft:cutout_mipped"}
    if k == "cross":
        return {"parent": "minecraft:block/cross", "textures": {"cross": tex(kind[1])}, "render_type": "minecraft:cutout"}
    if k == "pillar":
        x0, y0, z0, x1, y1, z1 = kind[3]
        sides = {d: {"texture": "#side", "uv": [0, 0, 16, 16]} for d in ["north", "south", "east", "west"]}
        ends = {"up": {"texture": "#end", "uv": [x0, z0, x1, z1]}, "down": {"texture": "#bottom", "uv": [x0, z0, x1, z1]}}
        bottom = kind[4] if len(kind) > 4 else kind[2]
        return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
                "textures": {"particle": tex(kind[2]), "side": tex(kind[1]), "end": tex(kind[2]), "bottom": tex(bottom)},
                "elements": [{"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": {**sides, **ends}}]}
    if k == "windowed":
        return {"parent": "minecraft:block/cube_bottom_top", "render_type": "minecraft:cutout",
                "textures": {"side": tex(kind[1]), "top": tex(kind[2]), "bottom": tex(kind[3]), "particle": tex(kind[4])}}
    if k == "cube_bottom_top":
        return {"parent": "minecraft:block/cube_bottom_top", "textures": {"side": tex(kind[1]), "top": tex(kind[2]), "bottom": tex(kind[3])}}
    if k == "drawers":
        # The item: alone, so with every trim.
        return block_model(name, ("boxes", kind[1], [box for part, boxes in kind[2].items() if "_joined" not in part for box in boxes]))
    if k == "bench":
        return block_model(name, ("boxes", kind[1], kind[2]["middle"]))
    if k == "gantry":
        # All of it small: what its item shows.
        small = lambda at, box: [round(4 + (at[i % 3] * 16 + box[i]) * .1 - (1.6 if i % 3 == 1 else 0), 3) for i in range(6)]
        return block_model(name, ("boxes", kind[1], [(small(at, box), sides) for at in GANTRY for box, sides in gantry_part(*at)]))
    if k == "pit":
        return block_model(name, ("boxes", kind[1], kind[2]["rim"]))
    if k == "big_boxes":
        # The whole machine at the size of one block, for its item.
        return boxes_model(kind[1], [([v / 3 for v in box], sides) for box, sides in kind[2]])
    if k == "tall_boxes":
        # All of it in one block, for its item.
        return boxes_model(kind[1], [([v / 3 + (0 if i % 3 == 1 else 16 / 3) for i, v in enumerate(box)], sides) for box, sides in kind[2]])
    if k == "boxes":
        def faces(sides):
            return {d: {"texture": f"#{sides.get(d, sides['*'])}"} for d in ["north", "south", "east", "west", "up", "down"]}
        return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": {"particle": next(iter(kind[1].values())), **kind[1]},
                "elements": [{"from": box[:3], "to": box[3:], "faces": faces(sides)} for box, sides in kind[2]]}
    if k == "lantern":
        # Vanilla's lanterns: the soul one while it is alarmed (blockstate).
        return {"parent": "minecraft:block/lantern"}
    if k == "box":
        return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
                "textures": {"particle": tex(kind[1]), "all": tex(kind[1])}, "elements": [element(b) for b in kind[2:]]}
    raise ValueError(kind)


def blockstate(name, kind):
    m = f"{NS}:block/{name}"
    if kind[0] == "mount_obj":
        return {"multipart": [
            {"when": {"OR": [{"bottom": "true"}, {"top": "false"}]}, "apply": {"model": m}},
            {"when": {"top": "true"}, "apply": {"model": f"{m}_top"}}]}
    if kind[0] in ("nano_cube", "big_boxes"):
        return {"variants": {f"cell={cell}": {"model": f"{m}_{cell}"} for cell in range(27)}}
    if kind[0] == "tall_boxes":
        return {"variants": {f"storey={storey}": {"model": f"{m}_{storey}"} for storey in range(3)}}
    if kind[0] == "conduit_obj":
        return {"multipart": [{"apply": {"model": m}}] + [{"when": {d: "true"}, "apply": {"model": f"{m}_{d}"}} for d in CONDUIT_ARMS]}
    if kind[0] == "chamber_obj":
        return {"variants": {"home=false": {"model": f"{m}_part"}, "home=true,facing=north": {"model": m},
                             **{f"home=true,facing={f}": {"model": f"{m}_{f}"} for f in CHAMBER_TURNS}}}
    if kind[0] == "bench":
        turns = {0: ("corner", 0), 1: ("edge", 0), 2: ("corner", 90), 3: ("edge", 270), 4: ("middle", 0), 5: ("edge", 90), 6: ("corner", 270), 7: ("edge", 180), 8: ("corner", 180)}
        return {"variants": {f"column={c}": {"model": m if part == "middle" else f"{m}_{part}", **({"y": y} if y else {})} for c, (part, y) in turns.items()}}
    if kind[0] == "gantry":
        return {"variants": {f"part={i}": {"model": f"{m}_{i}"} for i in range(len(GANTRY))}}
    if kind[0] == "pit":
        return {"variants": {"floor=true": {"model": f"{m}_floor"}, "floor=false": {"model": m}}}
    if kind[0] == "drawers":
        return {"multipart": [
            {"when": {"facing": f, **({} if part == "body" else {f"joined_{part.split('_')[0]}": "true" if "_joined" in part else "false"})}, "apply": {"model": f"{m}_{part}", **({"y": y} if y else {})}}
            for f, y in [("north", 0), ("east", 90), ("south", 180), ("west", 270)] for part in kind[2]]}
    if kind[0] in ("machine", "orientable"):
        return {"variants": {f"facing={f}": ({"model": m, "y": y} if y else {"model": m})
                             for f, y in [("north", 0), ("east", 90), ("south", 180), ("west", 270)]}}
    if kind[0] == "lantern":
        return {"variants": {f"hanging={h},lit={lit}": {"model": f"minecraft:block/{'soul_' if lit == 'true' else ''}lantern{'_hanging' if h == 'true' else ''}"}
                             for h in ("false", "true") for lit in ("false", "true")}}
    if kind[0] == "column":
        return {"variants": {"axis=x": {"model": m, "x": 90, "y": 90}, "axis=y": {"model": m}, "axis=z": {"model": m, "x": 90}}}
    return {"variants": {"": {"model": m}}}


def loot(name, drops):
    if drops == "none":
        return {"type": "minecraft:block", "pools": [], "random_sequence": f"{NS}:blocks/{name}"}
    if drops == "self":
        return {"type": "minecraft:block", "random_sequence": f"{NS}:blocks/{name}", "pools": [{
            "rolls": 1.0, "bonus_rolls": 0.0,
            "conditions": [{"condition": "minecraft:survives_explosion"}],
            "entries": [{"type": "minecraft:item", "name": f"{NS}:{name}"}]}]}
    return drops


# Tint index 0 of block items whose OBJ model has a tinted material: the block's default tint (client/FemtoTints.kt).
ITEM_TINTS = {
    "micro_cube": 0xFF0A00CD,
    "nano_cube": 0xFF22C326,
    "power_pedestal": 0xFF33CCFF,
    "power_sink": 0xFF33CCFF,
    "orbital_equalizer": 0xFF33CCFF,
    "glow_stick": 0xFFFFE0C0,
    "hive": 0xFF5AE6FF,
    "crystal_cluster": 0xFF73E6FF,
    "power_conduit_crystal": 0xFF33CCFF,
    "conduit": 0xFFFFB040,
    "computation_conduit_crystal": 0xFF66FF99,
}


def signed(argb):
    return argb - (1 << 32) if argb >= 1 << 31 else argb


def power_crystal_item():
    """Texture by crystal size and tint by crystal color, both from custom_model_data (set by PowerCrystals)."""
    def model(size):
        return {"type": "minecraft:model", "model": f"{NS}:item/power_crystal_{size}",
                "tints": [{"type": "minecraft:custom_model_data", "index": 0, "default": 0x00FFFF}]}
    return {"model": {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": 0,
                      "cases": [{"when": s, "model": model(s)} for s in ["small", "medium", "large"]],
                      "fallback": model("small")}}


# The pieces of a lattice pit, and the block whose texture each has. A block with studs on its corners.
PIECES = {"lattice_link": "copper_block", "lattice_brace": "iron_block", "gel_cell": "slime_block", "lattice_channel": "nether_wart_block", "crystal_seed": "amethyst_block"}


# What shows in an empty piece of what will fill it.
PIECE_HINTS = {
    "lattice_link": [[0, 5, 5, 16, 11, 11], [5, 5, 0, 11, 11, 16]],
    "lattice_brace": [[1.5, 1.5, 6.5, 14.5, 14.5, 9.5], [6.5, 1.5, 1.5, 9.5, 14.5, 14.5]],
    "gel_cell": [[3, 2, 3, 13, 11, 13]],
    "lattice_channel": [[2, 2, 2, 6, 14, 6], [10, 2, 10, 14, 14, 14], [2, 10, 2, 14, 14, 6], [10, 10, 2, 14, 14, 14]],
    "crystal_seed": [[5, 2, 5, 10, 14, 10], [9, 2, 8, 13, 10, 12], [3, 2, 7, 6, 8, 12]],
}


def piece_model(name):
    """An empty piece: a thin cage with some of its material inside. `<name>_fill` is what rises in it (client/WorldPit)."""
    t, far = 1.5, 14.5
    beams = [[x, 0, z, x + t, 16, z + t] for x in (0, far) for z in (0, far)]
    beams += [[t, y, z, far, y + t, z + t] for y in (0, far) for z in (0, far)] + [[x, y, t, x + t, y + t, far] for y in (0, far) for x in (0, far)]
    return block_model("piece", ("boxes", {"body": f"minecraft:block/{PIECES[name]}", "cage": tex("substrate")},
                                 [*((b, {"*": "cage"}) for b in beams), *((b, {"*": "body"}) for b in PIECE_HINTS[name])]))


def piece_fill_model(name):
    return block_model("piece", ("boxes", {"body": f"minecraft:block/{PIECES[name]}"}, [([1, 1, 1, 15, 15, 15], {"*": "body"})]))


def configurator_item():
    """Texture by mode, from the femtocraft:configurator_mode component."""
    def model(mode):
        return {"type": "minecraft:model", "model": f"{NS}:item/configurator_{mode}"}
    return {"model": {"type": "minecraft:select", "property": "minecraft:component", "component": f"{NS}:configurator_mode",
                      "cases": [{"when": m.upper(), "model": model(m)} for m in ["item", "fluid", "nanite"]],
                      "fallback": model("item")}}


# Femtocraft's tech tree, `femtocraft:archive`. Placeholder content: the 1.7.10 alpha's technologies
# (tools/technologies.json: names, short descriptions, levels, prerequisites), costed and drawn by level. The
# hive technologies (<archetype>_hives) let Archive cores found that archetype (host/NaniteArchetypes.kt),
# guided_swarms, climbing_arcs (power/Arcing.kt) and deep_boring (industry/MiningRig.kt) gate what they name, molecular_manipulation the Nanite Infuser and
# advanced_chemistry the Crystallizer (core/ResearchBlockItem.kt); the rest gate nothing yet, and their unlocks are to be re-pointed at v3 machines.
TECH_TREE = f"{NS}:archive"
# AI-DESIGN: technology-costs
TECH_LEVELS = {
    # level: (cost in research points, icon)
    "macro": (20, "minecraft:book"),
    "micro": (100, f"{NS}:basic_circuit"),
    "nano": (400, f"{NS}:nanoweave_sheet"),
    "femto": (1500, f"{NS}:power_crystal"),
    "temporal": (5000, "minecraft:clock"),
    "dimensional": (5000, "minecraft:ender_eye"),
}
TECH_UNLOCKED_BY_DEFAULT = {"macroscopic_structures"}
# Placeholder items to hand in at an Archive (ItszuLib DECISIONS D13 addendum) and rewards, to try the mechanism.
# AI-DESIGN: technology-items
TECH_EXTRAS = {
    "scientific_theory": {"items": [("minecraft:book", 1), ("minecraft:paper", 8)], "rewards": [(f"{NS}:codex", 1)]},
    "algorithms": {"items": [(f"{NS}:micro_logic_core", 1)], "rewards": [(f"{NS}:micro_logic_core", 2)]},
    "mechanical_precision": {"items": [("minecraft:piston", 2)], "rewards": [(f"{NS}:frame", 4)]},
}


def technologies(lang):
    with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "technologies.json"), encoding="utf-8") as fh:
        techs = json.load(fh)
    folder = os.path.join(DATA, "itszulib", "technology")
    if os.path.isdir(folder):
        for f in os.listdir(folder):
            os.remove(os.path.join(folder, f))
    for t in techs:
        cost, icon = TECH_LEVELS[t["level"]]
        obj = {"tree": TECH_TREE, "prerequisites": [f"{NS}:{p}" for p in t["prerequisites"]], "cost": cost, "icon": icon}
        if t["id"] in TECH_UNLOCKED_BY_DEFAULT:
            obj["unlocked_by_default"] = True
        extras = TECH_EXTRAS.get(t["id"], {})
        if extras.get("items"):
            obj["items"] = [{"ingredient": item, "count": n} for item, n in extras["items"]]
        if extras.get("rewards"):
            obj["rewards"] = [{"id": item, "count": n} for item, n in extras["rewards"]]
        write(os.path.join(folder, f"{t['id']}.json"), obj)
        lang[f"technology.{NS}.{t['id']}"] = t["name"]
        lang[f"technology.{NS}.{t['id']}.desc"] = t["description"]


# Nanite archetypes (host/NaniteArchetypes.kt): name, short tab label, description.
ARCHETYPES = {
    "archive": ("Archive", "Arc", "The Archive's own nanites, bred by your body. Their talents shape you and your Archives."),
    "industry": ("Industry", "Ind", "Nanites for making and processing. Their talents grow in hives."),
    "energy": ("Energy", "Ene", "Nanites for power. Their talents grow in hives."),
    "growth": ("Growth", "Gro", "Nanites for plants and flora. Their talents grow in hives."),
    "utility": ("Utility", "Uti", "Nanites for movement and tools. No talents yet."),
    "fauna": ("Fauna", "Fau", "Nanites for animals. Their talents grow in hives."),
    "military": ("Military", "Mil", "Nanites for combat. No talents yet."),
}

# Talent stats (host/Talents.kt TalentStats).
TALENT_STATS = {
    "regen_cap": "Archive nanites stocked",
    "regen_speed": "Breeding speed",
    "regen_hunger": "Hunger per nanite",
    "host_reach": "Reach for machines",
    "tank_capacity": "Tank capacity",
    "research_per_nanite": "Research per nanite",
    "research_rate": "Research speed",
    "work_speed": "Machine speed",
    "nanite_cost": "Nanites used",
    "link_capacity": "Machines supported",
    "link_range": "Link range",
    "study_radius": "Study range",
    "study_speed": "Study speed",
    "breed_rate": "Breeding rate",
    "swarm_window": "Wait to swarm",
    "takeover": "New core stays",
}

# Talents (data/femtocraft/femtocraft/talent/<archetype>/<id>.json): archetype, prerequisites, cost, icon, effects,
# exclusive group (None for none), name, description. First-guess numbers, to tune in play. The first step of a bigger
# tree; what is still to come is in docs/DECISIONS.md D28.
# AI-DESIGN: archive-talents
TALENTS = {
    "archive/deep_reservoir": ("Archive", [], 1, "minecraft:glass_bottle", {"regen_cap": 10}, None,
                               "Deep Reservoir", "Your body keeps more Archive nanites stocked."),
    "archive/quickened_breeding": ("Archive", [], 1, "minecraft:sugar", {"regen_speed": 0.25}, None,
                                   "Quickened Breeding", "Your body breeds Archive nanites faster."),
    "archive/frugal_metabolism": ("Archive", ["archive/quickened_breeding"], 1, "minecraft:bread", {"regen_hunger": -0.3}, None,
                                  "Frugal Metabolism", "Breeding a nanite costs you less food."),
    "archive/long_tether": ("Archive", ["archive/deep_reservoir"], 1, "minecraft:lead", {"host_reach": 4}, None,
                            "Long Tether", "Machines can draw your nanites from further away."),
    "archive/expanded_vessel": ("Archive", ["archive/deep_reservoir"], 2, "minecraft:chest", {"tank_capacity": 100}, None,
                                "Expanded Vessel", "You can carry more nanites of every kind."),
    "archive/dense_thought": ("Archive", ["archive/quickened_breeding"], 2, "minecraft:book", {"research_per_nanite": 5}, None,
                              "Dense Thought", "More of the Archive's mind works through you: an Archive you feed gets more research from each nanite."),
    "archive/archival_mind": ("Archive", ["archive/dense_thought", "archive/long_tether"], 3, "minecraft:enchanted_book",
                              {"regen_cap": 10, "research_per_nanite": 5}, None,
                              "Archival Mind", "The Archive settles into you: more nanites stocked, and each worth more to an Archive."),
    "archive/deep_thought": ("Archive", ["archive/dense_thought"], 5, "minecraft:lapis_lazuli", {"research_per_nanite": 5, "regen_cap": -10}, "archive_thought",
                             "Deep Thought", "Fewer nanites, each holding more of the Archive's mind."),
    "archive/flash_of_insight": ("Archive", ["archive/dense_thought"], 5, "minecraft:glowstone_dust", {"research_rate": 1.0}, "archive_thought",
                                 "Flash of Insight", "It comes to you all at once: an Archive you feed researches faster, and uses your nanites faster."),
    "archive/fever": ("Archive", ["archive/frugal_metabolism"], 5, "minecraft:blaze_powder", {"regen_speed": 0.5, "regen_hunger": 0.25}, "archive_metabolism",
                      "Fever", "Your body runs hot: it breeds nanites much faster, and each one costs you more food."),
    "archive/long_fast": ("Archive", ["archive/frugal_metabolism"], 5, "minecraft:dried_kelp", {"regen_hunger": -0.3, "regen_cap": 10}, "archive_metabolism",
                          "Long Fast", "The Archive learns to live on almost nothing, and more of it stays."),
    "archive/far_tether": ("Archive", ["archive/long_tether"], 3, "minecraft:ender_pearl", {"host_reach": 8}, None,
                           "Far Tether", "Machines can draw your nanites from much further away."),
}


# Aspects (data/femtocraft/femtocraft/aspect/<id>.json, hive/Aspects.kt): color, icon, name, description.
# AI-DESIGN: aspects
ASPECTS = {
    "growth": ("#5AD25A", "minecraft:wheat_seeds", "Growth", "What makes a thing get bigger."),
    "harvest": ("#E6C84B", "minecraft:wheat", "Harvest", "What a plant gives away."),
    "timber": ("#96643C", "minecraft:oak_log", "Timber", "Wood, slow and strong."),
    "bloom": ("#F078C8", "minecraft:poppy", "Bloom", "Colour that calls to others."),
    "arid": ("#DCBE78", "minecraft:sand", "Arid", "Living on almost nothing."),
    "thorn": ("#468C3C", "minecraft:cactus", "Thorn", "Keeping others away."),
    "fungus": ("#B45046", "minecraft:red_mushroom", "Fungus", "Threads that spread in the dark."),
    "tide": ("#3C78DC", "minecraft:kelp", "Tide", "Life in the water."),
    "herd": ("#C8966E", "minecraft:leather", "Herd", "Many that move as one."),
    "hide": ("#A06E50", "minecraft:rabbit_hide", "Hide", "A skin that holds."),
    "fleece": ("#F0F0E6", "minecraft:white_wool", "Fleece", "Warmth that grows back."),
    "vigor": ("#E65A46", "minecraft:beef", "Vigor", "Strength of the body."),
    "swift": ("#A0DCF0", "minecraft:rabbit_foot", "Swift", "Being gone already."),
    "flight": ("#D2DCFA", "minecraft:feather", "Flight", "Leaving the ground."),
    "hunt": ("#8C3228", "minecraft:bone", "Hunt", "Finding, following, catching."),
    "metal": ("#C8C8D2", "minecraft:iron_ingot", "Metal", "What tools are made of."),
    "heat": ("#FA8228", "minecraft:blaze_powder", "Heat", "What changes everything else."),
    "charge": ("#DC2828", "minecraft:redstone", "Charge", "Force waiting to move."),
}


def founding(archetype):
    """A subject that archetype's hives study, and that turns an Archive core into one."""
    return {"studied_by": [archetype, "Archive"], "founds": archetype}


def rare(archetype, talent):
    """A subject only a core that already has its archetype studies, and that teaches it a talent directly."""
    return {"studied_by": [archetype], "teaches": f"{NS}:{talent}", "study_time": 2400}


def mc(*ids):
    return [f"minecraft:{i}" for i in ids]


# Hive subjects (data/femtocraft/femtocraft/hive_subject/<archetype>/<id>.json, hive/HiveSubjects.kt): what they match,
# their aspects, and the rest. A direct match beats a tag, so the tag entries catch what has no entry of its own (other
# mods' crops, say). First guesses. Utility and Military have no subjects until what founds them is chosen (D29).
# AI-DESIGN: hive-subjects
HIVE_SUBJECTS = {
    "growth/wheat": ({"blocks": mc("wheat")}, {"growth": 1, "harvest": 1}, founding("Growth")),
    "growth/carrots": ({"blocks": mc("carrots")}, {"growth": 1, "harvest": 1}, founding("Growth")),
    "growth/potatoes": ({"blocks": mc("potatoes")}, {"growth": 1, "harvest": 1}, founding("Growth")),
    "growth/beetroots": ({"blocks": mc("beetroots")}, {"growth": 1, "harvest": 1}, founding("Growth")),
    "growth/crops": ({"block_tags": mc("crops")}, {"growth": 1, "harvest": 1}, founding("Growth")),
    "growth/sugar_cane": ({"blocks": mc("sugar_cane")}, {"growth": 1, "tide": 1}, founding("Growth")),
    "growth/kelp": ({"blocks": mc("kelp", "kelp_plant")}, {"growth": 1, "tide": 1}, founding("Growth")),
    "growth/lily_pad": ({"blocks": mc("lily_pad")}, {"bloom": 1, "tide": 1}, founding("Growth")),
    "growth/saplings": ({"block_tags": mc("saplings")}, {"growth": 1, "timber": 1}, founding("Growth")),
    "growth/logs": ({"block_tags": mc("logs")}, {"timber": 1}, founding("Growth")),
    "growth/bamboo": ({"blocks": mc("bamboo", "bamboo_sapling")}, {"growth": 1, "timber": 1}, founding("Growth")),
    "growth/vines": ({"blocks": mc("vine")}, {"growth": 1, "timber": 1}, founding("Growth")),
    "growth/flowers": ({"block_tags": mc("small_flowers")}, {"bloom": 1}, founding("Growth")),
    "growth/tall_flowers": ({"blocks": mc("sunflower", "lilac", "rose_bush", "peony")}, {"bloom": 1}, founding("Growth")),
    "growth/cactus": ({"blocks": mc("cactus")}, {"arid": 1, "thorn": 1}, founding("Growth")),
    "growth/dead_bush": ({"blocks": mc("dead_bush")}, {"arid": 1}, founding("Growth")),
    "growth/sweet_berries": ({"blocks": mc("sweet_berry_bush")}, {"harvest": 1, "thorn": 1}, founding("Growth")),
    "growth/mushrooms": ({"blocks": mc("brown_mushroom", "red_mushroom")}, {"fungus": 1}, founding("Growth")),
    "growth/nether_wart": ({"blocks": mc("nether_wart")}, {"fungus": 1, "harvest": 1}, founding("Growth")),
    "growth/mycelium": ({"blocks": mc("mycelium")}, {"fungus": 1}, founding("Growth")),
    "growth/spore_blossom": ({"blocks": mc("spore_blossom")}, {"bloom": 1}, rare("Growth", "growth/drifting_spores")),
    "growth/wither_rose": ({"blocks": mc("wither_rose")}, {"thorn": 1}, rare("Growth", "growth/withering_bloom")),

    "fauna/cow": ({"entities": mc("cow")}, {"herd": 1, "hide": 1}, founding("Fauna")),
    "fauna/pig": ({"entities": mc("pig")}, {"herd": 1, "vigor": 1}, founding("Fauna")),
    "fauna/sheep": ({"entities": mc("sheep")}, {"herd": 1, "fleece": 1}, founding("Fauna")),
    "fauna/chicken": ({"entities": mc("chicken")}, {"herd": 1, "flight": 1}, founding("Fauna")),
    "fauna/goat": ({"entities": mc("goat")}, {"herd": 1, "vigor": 1}, founding("Fauna")),
    "fauna/horse": ({"entities": mc("horse", "donkey", "mule")}, {"herd": 1, "swift": 1, "vigor": 1}, founding("Fauna")),
    "fauna/llama": ({"entities": mc("llama", "trader_llama")}, {"herd": 1, "fleece": 1}, founding("Fauna")),
    "fauna/mooshroom": ({"entities": mc("mooshroom")}, {"herd": 1, "fungus": 1}, founding("Fauna")),
    "fauna/rabbit": ({"entities": mc("rabbit")}, {"swift": 1, "hide": 1}, founding("Fauna")),
    "fauna/fox": ({"entities": mc("fox")}, {"swift": 1, "hunt": 1}, founding("Fauna")),
    "fauna/wolf": ({"entities": mc("wolf")}, {"hunt": 1, "herd": 1}, founding("Fauna")),
    "fauna/cat": ({"entities": mc("cat", "ocelot")}, {"hunt": 1, "swift": 1}, founding("Fauna")),
    "fauna/bee": ({"entities": mc("bee")}, {"flight": 1, "bloom": 1}, founding("Fauna")),
    "fauna/parrot": ({"entities": mc("parrot")}, {"flight": 1}, founding("Fauna")),
    "fauna/fish": ({"entities": mc("cod", "salmon", "tropical_fish", "pufferfish")}, {"tide": 1}, founding("Fauna")),
    "fauna/sniffer": ({"entities": mc("sniffer")}, {"hunt": 1}, rare("Fauna", "fauna/ancient_scent")),
    "fauna/axolotl": ({"entities": mc("axolotl")}, {"tide": 1}, rare("Fauna", "fauna/regrowth")),

    "industry/iron_ore": ({"block_tags": [*mc("iron_ores"), "c:ores/iron"]}, {"metal": 1}, founding("Industry")),
    "industry/copper_ore": ({"block_tags": [*mc("copper_ores"), "c:ores/copper"]}, {"metal": 1}, founding("Industry")),
    "industry/gold_ore": ({"block_tags": [*mc("gold_ores"), "c:ores/gold"]}, {"metal": 1}, founding("Industry")),
    "industry/coal_ore": ({"block_tags": [*mc("coal_ores"), "c:ores/coal"]}, {"heat": 1}, founding("Industry")),
    "industry/furnace": ({"blocks": mc("furnace", "blast_furnace", "smoker"), "block_tags": ["c:player_workstations/furnaces"]}, {"heat": 1, "metal": 1}, founding("Industry")),

    "energy/redstone_ore": ({"block_tags": [*mc("redstone_ores"), "c:ores/redstone"]}, {"charge": 1}, founding("Energy")),
    "energy/lightning_rod": ({"block_tags": mc("lightning_rods")}, {"charge": 1, "metal": 1}, founding("Energy")),
    "energy/crystal_cluster": ({"blocks": [f"{NS}:crystal_cluster"]}, {"charge": 1}, founding("Energy")),
    "energy/magma": ({"blocks": mc("magma_block")}, {"heat": 1}, founding("Energy")),
}

# The easy way for other mods and packs to add to hives (docs/COMPAT.md): whatever is in the block or entity type tag
# femtocraft:hive_study/<archetype> is a subject of that archetype, one subject for the whole tag. The aspect each gives is
# a first guess.
for _archetype, _aspect in {"Growth": "growth", "Fauna": "herd", "Industry": "metal", "Energy": "charge"}.items():
    _tag = f"{NS}:hive_study/{_archetype.lower()}"
    HIVE_SUBJECTS[f"{_archetype.lower()}/various"] = ({"block_tags": [_tag], "entity_tags": [_tag]}, {_aspect: 1}, founding(_archetype))

# What hives breed their nanites from, by archetype (data/femtocraft/femtocraft/hive_food): items, and nanites from one of
# them. Energy hives draw power instead. First guesses.
# AI-DESIGN: hive-foods
HIVE_FOODS = {
    "growth/scraps": ("Growth", {"item_tags": ["c:seeds", "minecraft:saplings", "minecraft:leaves"]}, 1),
    "growth/plants": ("Growth", {"item_tags": ["c:crops", "minecraft:small_flowers"], "items": mc("torchflower", "kelp", "bamboo", "vine", "sweet_berries", "brown_mushroom", "red_mushroom")}, 2),
    "growth/bulk": ("Growth", {"items": mc("hay_block", "melon", "pumpkin", "dried_kelp_block", "nether_wart_block", "moss_block")}, 12),
    "fauna/scraps": ("Fauna", {"items": mc("feather", "bone", "rotten_flesh", "string"), "item_tags": ["minecraft:eggs"]}, 1),
    "fauna/hide": ("Fauna", {"items": mc("leather", "rabbit_hide"), "item_tags": ["minecraft:wool"]}, 2),
    "fauna/meat": ("Fauna", {"item_tags": ["minecraft:meat", "minecraft:fishes"]}, 3),
    "industry/nuggets": ("Industry", {"item_tags": ["c:nuggets"]}, 1),
    "industry/raw_metal": ("Industry", {"item_tags": ["c:raw_materials"]}, 4),
    "industry/ingots": ("Industry", {"item_tags": ["c:ingots"]}, 6),
}

# Talents of hive cores (the same files as TALENTS): archetype, prerequisites, icon, effects, aspects (None for a taught
# talent, which a rare subject above teaches), exclusive group (None for none), name, description. First guesses:
# Growth and Fauna have trees, Industry and Energy stubs.
# AI-DESIGN: hive-talents
HIVE_TALENTS = {
    "growth/quick_harvest": ("Growth", [], "minecraft:iron_hoe", {"work_speed": 0.1}, {"growth": 1, "harvest": 1}, None,
                             "Quick Harvest", "Linked machines work a little faster."),
    "growth/wide_roots": ("Growth", ["growth/quick_harvest"], "minecraft:hanging_roots", {"link_capacity": 2}, {"growth": 2, "harvest": 2}, "growth_habit",
                          "Wide Roots", "The hive spreads out and supports more machines."),
    "growth/rich_sap": ("Growth", ["growth/quick_harvest"], "minecraft:honey_bottle", {"work_speed": 0.25}, {"growth": 2, "harvest": 2}, "growth_habit",
                        "Rich Sap", "The hive pours itself into the machines it has."),
    "growth/runners": ("Growth", ["growth/wide_roots"], "minecraft:vine", {"link_range": 8}, {"growth": 1, "timber": 1}, None,
                       "Runners", "Machines can link from further away."),
    "growth/heartwood": ("Growth", ["growth/rich_sap"], "minecraft:stripped_oak_log", {"nanite_cost": -0.2}, {"timber": 2}, None,
                         "Heartwood", "Linked machines use fewer nanites."),
    "growth/barbed_stems": ("Growth", ["growth/quick_harvest"], "minecraft:sweet_berries", {"nanite_cost": -0.1}, {"thorn": 1}, None,
                            "Barbed Stems", "Nothing is taken that is not needed: linked machines use fewer nanites."),
    "growth/dry_roots": ("Growth", ["growth/barbed_stems"], "minecraft:dead_bush", {"nanite_cost": -0.15}, {"arid": 2, "thorn": 1}, None,
                         "Dry Roots", "The hive gets by on very little, and so do its machines."),
    "growth/pollen_sense": ("Growth", [], "minecraft:dandelion", {"study_radius": 4}, {"bloom": 1}, None,
                            "Pollen Sense", "The hive notices subjects further away."),
    "growth/full_bloom": ("Growth", ["growth/pollen_sense"], "minecraft:peony", {"breed_rate": 0.5}, {"bloom": 2, "growth": 1}, None,
                          "Full Bloom", "The hive breeds nanites faster."),
    "growth/mycelial_web": ("Growth", ["growth/pollen_sense"], "minecraft:brown_mushroom", {"study_speed": 0.25, "link_capacity": 1}, {"fungus": 2}, None,
                            "Mycelial Web", "Threads under everything: faster studies, and room for another machine."),
    "growth/overgrowth": ("Growth", ["growth/full_bloom"], "minecraft:moss_block", {"link_capacity": 2}, {"growth": 3, "timber": 2, "tide": 1}, None,
                          "Overgrowth", "The hive supports more machines."),
    "growth/drifting_spores": ("Growth", [], "minecraft:spore_blossom", {"link_range": 16}, None, "growth_gift",
                               "Drifting Spores", "Learned from the spore blossom: the hive's reach drifts far on the air."),
    "growth/withering_bloom": ("Growth", [], "minecraft:wither_rose", {"work_speed": 0.4, "breed_rate": -0.5}, None, "growth_gift",
                               "Withering Bloom", "Learned from the wither rose: linked machines race, and the hive breeds slowly."),

    "fauna/herd_instinct": ("Fauna", [], "minecraft:lead", {"link_capacity": 1}, {"herd": 1}, None,
                            "Herd Instinct", "The hive supports another machine."),
    "fauna/pack": ("Fauna", ["fauna/herd_instinct"], "minecraft:bone", {"link_capacity": 2}, {"herd": 2, "hunt": 1}, "fauna_temper",
                   "Pack", "The hive supports more machines."),
    "fauna/alpha": ("Fauna", ["fauna/herd_instinct"], "minecraft:goat_horn", {"work_speed": 0.25}, {"herd": 1, "vigor": 2}, "fauna_temper",
                    "Alpha", "The hive drives the machines it has harder."),
    "fauna/litter": ("Fauna", ["fauna/herd_instinct"], "minecraft:egg", {"breed_rate": 0.5}, {"herd": 2}, None,
                     "Litter", "The hive breeds nanites faster."),
    "fauna/thick_hide": ("Fauna", ["fauna/herd_instinct"], "minecraft:leather", {"nanite_cost": -0.15}, {"fleece": 1, "hide": 1}, None,
                         "Thick Hide", "Linked machines use fewer nanites."),
    "fauna/hibernation": ("Fauna", ["fauna/thick_hide"], "minecraft:sweet_berries", {"nanite_cost": -0.15}, {"hide": 1, "vigor": 1}, None,
                          "Hibernation", "Linked machines use fewer nanites still."),
    "fauna/great_herd": ("Fauna", ["fauna/litter"], "minecraft:hay_block", {"link_capacity": 2}, {"herd": 3, "vigor": 1}, None,
                         "Great Herd", "The hive supports more machines."),
    "fauna/quick_blood": ("Fauna", [], "minecraft:rabbit_foot", {"study_speed": 0.25}, {"swift": 1}, None,
                          "Quick Blood", "The hive studies faster."),
    "fauna/long_stride": ("Fauna", ["fauna/quick_blood"], "minecraft:saddle", {"link_range": 8}, {"swift": 2}, None,
                          "Long Stride", "Machines can link from further away."),
    "fauna/wings": ("Fauna", ["fauna/quick_blood"], "minecraft:feather", {"study_radius": 6}, {"flight": 2}, None,
                    "Wings", "The hive notices subjects further away."),
    "fauna/ancient_scent": ("Fauna", [], "minecraft:sniffer_egg", {"study_radius": 8, "study_speed": 0.5}, None, "fauna_gift",
                            "Ancient Scent", "Learned from the sniffer: the hive finds what others miss, and studies it fast."),
    "fauna/regrowth": ("Fauna", [], "minecraft:axolotl_bucket", {"breed_rate": 1.0}, None, "fauna_gift",
                       "Regrowth", "Learned from the axolotl: the hive replaces what it loses twice as fast."),

    "industry/true_bearings": ("Industry", [], "minecraft:iron_nugget", {"work_speed": 0.1}, {"heat": 1, "metal": 1}, None,
                               "True Bearings", "Linked machines work a little faster."),
    "industry/long_lines": ("Industry", ["industry/true_bearings"], "minecraft:rail", {"link_capacity": 2}, {"metal": 3}, "industry_line",
                            "Long Lines", "The hive supports more machines."),
    "industry/hot_forge": ("Industry", ["industry/true_bearings"], "minecraft:blast_furnace", {"work_speed": 0.25}, {"heat": 1, "metal": 2}, "industry_line",
                           "Hot Forge", "The hive drives the machines it has harder."),

    "energy/first_spark": ("Energy", [], "minecraft:redstone", {"work_speed": 0.1}, {"charge": 1}, None,
                           "First Spark", "Linked machines work a little faster."),
    "energy/wide_field": ("Energy", ["energy/first_spark"], "minecraft:lightning_rod", {"link_capacity": 1, "link_range": 8}, {"charge": 2, "metal": 1}, "energy_field",
                          "Wide Field", "The hive reaches further and supports another machine."),
    "energy/slow_burn": ("Energy", ["energy/first_spark"], "minecraft:magma_block", {"nanite_cost": -0.2}, {"charge": 1, "heat": 2}, "energy_field",
                         "Slow Burn", "Linked machines use fewer nanites."),
}


# --- Nanite arts (DECISIONS D30) ---
# Microstructures (data/femtocraft/femtocraft/microstructure/<id>.json, arts/Microstructures.kt): color, icon, name, description.
# AI-DESIGN: arts-content
MICROSTRUCTURES = {
    "capillaries": ("#E6505A", "minecraft:vine", "Capillaries", "Channels too fine to see, that draw water uphill."),
    "fibre_scaffold": ("#C89650", "minecraft:oak_log", "Fibre Scaffold", "Strands laid across each other, light and stiff."),
    "collagen_weave": ("#F0B4A0", "minecraft:leather", "Collagen Weave", "A cloth that gives and does not tear."),
    "mineral_mesh": ("#B4C3D2", "minecraft:iron_ingot", "Mineral Mesh", "A lattice of metal, one grain thick."),
    "protein_strands": ("#F078B4", "minecraft:beef", "Protein Strands", "Coils that pull themselves back into shape."),
    "gel_matrix": ("#78E696", "minecraft:slime_ball", "Gel Matrix", "Mostly water, and still it holds together."),
    "luminous_cells": ("#FAF06E", "minecraft:glow_berries", "Luminous Cells", "Small rooms with a light on inside."),
    "conductive_filaments": ("#FF7828", "minecraft:redstone", "Conductive Filaments", "Threads that carry a charge and forget nothing."),
    "crystal_grains": ("#AA78FA", "minecraft:amethyst_shard", "Crystal Grains", "The same corner, repeated without end."),
}


def _of(kind, *names):
    return [f"{kind}/{n}" for n in names]


# What a dismantling plate makes of things (.../dissolution/<id>.json, arts/Dissolution.kt): what they match, the microstructures
# one of them leaves, and the hive subjects any one of which makes it known; ticks if not the default.
# AI-DESIGN: arts-content
DISSOLUTIONS = {
    "growth/crops": ({"item_tags": ["c:crops"]}, {"fibre_scaffold": 1, "gel_matrix": 1}, _of("growth", "wheat", "carrots", "potatoes", "beetroots", "crops")),
    "growth/seeds": ({"item_tags": ["c:seeds"]}, {"protein_strands": 1}, _of("growth", "wheat", "beetroots", "crops")),
    "growth/canes": ({"items": mc("sugar_cane", "bamboo")}, {"capillaries": 2, "fibre_scaffold": 1}, _of("growth", "sugar_cane", "bamboo")),
    "growth/water_plants": ({"items": mc("kelp", "lily_pad")}, {"capillaries": 1, "gel_matrix": 2}, _of("growth", "kelp", "lily_pad")),
    "growth/leaves": ({"item_tags": mc("leaves")}, {"capillaries": 1}, _of("growth", "saplings", "logs")),
    "growth/saplings": ({"item_tags": mc("saplings")}, {"capillaries": 1, "fibre_scaffold": 1}, _of("growth", "saplings", "logs")),
    "growth/logs": ({"item_tags": mc("logs")}, {"fibre_scaffold": 4}, _of("growth", "saplings", "logs")),
    "growth/vine": ({"items": mc("vine")}, {"capillaries": 3}, _of("growth", "vines")),
    "growth/flowers": ({"item_tags": mc("small_flowers"), "items": mc("sunflower", "lilac", "rose_bush", "peony")}, {"capillaries": 1, "luminous_cells": 1}, _of("growth", "flowers", "tall_flowers")),
    "growth/cactus": ({"items": mc("cactus")}, {"capillaries": 1, "gel_matrix": 2}, _of("growth", "cactus")),
    "growth/mushrooms": ({"items": mc("brown_mushroom", "red_mushroom")}, {"gel_matrix": 2}, _of("growth", "mushrooms")),
    "growth/nether_wart": ({"items": mc("nether_wart")}, {"gel_matrix": 1, "luminous_cells": 1}, _of("growth", "nether_wart")),
    "growth/sweet_berries": ({"items": mc("sweet_berries")}, {"gel_matrix": 1}, _of("growth", "sweet_berries")),
    "growth/glow_berries": ({"items": mc("glow_berries")}, {"luminous_cells": 3}, _of("growth", "vines", "sweet_berries")),

    "fauna/hide": ({"items": mc("leather", "rabbit_hide")}, {"collagen_weave": 3}, _of("fauna", "cow", "horse", "llama", "mooshroom", "rabbit")),
    "fauna/meat": ({"item_tags": mc("meat")}, {"protein_strands": 3}, _of("fauna", "cow", "pig", "sheep", "chicken", "mooshroom", "rabbit")),
    "fauna/fishes": ({"item_tags": mc("fishes")}, {"protein_strands": 2, "gel_matrix": 1}, _of("fauna", "fish")),
    "fauna/wool": ({"item_tags": mc("wool")}, {"fibre_scaffold": 2}, _of("fauna", "sheep", "llama")),
    "fauna/feather": ({"items": mc("feather")}, {"fibre_scaffold": 1, "protein_strands": 1}, _of("fauna", "chicken", "parrot")),
    "fauna/eggs": ({"item_tags": mc("eggs")}, {"protein_strands": 2}, _of("fauna", "chicken")),
    "fauna/bone": ({"items": mc("bone")}, {"mineral_mesh": 1, "collagen_weave": 1}, _of("fauna", "wolf", "fox", "cat")),
    "fauna/honeycomb": ({"items": mc("honeycomb")}, {"crystal_grains": 1, "gel_matrix": 1}, _of("fauna", "bee")),
    "fauna/cattle": ({"entities": mc("cow", "mooshroom")}, {"collagen_weave": 8, "protein_strands": 8, "capillaries": 4}, _of("fauna", "cow", "mooshroom"), 100),
    "fauna/pig": ({"entities": mc("pig")}, {"protein_strands": 10, "collagen_weave": 4, "capillaries": 4}, _of("fauna", "pig"), 100),
    "fauna/woolly": ({"entities": mc("sheep", "llama", "trader_llama", "goat")}, {"protein_strands": 6, "fibre_scaffold": 6, "capillaries": 4}, _of("fauna", "sheep", "llama", "goat"), 100),
    "fauna/birds": ({"entities": mc("chicken", "parrot")}, {"protein_strands": 5, "fibre_scaffold": 3, "capillaries": 2}, _of("fauna", "chicken", "parrot"), 60),
    "fauna/horses": ({"entities": mc("horse", "donkey", "mule")}, {"protein_strands": 12, "collagen_weave": 8, "capillaries": 6}, _of("fauna", "horse"), 140),
    "fauna/rabbit": ({"entities": mc("rabbit")}, {"collagen_weave": 3, "protein_strands": 3, "capillaries": 1}, _of("fauna", "rabbit"), 60),
    "fauna/hunters": ({"entities": mc("fox", "wolf", "cat", "ocelot")}, {"protein_strands": 6, "luminous_cells": 3, "capillaries": 2}, _of("fauna", "fox", "wolf", "cat"), 80),
    "fauna/bee": ({"entities": mc("bee")}, {"crystal_grains": 2, "gel_matrix": 2, "protein_strands": 1}, _of("fauna", "bee"), 60),
    "fauna/fish": ({"entities": mc("cod", "salmon", "tropical_fish", "pufferfish")}, {"protein_strands": 3, "gel_matrix": 3}, _of("fauna", "fish"), 60),
    "fauna/axolotl": ({"entities": mc("axolotl")}, {"gel_matrix": 8, "protein_strands": 4, "luminous_cells": 2}, _of("fauna", "axolotl"), 80),

    "industry/iron": ({"items": mc("raw_iron", "iron_ingot")}, {"mineral_mesh": 4}, _of("industry", "iron_ore", "furnace")),
    "industry/copper": ({"items": mc("raw_copper", "copper_ingot")}, {"mineral_mesh": 2, "conductive_filaments": 1}, _of("industry", "copper_ore", "furnace")),
    "industry/gold": ({"items": mc("raw_gold", "gold_ingot")}, {"conductive_filaments": 5}, _of("industry", "gold_ore", "furnace")),
    "industry/coal": ({"item_tags": mc("coals")}, {"crystal_grains": 1}, _of("industry", "coal_ore")),

    "energy/redstone": ({"items": mc("redstone")}, {"conductive_filaments": 2}, _of("energy", "redstone_ore")),
    "energy/crystal": ({"items": [*mc("amethyst_shard"), f"{NS}:crackling_dust"]}, {"crystal_grains": 3}, _of("energy", "crystal_cluster")),
    "energy/magma": ({"items": mc("magma_block")}, {"luminous_cells": 2, "mineral_mesh": 1}, _of("energy", "magma")),
}

# What a sneaking nanite host turns into something else by touch (.../conversion/<id>.json, arts/Conversions.kt).
# AI-DESIGN: arts-content
CONVERSIONS = {
    "dismantling_plate": {"from": {"blocks": mc("cauldron")}, "to": f"{NS}:dismantling_plate", "nanites": 6, "ticks": 80},
    "microstructure_vessel": {"from": {"items": mc("glass_bottle")}, "to": f"{NS}:microstructure_vessel", "nanites": 1},
    "catalyst_stand": {"from": {"blocks": mc("flower_pot")}, "to": f"{NS}:catalyst_stand", "nanites": 2, "ticks": 40},
    "integration_table": {"from": {"blocks": mc("crafting_table")}, "above": {"blocks": mc("amethyst_cluster")}, "to": f"{NS}:integration_table", "nanites": 10, "ticks": 120},
}
# The technology all of them need (tools/technologies.json).
# AI-DESIGN: arts-technology
ARTS_TECHNOLOGY = f"{NS}:nanite_arts"

PHASES = {"attune": "Attuning", "weave": "Weaving", "set": "Setting"}


def phases(attune, weave, set_):
    return [{"kind": f"{NS}:{k}", "ticks": n} for k, n in zip(PHASES, (attune, weave, set_))]


# What an integration table makes (.../integration/<id>.json, arts/Integrations.kt).
# AI-DESIGN: arts-items
INTEGRATIONS = {
    "capillary_bucket": {
        "input": "minecraft:bucket", "catalysts": mc("vine", "copper_ingot", "kelp"), "microstructures": {"capillaries": 16, "gel_matrix": 6},
        "power": 2000, "nanites": {"Growth": 4}, "phases": phases(60, 160, 60), "result": {"id": f"{NS}:capillary_bucket"}, "instability": 8},
    "wary_lantern": {
        "input": "minecraft:lantern", "catalysts": mc("spider_eye", "amethyst_shard"), "microstructures": {"luminous_cells": 8, "conductive_filaments": 8},
        "power": 2000, "nanites": {"Archive": 4}, "phases": phases(60, 120, 60), "result": {"id": f"{NS}:wary_lantern"}, "instability": 10},
    # Half of what a crafted shell still needs from a host is in it already, and nothing it is made of comes from a rift.
    "hive_core_shell": {
        "input": "minecraft:honeycomb_block", "catalysts": mc("iron_ingot", "amethyst_shard", "leather"), "microstructures": {"mineral_mesh": 12, "collagen_weave": 6, "crystal_grains": 6},
        "power": 3000, "nanites": {"Archive": 6}, "phases": phases(80, 200, 80),
        "result": {"id": f"{NS}:hive_core_shell", "components": {f"{NS}:hive_core_fill": 25}}, "instability": 12},
    "self_mending": {
        "input": "#minecraft:enchantable/durability", "catalysts": mc("slime_ball", "leather", "honeycomb", "iron_ingot"), "microstructures": {"protein_strands": 16, "gel_matrix": 8},
        "power": 5000, "nanites": {"Fauna": 6}, "phases": phases(80, 160, 160), "weave": f"{NS}:self_mending", "instability": 20},
    "wall_grip": {
        "input": "#minecraft:enchantable/foot_armor", "catalysts": mc("spider_eye", "string", "slime_ball"), "microstructures": {"collagen_weave": 8, "fibre_scaffold": 12, "protein_strands": 6},
        "power": 4000, "nanites": {"Fauna": 6}, "phases": phases(80, 160, 80), "weave": f"{NS}:wall_grip", "instability": 16},
    "luminous_eyes": {
        "input": "#minecraft:enchantable/head_armor", "catalysts": mc("golden_carrot", "glow_ink_sac", "spider_eye"), "microstructures": {"luminous_cells": 16, "conductive_filaments": 6},
        "power": 4000, "nanites": {"Energy": 6}, "phases": phases(80, 160, 80), "weave": f"{NS}:luminous_eyes", "instability": 16},
}
WEAVES = {
    "self_mending": ("Self-mending", "Repairs itself slowly while carried"),
    "wall_grip": ("Wall grip", "Walk against a wall to climb it, sneak to hang on"),
    "luminous_eyes": ("Luminous eyes", "See where it is dark"),
    "supple_edge": ("Supple edge", "Lasts twice as long"),
    "crystalline_edge": ("Crystalline edge", "Mines what diamond does"),
    "swift_edge": ("Swift edge", "Digs half as fast again"),
    "keen_edge": ("Keen edge", "Digs faster still, by its old speed again"),
}


def clear_json(folder):
    """Empties a generated data folder, so an entry taken out of its table does not stay behind."""
    for root, _, files in os.walk(folder):
        for f in files:
            os.remove(os.path.join(root, f))


def hives(lang):
    """Aspects and hive subjects; the talents that go with them are written by talents()."""
    def ids(amounts):
        return {f"{NS}:{a}": n for a, n in sorted(amounts.items())}

    folder = os.path.join(DATA, NS, "aspect")
    clear_json(folder)
    for key, (color, icon, name, desc) in ASPECTS.items():
        write(os.path.join(folder, f"{key}.json"), {"color": color, "icon": icon})
        lang[f"aspect.{NS}.{key}"] = name
        lang[f"aspect.{NS}.{key}.desc"] = desc
    folder = os.path.join(DATA, NS, "hive_subject")
    clear_json(folder)
    for key, (match, aspects, extra) in HIVE_SUBJECTS.items():
        write(os.path.join(folder, f"{key}.json"), {"match": match, **extra, "aspects": ids(aspects)})
    folder = os.path.join(DATA, NS, "hive_food")
    clear_json(folder)
    for key, (archetype, match, nanites) in HIVE_FOODS.items():
        write(os.path.join(folder, f"{key}.json"), {"archetype": archetype, "match": match, "nanites": nanites})
    # Another mod's own subject, as in docs/COMPAT.md, loaded only in dev runs for the game tests.
    write(os.path.join(ROOT, "data", "femtocraft_compat_test", NS, "hive_subject", "machine.json"), {
        "neoforge:conditions": [{"type": "itszulib:dev_environment"}, {"type": "neoforge:mod_loaded", "modid": "itszulib"}],
        "match": {"blocks": ["itszulib:dev_machine"]}, **founding("Industry"), "aspects": ids({"metal": 1, "heat": 1})})


def arts(lang):
    def ids(amounts):
        return {f"{NS}:{a}": n for a, n in sorted(amounts.items())}

    def table(kind, entries):
        folder = os.path.join(DATA, NS, kind)
        clear_json(folder)
        for key, obj in entries.items():
            write(os.path.join(folder, f"{key}.json"), obj)

    table("microstructure", {key: {"color": color, "icon": icon} for key, (color, icon, _, _) in MICROSTRUCTURES.items()})
    for key, (_, _, name, desc) in MICROSTRUCTURES.items():
        lang[f"microstructure.{NS}.{key}"] = name
        lang[f"microstructure.{NS}.{key}.desc"] = desc
    table("dissolution", {key: {"match": match, "microstructures": ids(leaves), "subjects": [f"{NS}:{s}" for s in subjects], **({"ticks": ticks[0]} if ticks else {})}
                          for key, (match, leaves, subjects, *ticks) in DISSOLUTIONS.items()})
    table("conversion", {key: {**c, "technology": ARTS_TECHNOLOGY} for key, c in CONVERSIONS.items()})
    table("integration", {key: {**i, "microstructures": ids(i["microstructures"])} for key, i in INTEGRATIONS.items()})
    for key, name in PHASES.items():
        lang[f"integration.phase.{NS}.{key}"] = name
    for key, (name, desc) in WEAVES.items():
        lang[f"weave.{NS}.{key}"] = name
        lang[f"weave.{NS}.{key}.desc"] = desc


def talents(lang):
    folder = os.path.join(DATA, NS, "talent")
    clear_json(folder)
    for key, (archetype, pre, icon, effects, aspects, group, name, desc) in HIVE_TALENTS.items():
        obj = {"archetype": archetype, "prerequisites": [f"{NS}:{p}" for p in pre], "icon": icon,
               "effects": {f"{NS}:{stat}": amount for stat, amount in effects.items()}}
        if aspects is None:
            obj["taught"] = True
        else:
            obj["aspects"] = {f"{NS}:{a}": n for a, n in sorted(aspects.items())}
        if group:
            obj["exclusive_group"] = group
        write(os.path.join(folder, f"{key}.json"), obj)
        lang[f"talent.{NS}.{key.replace('/', '.')}"] = name
        lang[f"talent.{NS}.{key.replace('/', '.')}.desc"] = desc
    for key, (archetype, pre, cost, icon, effects, group, name, desc) in TALENTS.items():
        obj = {"archetype": archetype, "prerequisites": [f"{NS}:{p}" for p in pre], "cost": cost, "icon": icon,
               "effects": {f"{NS}:{stat}": amount for stat, amount in effects.items()}}
        if group:
            obj["exclusive_group"] = group
        write(os.path.join(folder, f"{key}.json"), obj)
        lang[f"talent.{NS}.{key.replace('/', '.')}"] = name
        lang[f"talent.{NS}.{key.replace('/', '.')}.desc"] = desc
    for key, (name, short, desc) in ARCHETYPES.items():
        lang[f"nanite.{NS}.archetype.{key}"] = name
        lang[f"nanite.{NS}.archetype.{key}.short"] = short
        lang[f"nanite.{NS}.archetype.{key}.desc"] = desc
    for key, name in TALENT_STATS.items():
        lang[f"stat.{NS}.{key}"] = name


def main():
    lang = dict(LANG)
    talents(lang)
    hives(lang)
    arts(lang)
    microstructure_chip()
    chip_nodes()
    packed_cubes()
    item_glyphs()
    ore_crystal_textures()
    machine_lights_textures()
    power_cube_textures()
    front_glyphs()
    technologies(lang)
    tools = {}
    for name, entry in BLOCKS.items():
        display, kind, drops, tool = entry[:4]
        has_item = entry[4] if len(entry) > 4 else True
        write(os.path.join(ASSETS, "models", "block", f"{name}.json"), block_model(name, kind))
        for extra, model in extra_models(name, kind).items():
            write(os.path.join(ASSETS, "models", "block", f"{extra}.json"), model)
        write(os.path.join(ASSETS, "blockstates", f"{name}.json"), blockstate(name, kind))
        if has_item:
            item_model = {"type": "minecraft:model", "model": f"{NS}:block/{ITEM_MODELS.get(name, name)}"}
            if name in ITEM_TINTS:
                item_model["tints"] = [{"type": "minecraft:constant", "value": signed(ITEM_TINTS[name])}]
            elif kind[0] == "machine":
                item_model["tints"] = [{"type": "minecraft:constant", "value": signed(MACHINE_TINT)}]
            if name == "microstructure_cartridge":
                # What it holds, as a block in its colour (client/FemtoTints.CartridgeTint).
                model = block_model(name, kind)
                model["textures"]["fill"] = f"{NS}:block/microstructure_cubes"
                model["elements"].append({"from": [4.8, 4, 4.8], "to": [11.2, 13.6, 11.2], "faces": {d: {"texture": "#fill", "tintindex": 0} for d in ("north", "south", "east", "west")}})
                write(os.path.join(ASSETS, "models", "item", f"{name}.json"), model)
                item_model = {"type": "minecraft:model", "model": f"{NS}:item/{name}", "tints": [{"type": f"{NS}:cartridge"}]}
            if kind[0] == "lantern":
                # Vanilla's flat lantern icon, in soul fire.
                item_model = {"type": "minecraft:model", "model": "minecraft:item/soul_lantern"}
            write(os.path.join(ASSETS, "items", f"{name}.json"), {"model": item_model})
        lang[f"block.{NS}.{name}"] = display
        write(os.path.join(DATA, "loot_table", "blocks", f"{name}.json"), loot(name, drops))
        if tool:
            tools.setdefault(tool, []).append(f"{NS}:{name}")
    # Particle sprites: 8 frames each, sliced from v3's textures/particles/particles.png (row 0 power, row 1 nanite).
    for particle in ("power", "nanite"):
        write(os.path.join(ASSETS, "particles", f"{particle}.json"), {"textures": [f"{NS}:{particle}_{i}" for i in range(8)]})
    for name, model in part_models().items():
        write(os.path.join(ASSETS, "models", "block", "part", f"{name}.json"), model)
    for name, (display, texture) in ITEMS.items():
        lang[f"item.{NS}.{name}"] = display
        if name in PIECES:
            for model, made in ((name, piece_model(name)), (f"{name}_fill", piece_fill_model(name))):
                write(os.path.join(ASSETS, "items", f"{model}.json"), {"model": {"type": "minecraft:model", "model": f"{NS}:item/{model}"}})
                write(os.path.join(ASSETS, "models", "item", f"{model}.json"), made)
            continue
        if name == "power_crystal":
            write(os.path.join(ASSETS, "items", f"{name}.json"), power_crystal_item())
            for size in ["small", "medium", "large"]:
                write(os.path.join(ASSETS, "models", "item", f"power_crystal_{size}.json"),
                      {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/itemcrystal_{size}"}})
            continue
        if name == "configurator":
            write(os.path.join(ASSETS, "items", f"{name}.json"), configurator_item())
            for mode in ["item", "fluid", "nanite"]:
                write(os.path.join(ASSETS, "models", "item", f"configurator_{mode}.json"),
                      {"parent": "minecraft:item/handheld", "textures": {"layer0": f"{NS}:item/itemconfigurator_{mode}"}})
            continue
        if name == "hive_core":
            # The heart in the core's archetype colour (client/FemtoTints.HiveCoreTint).
            write(os.path.join(ASSETS, "models", "item", f"{name}.json"),
                  {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/hive_core_shell", "layer1": f"{NS}:item/hive_core_heart"}})
            write(os.path.join(ASSETS, "items", f"{name}.json"), {"model": {
                "type": "minecraft:model", "model": f"{NS}:item/{name}",
                "tints": [{"type": "minecraft:constant", "value": -1}, {"type": f"{NS}:hive_core"}]}})
            continue
        if texture.startswith("packed:"):
            block = texture[7:]
            if block in ("mining_rig", "field_tender"):
                write(os.path.join(ASSETS, "items", f"{name}.json"), {"model": {"type": "minecraft:model", "model": f"{NS}:block/{block}"}})
                continue
            if block == "nano_cube":
                write(os.path.join(ASSETS, "items", f"{name}.json"), {"model": {
                    "type": "minecraft:model", "model": f"{NS}:block/{block}",
                    "tints": [{"type": "minecraft:constant", "value": signed(ITEM_TINTS[name])}]}})
                continue
            write(os.path.join(ASSETS, "models", "item", f"{name}.json"), packed_model(BLOCKS[block][1], 3))
            write(os.path.join(ASSETS, "items", f"{name}.json"), {"model": {"type": "minecraft:model", "model": f"{NS}:item/{name}"}})
            continue
        if texture.startswith("block:"):
            write(os.path.join(ASSETS, "items", f"{name}.json"), {"model": {"type": "minecraft:model", "model": f"{NS}:block/{texture[6:]}"}})
            continue
        write(os.path.join(ASSETS, "models", "item", f"{name}.json"),
              {"parent": "minecraft:item/handheld" if name in HANDHELD else "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/{texture}"}})
        write(os.path.join(ASSETS, "items", f"{name}.json"), {"model": {"type": "minecraft:model", "model": f"{NS}:item/{name}"}})
    for path, colors in PLACEHOLDERS.items():
        png(os.path.join(ASSETS, "textures", f"{path}.png"), colors[0], border=colors[1])
    for (reg, ns, path), values in TAGS.items():
        write(os.path.join(ROOT, "data", ns, "tags", reg, f"{path}.json"), {"replace": False, "values": values})
    for name, recipe in RECIPES.items():
        write(os.path.join(DATA, "recipe", f"{name}.json"), recipe)
    for path, obj in WORLDGEN.items():
        write(os.path.join(ROOT, "data", path), obj)
    mc_tags = os.path.join(ROOT, "data", "minecraft", "tags", "block", "mineable")
    for tool, blocks in tools.items():
        write(os.path.join(mc_tags, f"{tool}.json"), {"replace": False, "values": sorted(blocks)})
    write(os.path.join(ASSETS, "lang", "en_us.json"), dict(sorted(lang.items())))
    check_textures()


def packed_model(kind, n):
    """
    An n x n x n box of the cube [kind] as one model, for an item: the whole multiblock drawn at the size of one block,
    each of its blocks 1/n as big with the texture on every outer face (so a face shows n x n copies, as in the world).
    """
    assert kind[0] in ("cube_bottom_top", "windowed"), kind
    step = 16 / n
    side, top, bottom = (tex(kind[1]), tex(kind[2]), tex(kind[3]))
    elements = []
    for x in range(n):
        for y in range(n):
            for z in range(n):
                faces = {}
                for d, outer, texture in (("west", x == 0, "#side"), ("east", x == n - 1, "#side"), ("down", y == 0, "#bottom"),
                                          ("up", y == n - 1, "#top"), ("north", z == 0, "#side"), ("south", z == n - 1, "#side")):
                    if outer:
                        faces[d] = {"texture": texture, "uv": [0, 0, 16, 16]}
                if faces:
                    elements.append({"from": [round(x * step, 4), round(y * step, 4), round(z * step, 4)],
                                     "to": [round((x + 1) * step, 4), round((y + 1) * step, 4), round((z + 1) * step, 4)], "faces": faces})
    model = {"parent": "minecraft:block/block", "textures": {"particle": side, "side": side, "top": top, "bottom": bottom},
             "elements": elements}
    if kind[0] == "windowed":
        model["render_type"] = "minecraft:cutout"
    return model


def check_textures():
    """Fails if a generated model points at a texture that does not exist."""
    missing = []
    for folder in ("block", "block/part", "item"):
        for f in os.listdir(os.path.join(ASSETS, "models", folder)):
            if not f.endswith(".json"):
                continue
            with open(os.path.join(ASSETS, "models", folder, f), encoding="utf-8") as fh:
                textures = json.load(fh).get("textures", {})
            for ref in textures.values():
                if ref.startswith(f"{NS}:"):
                    path = os.path.join(ASSETS, "textures", ref[len(NS) + 1:] + ".png")
                    if not os.path.exists(path):
                        missing.append(f"{folder}/{f}: {ref}")
    if missing:
        raise SystemExit("Missing textures:\n  " + "\n  ".join(missing))


if __name__ == "__main__":
    main()
