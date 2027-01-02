# AI-generated art

Every texture an AI drew for Femtocraft. **All of it is to be replaced with real art before full release**
(maintainer, 2026-12-30).

Paths are under `src/main/resources/assets/femtocraft/textures/`. Each file also carries the mark itself, in a PNG text
comment ("AI-generated art: replace before full release"), and `AiArtTest` fails the build when this table and the marked
files differ.

| Texture | Used by | What it is now |
|---|---|---|
| `block/archive.png` | Archive (every face) | Flat dark blue square with a cyan border |
| `block/archive_interface_front.png` | Archive Interface front | Glyph: rings around a core |
| `block/autocrafter_front.png` | Autocrafter front | Glyph: a three by three grid |
| `block/crystal_focusing_chamber.png` | Crystal Focusing Chamber (every face) | Flat purple square with a darker border |
| `block/crystallizer_front.png` | Crystallizer front | Glyph: crystals in a tank |
| `block/mainframe_front.png` | Mainframe front | Glyph: a server rack |
| `block/microstructure_cubes.png` | What is on the shelves of Microstructure Drawers, tinted | Grey cubes side by side, eight by eight |
| `item/capillary_bucket.png` | Capillary Bucket | Glyph: a bucket with red channels |
| `item/cutting_edge.png` | Cutting Edge | Glyph: a dark pickaxe with a lit edge |
| `item/core_housing.png` | Core Housing | Glyph: a square metal frame around a hollow |
| `item/codex.png` | Archive Codex | Flat dark blue square with a cyan border |
| `item/crafting_template.png` | Crafting Template | Flat dark blue square with a green border |
| `item/mining_head_blank.png` | Blank Mining Head | Glyph: a drill bit |
| `item/mining_head.png` | Mining Head | Glyph: the bit with lit grooves and a diamond tip |
| `item/machine_core.png` | Machine Core | Glyph: the housing with a lit lattice in it |
| `item/hive_core_heart.png` | Hive Core (the gem, tinted by its kind) | Glyph: a grey gem |
| `item/hive_core_shell.png` | Hive Core Shell, Hive Core | Glyph: a metal ring around a hollow |
| `item/itemwrench.png` | Wrench | A grey border, nothing else |
| `models/block/atmospheric_arcing_horn.json` (a model, no PNG; `arcing_horn()` in `tools/gen_assets.py`) | Atmospheric Arcing Horn | Four rods leaning out from a stub, in the capacitor's and coil's textures. The maintainer dislikes the shape and the name (2026-12-31) |
| `models/block/integration_bench*.json` (models, no PNG; `integration_bench` in `tools/gen_assets.py`) | Integration Bench | A black table over nine blocks in nanoweave and substrate textures, amethyst studs and plate |
| the core of `models/block/obj/nanite_hive.obj` and `swarm_cluster.obj` (models, no PNG; `hive_core` in `tools/gen_obj.py`) | Nanite Hive, Nanite Swarm | Eight cells around a light, in place of v3's ball (DECISIONS D34). The frame and the textures are original |
| `models/block/obj/germination_chamber.obj` (a model, no PNG; `chamber` in `tools/gen_obj.py`) | Germination Chamber | v3's six-sided chamber squared off, with posts (DECISIONS D34). The textures are cut from the original |
| `models/block/obj/crystal_mount.obj` (a model, no PNG; `crystal_mount` in `tools/gen_obj.py`) | Crystal Mount | Claws and a stepped crystal in place of v3's grips and gem (DECISIONS D34). The plates and the texture are original |
| `models/block/obj/crystal_cluster.obj` (a model, no PNG; `crystal_cluster` in `tools/gen_obj.py`) | Crystal Cluster | Ten square crystals in place of v3's tapering ones (DECISIONS D34). The texture is original |
| the rings of `models/block/obj/power_sink.obj` and `power_pedestal.obj` (models, no PNG; `square_rings` in `tools/gen_obj.py`) | Power Sink, Power Pedestal | Square rings of light in place of v3's sphere, rings and rods (DECISIONS D34). The cage, the plates and the textures are original |
| `models/block/mining_rig*.json`, `models/block/part/mining_rig_*.json` (models, no PNG; `MINING_RIG` and `RIG_PARTS` in `tools/gen_assets.py`) | Mining Rig | A derrick of 3x3x3 blocks with a drill, nanoweave and substrate with vanilla amethyst, iron and diamond |
| `models/block/field_tender*.json`, `models/block/part/field_tender_*.json` (models, no PNG; `FIELD_TENDER` and `TENDER_PARTS` in `tools/gen_assets.py`) | Field Tender | A mast of three blocks with an arm of two rails, in the Mining Rig's textures |
| `models/block/lattice_pit*.json` (models, no PNG; `lattice_pit` in `tools/gen_assets.py`) | Lattice Pit | A nanoweave rim around a low substrate floor |
| `models/item/{lattice_link,lattice_brace,gel_cell,lattice_channel,crystal_seed}.json` and the same with `_fill` (models, no PNG; `PIECES` in `tools/gen_assets.py`) | Lattice pieces | Vanilla block textures in a substrate cage; `_fill` is what rises inside |
| `models/block/lattice_head.json`, `models/block/lattice_pump.json`, `models/block/lattice_gantry*.json`, `models/block/pressure_clamp.json` (models, no PNG; in `tools/gen_assets.py`) | Lattice Head, Lattice Pump, Lattice Gantry, Pressure Clamp | Substrate and nanoweave with vanilla sea lantern, copper, amethyst, iron and redstone |
| `models/block/microstructure_drawers*.json`, `models/block/drawer_port.json`, `models/block/nanite_port.json` (models, no PNG; in `tools/gen_assets.py`) | Microstructure Drawers, Drawer Port, Nanite Port | Four dark slots in a nanoweave grid with a substrate trim; nanoweave cubes with amethyst or sea lantern plugs |

## Replacing one

1. Save the new texture over the old file. `tools/gen_assets.py` leaves a texture without the mark alone.
2. Run `python3 tools/ai_art.py`. If the file is still listed, the editor kept the old comment: clear it with
   `python3 tools/ai_art.py --unmark <file>`.
3. Delete its row above, and its entry in `PLACEHOLDERS`, `FRONT_GLYPHS` or `ITEM_GLYPHS` in `tools/gen_assets.py`.

## Adding one

Textures drawn by `tools/gen_assets.py` are marked when written. Mark any other AI-made texture with
`python3 tools/ai_art.py --mark <file>`. Either way, add a row above. For AI-made art that is not a PNG (a model, a
sound), add a row too and say so; the mark and the test only cover PNGs.

## Not on the list

Checked on 2026-12-30 by comparing every texture, model and sound with the history from before the port (2015 to 2020)
and with the 1.7.10 alpha's repository (`Itszuvalex/Femtocraft-alpha-1`):

- **Original art**, unchanged: everything in `art/` but the chamber glass below, all sounds, and every texture not named
  here. The charging bases, coils, capacitor, Micro Logic Core and Orpheus Processor are pixel for pixel the alpha's
  (some doubled in size).
- **Made mechanically from original art**, so new art only needs the script run again: `block/chip_node_*.png` (cut from
  the chip items), `item/itemlogisticsmicrostructurechipbasic.png` (v3's nanite chip with purple pads), `item/*_ore_crystal.png` (the alpha's crystallite, `art/ItemCrystallite.png`, in each metal's colour), `block/machine_lights_*.png` (the machine colour layer grown by a pixel),
  `block/obj/germination_chamber_glass.png` (v3's colour texture made transparent), `block/obj/germination_chamber*.png` (square
  pictures cut from v3's six-sided ones, by `tools/gen_obj.py`), `particle/*.png` (slices of v3's
  sheet) and `models/block/obj/*.obj` (v3's models, converted by `tools/gen_obj.py`; but the hive's core, the chamber and the mount above),
  `block/orbital_equalizer*.png` (the alpha's, split into base and light),
  `block/obj/power_sink*.png` and `block/obj/power_pedestal.png` (v3's, their guide lines and holes filled, the sink's lights in grey).
- **Looks written as code or JSON** rather than art files: screen layouts and theme colours, the box models, and effects
  drawn by renderers.
- **Borrowed looks**: the item vault, fluid reservoir and nanite vault wear the repositories' original textures.
