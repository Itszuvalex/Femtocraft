# AI-made design choices

Content, numbers and names an AI chose for Femtocraft so there was something to play. **All of it is a placeholder, to be
replaced or confirmed by the maintainer** (maintainer, 2026-12-30). Art has its own list: [AI-ART.md](AI-ART.md).

Each choice is marked where it lives with a comment, `AI-DESIGN: <mark>`, and `AiDesignTest` fails the build when this
table and the marks differ. To see one, search for its mark.

| Mark | What was chosen | What it builds on that is the maintainer's |
|---|---|---|
| `technology-costs` | Research points per technology level, and the icons | The technologies: names, descriptions, levels and prerequisites are the 1.7.10 alpha's |
| `technology-items` | Items to hand in and rewards of three technologies | |
| `hive-technologies` | The four technologies that unlock hives (Growth, Fauna, Industry, Energy; in `tools/technologies.json`), Guided Swarms, and where they sit in the tree | That specializations may be locked behind research, and that a later technology lets players choose what a swarm brings |
| `archive-talents` | Every talent of the Archive tree: name, text, effect, cost, order and either/or pairs | That hosts have a talent tree, paid with points from research |
| `talent-stats` | The stats talents can change, and their values without talents (such as 4 machines a hive and a range of 16 blocks) | A hive supports a limited number of machines, with no falloff over distance |
| `hive-talents` | Every talent of the Growth, Fauna, Industry and Energy trees, including the four taught by rare subjects | That trees need aspects, and that a few rare subjects teach a talent |
| `aspects` | The 18 aspects: names, colours, icons, text | The idea, and Growth, Harvest, Arid and Thorn as examples |
| `hive-subjects` | What hives can study, which aspects each gives, what founds a hive | What each kind looks for (plants, animals, ores and machines, power sources) |
| `hive-foods` | What hives eat and how many nanites it makes | That a founded hive lives on matching material |
| `hive-numbers` | Hive speeds, distances, reserves, and 50 nanites for a core | Archive nanites are only the seed |
| `swarm-numbers` | Waiting times, odds, how long a pushed-out core lives, experience | How swarming works, and that it gives experience |
| `machine-links` | 125% work speed with nanites, one nanite a minute of work, the 50-nanite tank in a machine, linking to the nearest hive by itself, first linked first served | The optional boost in the nano furnace, demolisher and germination chamber |
| `arts-content` | The nine microstructures (names, colours, icons, text), what everything dissolves into and which discovery makes it known, and what turns into the plate, vessels, stands and table by touch | Things break down into microstructures ("capillaries"), crafting table plus amethyst cluster and glass bottles as examples, that known creatures dissolve too |
| `arts-numbers` | Speeds, sizes, distances and nanite costs of the plate, vessels, drawers, touch and table | |
| `arts-risk` | How risky an integration is, what raises and lowers it, and that the riskier it is, the larger the share of slips that are monumental | That a failure uses up the catalysts, and a monumental one destroys the item |
| `arts-items` | The six integrations and their costs: Capillary Bucket, Wary Lantern, hive core shell, self-mending, wall grip, luminous eyes | That results are magical items, armour and tools, or make other things such as hive cores easier |
| `arts-technology` | The Nanite Arts technology and its place in the tree | |
| `arts-lattice` | The first draft of the open, modify, close puzzle: its nodes, numbers, room, infusing speed and haste, what holding it open costs (nanites, how many, heat, closing itself, crystals sparing them), flaws and text, and the swift and keen edges | That it is a puzzle inside the item with nodes like a tech tree, that rushing or closing badly is how it fails (flaws rather than losing the item), and that the same item always has the same tree |
| `arts-grid` | The pit's first grid, the pieces (names, what fills them and how much, recipes), how each misbehaves and changes pressure, all pressure numbers, the locked spots and the flint in the slot, how strain works and its numbers, what rises in a last chance and how long it lasts, what its nodes add and take, every time and cost of building and running it, and its text | A grid with nodes, laid out in an open pit with piston sounds and movement; first arranging, then a run that has to be kept alive; empty pieces placed from the hand and filled from the drawers; nodes saying what they add and cost; risk and reward or large investments rather than only materials against failure, which costs materials first, then a locked-in effect, and the item once those are gone; too much pressure being a problem too; a last second or two to save the item or wake more nodes, with the board flashing |
| `arts-pit-head` | Names and recipes of the Lattice Gantry, Lattice Head, Lattice Pump and Pressure Clamp, that a run needs a head, five mounts and four corners, one more unit at a time per pump and three pumps at most, what a clamp holds and its power | A topper that builds upwards from the four corners and gives the upgrades a place to mount; particles and beams from it to what is filled, more heads to fill more at once, and a tower on a head for faster filling |
| `core-eating` | What eating a core gives back | Eating a core to recycle it |
| `host-body` | How many Archive nanites a host keeps, how fast they grow back, the hunger | The player as host of tier 0 nanites |
| `archive-research` | The Archive's research speed, points per nanite, reach | One research focus per team |
| `multiblock-costs` | What the Archive, integration bench, lattice pit, item vault, fluid reservoir, nanite vault, Nano Cube and Magnetohydrodynamic Generator cost to build | Their being frame multiblocks (the germination chamber's cost is v3's) |
| `vault-sizes` | How much the three storage multiblocks hold | |
| `computation` | FLOPS, power and heat of the two processors, mainframe heat, FLOPS per research point | Computers turning power into FLOPS (v3), and the processors' names and textures (the alpha) |
| `autocrafter-costs` | FLOPS and power per craft, battery | The autocrafter itself, and its buffer of 4 crafts |
| `lightning` | Power from a lightning strike | Lightning on the charging pole; its other numbers are the alpha's, except its bigger battery |
| `power-arcs` | Arcs between charging poles: reach, how often, how long, 15 times the poles' own power, the horn on top and its name; the technology Climbing Arcs and its place in the tree (`tools/technologies.json`); that research is needed to place a horn, not to craft it | Arcs like a Jacob's ladder between two towers near each other, with a surge of power while they last; a topper or research as options |
| `power-cubes` | How much the Micro Cube and Nano Cube hold, and how much they take or give a tick | The two cubes (the alpha's, with smaller capacities), and what the Nano Cube is built like |
| `power-gates` | How much a gate between wired and wireless power, and the Orbital Equalizer, holds and passes a tick; the gates' names (from the file names of the v3 models they use) and which model is which gate; that conduits attach only to their plates | Two separate one-way blocks, each a full wireless node; one much more expensive block kept at half charge (the Orbital Equalizer's name and texture are the alpha's) |
| `coal-power` | How much power the Steam Generator and the Magnetohydrodynamic Generator make of a fuel, how fast, with how much water, what they hold and pass on, and that coal gives half again as much as other fuels (D43) | That coal needs a use, such as power (maintainer, 2027-01-02); the two generators, the large one's battery, and that steam generators against it add a third of its power each, are the alpha's |
| `induction-power` | Power from a passing magnet, how fast it leaves, and the magnet strength of iron blocks and raw iron blocks (nine ingots' worth; D43) | The Magnetic Induction Generator, its battery and its technology, and the strengths of iron ore and lodestone, are the alpha's |
| `infusion` | One nanite and two microstructures per activated ingot, the reach of 3 blocks, 16 of each kind in the tank, the technology an infuser needs (D37) | The ingredients: Industry nanites and mineral mesh, Energy nanites and conductive filaments |
| `microstructure-transport` | How much a cartridge, a chip, the infuser and the Crystallizer hold and move, and the recipes of the cartridge and the chip (D40) | That microstructures can be carried by hand in a cartridge and by logistics conduits (maintainer, 2027-01-02) |
| `machine-cores` | The machine core's grid, its nodes and what they do for a machine, the housing's recipe (D39) | That a core solved by hand in the pit is required for the best machines (maintainer, 2027-01-02) |
| `crystallizer` | The Crystallizer's numbers (water, nanites, time), the mineral mesh it leaves, the technology it needs (D37) | Ore to 3 crystals to 3 dust to 3 ingots; the name is from the alpha's Micro Crystallizer |
| `recipes` | The wrench, the Nanite Infuser, the Crystallizer, and every crafting recipe from the atmospheric charging base to the hive, with the crystal power conduit, the Micro Cube (in the alpha's pattern), the two power gates, the Orbital Equalizer, the Steam Generator and the Magnetic Induction Generator (the last in the alpha's pattern) | The other recipes are v3's |
| `flavour-text` | The line a new host reads, and other descriptions and messages written since the port | "WE ARE THE ARCHIVE" (Draft 1) |

## Not sure

Neither the code nor the design log says who chose these, so they have no mark:

- The processors' numbers are marked under `computation`, but some may be the alpha's.
- Which of the four hive technologies' prerequisites were discussed, if any.
- How often lightning strikes the charging pole (about once a minute).
- The logistics chips' filter size (nine entries) and the frame multiblocks' 3x3x3 shape.

## Not on the list

- **The maintainer's**: what v3 and the alpha had (machines, power, crystals, rifts, nanite infusion, their numbers and
  recipes), the archetypes and their colours (2020 notes), and what [DECISIONS](DECISIONS.md) credits to the maintainer.
- **How things are built** (code structure, networking, saving), and limits the game sets, such as the rift's size cap.
- **Not built yet**: the numbers and proposals in [PLAN-HIVES-ARTS](PLAN-HIVES-ARTS.md) and those DECISIONS marks
  "proposed" or "Open". They get a mark when they are built.
- **Screen layouts and theme colours**: see "Looks written as code" in AI-ART.

## Replacing or adding one

Replaced or confirmed by the maintainer: delete the mark and, once no mark with that name is left, its row. New AI-made
content, numbers or names: put a mark on them and add a row, or reuse a mark that covers them.
