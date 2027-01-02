# Adding other mods' content to nanite hives and arts

What hives study and eat, and what the nanite arts do with things, is datapack data, so a mod, a compatibility mod or a modpack can add to it with JSON files alone:
no code, and no dependency on Femtocraft. Files that a mod ships for Femtocraft are ignored when Femtocraft is missing.

## Counts already

Hives use the shared tags, so these need nothing: crops in `minecraft:crops`, saplings, logs and small flowers in the
vanilla tags, iron, copper, gold, coal and redstone ores in `c:ores/<name>`, and furnaces in `c:player_workstations/furnaces`.

## Count a block or animal for an archetype

Add it to the tag of the archetype: `growth`, `fauna`, `industry` or `energy`. Blocks go in
`data/femtocraft/tags/block/hive_study/<archetype>.json`, animals in `data/femtocraft/tags/entity_type/hive_study/<archetype>.json`:

```json
{
  "values": [
    { "id": "othermod:crusher", "required": false }
  ]
}
```

`"required": false` keeps the tag working when that mod is not installed. Everything in one tag is a single subject
(`femtocraft:<archetype>/various`): a team discovers it once and gets one aspect for it. A thing that a subject's tags already
match should not be tagged as well; the log names such ties at server start.

## Give it a subject of its own

For its own aspects, put a file in `data/<your namespace>/femtocraft/hive_subject/<name>.json`:

```json
{
  "neoforge:conditions": [{ "type": "neoforge:mod_loaded", "modid": "othermod" }],
  "match": { "blocks": ["othermod:crusher"] },
  "studied_by": ["Industry", "Archive"],
  "founds": "Industry",
  "aspects": { "femtocraft:metal": 1, "femtocraft:heat": 1 }
}
```

- `match` takes `blocks`, `block_tags`, `entities` and `entity_tags`. Something named directly beats a tag.
- `studied_by` with `Archive`, together with `founds`, lets it turn a new core into that archetype. Leave both out for things
  that only a founded hive studies.
- Optional: `study_time` in ticks (600), `teaches` (a taught talent) and `requires` (talents the core needs).
- The condition belongs in a compatibility mod or pack; a mod adding its own blocks does not need it.

New aspects go in `data/<ns>/femtocraft/aspect/<name>.json` and new talents in `data/<ns>/femtocraft/talent/<name>.json`, in the
format of Femtocraft's own files.

## Feed hives

Nuggets, raw ores, ingots, seeds, crops, meat and the like count through shared tags. For anything else, add
`data/<ns>/femtocraft/hive_food/<name>.json`:

```json
{ "archetype": "Industry", "match": { "items": ["othermod:steel_plate"] }, "nanites": 6 }
```

## Ores that make three ingots

The demolisher grinds an item in `c:ores/<name>` into two of the first item in `c:dusts/<name>`. For three, register a crystal item and put it in
the item tag `femtocraft:ore_crystals/<name>`: the crystallizer grows three of it from an ore, and the demolisher grinds each into one dust.
Raw ore in `c:raw_materials/<name>` works in both, for two thirds as much.

## Coal and magnets for generators

- Steam generators burn whatever a furnace does, so other mods' fuels work already. Those in the item tag `femtocraft:hot_fuels` (coal, its block and
  `c:dusts/coal`) give half again as much power.
- The Magnetohydrodynamic Generator burns what is in `femtocraft:plasma_fuels`, which holds `c:dusts/coal`.
- The Magnetic Induction Generator reads how strong a magnet a block is from the block data map `femtocraft:magnet`
  (`data/femtocraft/data_maps/block/magnet.json`; iron ore is 5, an iron block 45):

```json
{ "values": { "othermod:steel_block": 60, "#c:storage_blocks/nickel": 30 } }
```

## Nanite arts

Four more folders of JSON files, in the format of Femtocraft's own (`data/femtocraft/femtocraft/...`):

- `data/<ns>/femtocraft/dissolution/<name>.json`: what a dismantling plate makes of an item or creature. `subjects` are the hive
  subjects any one of which makes it known to a team; what matches no file is left alone.

  ```json
  { "match": { "items": ["othermod:rubber_log"] }, "microstructures": { "femtocraft:gel_matrix": 3 }, "subjects": ["femtocraft:growth/logs"] }
  ```

- `microstructure`: a new kind (`color`, `icon`; its name is the translation `microstructure.<ns>.<name>`).
- `conversion`: what a host's touch turns into what (`from`, optionally `above`, `to`, `nanites`, `ticks`, `technology`).
- `integration`: what an integration table makes (`input`, `catalysts`, `microstructures`, `power`, `nanites`, `phases`,
  `instability`, `technology`, and a `result` or a `weave` added to the input).

Items in the tag `femtocraft:takes_cutting_edge` can be made into a Cutting Edge in a lattice pit; for pickaxes about as good as iron, which it is from then on.

Blocks in the tag `femtocraft:steadies_integration` near an integration table lower its risk; near an integration bench they help to hold an open item. A mod's own weaves (what a woven
item does) are code: `Weaves.register`.

## Not open yet

The list of archetypes is fixed in code (`NaniteArchetypes`), nothing founds Utility or Military hives yet, and other mods'
machines cannot link to hives through a supported API.

Mistakes in any of these files are logged as errors when a server starts. The game test `other_mods_add_hive_subjects` covers the
tag and the subject from another namespace.
