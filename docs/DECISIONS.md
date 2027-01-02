# Port decisions

Each entry: context, the choice, and its status. **DECIDED** entries are settled (by the maintainer, or non-blocking
and safe to change later). **OPEN** entries are conservative defaults chosen so the port could continue; they wait
for the maintainer. Decisions shared with the library are recorded in full in `../ItszuLib/docs/DECISIONS.md`.

The numbering restarted when the port moved to v3; the 1.7.10-era entries that no longer apply were dropped.

---

## B1. Framework: ItszuLib's fragments/modules — DECIDED

See ItszuLib B1 (maintainer, 2026-09-30). Femtocraft block entities are ItszuLib `BlockEntityCore`s composed of
fragments. v3 was already written this way (its "modules" are 1.12.2 ItszuLib `TileEntityModule`s), so each v3
module becomes a fragment, each `IModule`/capability pair becomes an ItszuLib `IModule`, and NBT becomes fragment
serialization in the LEVEL/DESCRIPTION/ITEM scopes.

## B2. Scope: gameplay logic first, simple models — DECIDED

Maintainer, 2026-09-30, for the earlier port; it carries over to v3. Port server-side gameplay, menus and functional
screens, recipes and worldgen, with simple block/item models (placeholder textures where none exist). Dynamic
rendering (TESRs, OBJ models, beams, previewables, particles, overlays) is follow-up work
([PORTING.md](PORTING.md#follow-up-rendering-work)).

---

## D1. Language: Kotlin with Kotlin for Forge — DECIDED

Same as ItszuLib D1: Kotlin 2.4.0 on Kotlin for Forge 6.3.0.

## D2. Source branch: GitLab `develop-1.12.2-v3` — DECIDED

Maintainer, 2026-09-30. The newest Femtocraft work is on GitLab `develop-1.12.2-v3`, built against ItszuLib
`develop-1.12.2-types` (ItszuLib D2). The branch restarted from it at 03a8d00; the 1.7.10-based port is kept as
`neoforge-26.1-from-2016`.

## D3. Mod id, package, version, license — DECIDED (non-blocking)

Mod id `femtocraft`, package `com.itszuvalex.femtocraft`, version `0.2.0`, license `GPL-2.0-or-later` (from the source
headers; the repo has no LICENSE file, which the maintainer may want to add).

## D4. Systems not ported

**Maintainer defaults — DECIDED:** v3's unfinished systems are not ported: computation, the tech tree, the logistics
test blocks, and the duplicate `*OLD` nanite classes.

**Further cuts — DECIDED (maintainer, 2026-10-01):** code that nothing registered or that cannot run:
7-line stub tiles never registered as blocks, recipe registries with no machine (circuit printer, fabricator, forge,
reformer, synthesizer), the multitool (all `???`), the job/task system and indexed inventories (only the test blocks
used them), and the water-aliased fluid placeholders.

- **Ported:** the job/task system and the indexed inventories (`logistics/distributed/`, `logistics/Jobs.kt`,
  `logistics/storage/`). The distributed task/worker manager is the one working piece; the job, queue, runner and
  item logistics network interfaces had no implementation in v3 and are ported as interfaces. The v3 test blocks
  stay out; unit and game tests cover the manager and the index.
- **Waiting:** everything else. The stub tiles and machine-less recipe registries match the machine list in the 2020
  v3 design notes, so PORTING lists them as [planned machines](PORTING.md#planned-machines), to be written fresh when
  designed. The multitool, multiblock item, water-aliased fluids and cyberbloom stay under
  [not ported](PORTING.md#not-ported) until something needs them.

## D5. One nanite API — DECIDED (maintainer, 2026-10-01)

v3 has two nanite APIs. The newer one (`INaniteStack`/`NaniteStack` with archetype, strain and version;
`INaniteTank`/`NaniteTank`; `NaniteRegistry`) has no working machine, while the working machines (nanite extractor,
infuser, repository, player tank, configurator) use the `*OLD` one (a strain name and a volume). Porting the old API
would contradict D4, and porting both would carry the duplication over.

**Default:** port only the newer API and move the old-API machines onto it. v3's single old strain, "Dumb" (density
1), becomes archetype `Dumb` / strain `Dumb`, version 0.0, and old volumes become amounts 1:1. The old API's density
(`nMol`) has no counterpart and is dropped (nothing read it except a GUI label).

**Decision:** the default. The 2020 v3 design notes ("Nanites") describe the newer API's shape (archetype, strain,
version) and say molage "should maybe go away", so density stays dropped. Those notes version strains
Major.Minor.Build, where build counts the upgrade points a nanite hive earns from FLOPs. Build is not added: a
version that changes with every point would split a tank into many unstackable versions, and tanks should not have to
track that. Versions stay `major.minor`; if build points come back with the hive, they belong to the hive, not to
the nanites.

Changed 2026-12-30 (maintainer; D29): stacks lost strain and version too. A `NaniteStack` is an archetype and an amount.

## D6. Menus use vanilla slots — DECIDED (maintainer, 2026-10-01)

As ItszuLib D6: menus are ItszuLib `MenuCore`s with vanilla `Slot`s over `WrapperContainerIItemStorage`; values that
are not slots (power, progress, tanks) use `MenuSync`s. v3's `SyncItemStorageItemStack` slots and their click message
are not ported. Confirmed with ItszuLib D6, which also lists what synced slots offered and how vanilla slots now cover
storages that return copies.

## D7. ItszuLib dependency: Gradle composite build — DECIDED (non-blocking)

`settings.gradle` includes the sibling checkout (`../ItszuLib`, override with `-Pitszulib_dir=/path` or in
`~/.gradle/gradle.properties`) and `build.gradle` depends on `com.itszuvalex.itszulib:itszulib:${itszulib_version}`,
which Gradle substitutes with the included project. The build stops with a clear message if the checkout is missing.
`neoforge.mods.toml` declares `itszulib` as a required dependency ordered `AFTER`. See ItszuLib D4.

## D8. Registry ids and block items — DECIDED (non-blocking)

Ids are snake_case v3 names without the `block`/`item` prefix (`blockCrystalMount` -> `crystal_mount`,
`itemPowerCrystal` -> `power_crystal`; `crystalCluster` -> `crystal_cluster`). Where a block and an item shared a
name, the block takes the vanilla-style plural: `blockCyberleaf` -> `cyberleaves`, `itemCyberleaf` -> `cyberleaf`. v3 gave every registered block an item,
including frame and multiblock parts placed by other means; those parts have no block item here (they are placed by
the frame item and by multiblock forming). 1.12.2 worlds cannot be migrated anyway.

## D9. Assets are generated by `tools/gen_assets.py` — DECIDED (non-blocking)

Blockstates, block/item models, item model definitions, loot tables, tags, lang and crafting recipes are generated
from tables in `tools/gen_assets.py` (run `python3 tools/gen_assets.py`, commit the outputs) instead of NeoForge data
generation, to keep the port small. Textures moved to the 26.1 layout (`textures/block`, `textures/item`,
`textures/gui`); blocks without a v3 texture use a generated placeholder.

## D10. Femtocraft power stays its own system — DECIDED (maintainer, 2026-10-01)

v3's power (`IBattery` storages, wireless and wired networks) is internal: it never exposed Forge Energy. The default
keeps it that way: the power modules are ItszuLib modules with no NeoForge capability. Exposing machines through
NeoForge's `Capabilities.Energy.BLOCK` (ItszuLib's `WrapperEnergyHandlerIBattery` already exists) is a one-line
fragment per block if the maintainer wants interop.

**Decision:** internal. Power is its own progression, which FE input would skip (its tiers: D33). Femtocraft exposes no
NeoForge energy in either direction. Converting between Femtocraft power and other energy systems is left to a separate add-on mod,
to be scoped later depending on which systems it should convert between.

## D11. Network messages — DECIDED (non-blocking)

v3's per-control messages (side config and IO changes, nanite fill/drain, multiblock selection) named a block by
position and were applied without checking that the sender had its GUI open. They become actions on ItszuLib's
`MenuActionPayload` (ItszuLib D7), routed only to the sender's open, valid menu. Particle and teleport-effect messages
are client rendering (B2).

## D12. Recipes — DECIDED (maintainer, 2026-10-01)

Crafting and smelting recipes are datapack JSON (vanilla types). Machine recipes (dust/demolisher,
germination chamber, nanite infusion) stay as Kotlin tables, as in v3, instead of new datapack recipe types; the ore
dictionary lookups become item tags (`c:ores/<x>` -> first item of `c:dusts/<x>`). Datapack recipe types are the
natural next step if pack makers should be able to change them.

**Decision:** keep the tables for now. The 2020 v3 design notes plan Tier 1 machines (reformer, fabricator, circuit
printer, forge, extractor) whose recipes take nanites, and likely FLOPs, as inputs; no vanilla recipe type covers
that. When the first of those machines is built, design datapack recipe types around what it needs and move every
machine recipe, including the tables above, onto them in the same change.

## D13. Behaviour changes while porting — DECIDED (maintainer, 2026-10-01)

Small changes, each noted in the code:

- The crystal focusing chamber's logic (`ModuleFocusingChamber`) was written but never attached to its tile, so the
  frame built an inert block. The port attaches it.
- Rift worldgen: v3 converted a cylinder of radius 10-40 down to bedrock in one go, which a 26.1 feature cannot do
  (features may only write within the 3x3 chunks around their origin). The rift centers itself in its chunk and the
  radius is capped at 24 (blocks up to 23 out), so small rifts are unchanged, medium ones are capped above 24 and
  large ones are all 24. Rifts are placed in the last feature step (`top_layer_modification`) so the ores and trees
  they convert exist; terrain from neighbouring chunks generated later is not converted.
- Rift conversion also turns deepslate into substrate (26.1 worlds are deepslate below y 0) and uses the `c:ores/*`
  tags, so deepslate ores convert like their stone variants.
- Dumb dust is not used up in creative mode (vanilla `consume`).

**Decision:** keep all four. The rift is a placeholder: how rifts and Femtocraft materials generate may be
revisited, so its edges (REVIEW O6) and size cap (O7) are left as they are until then.

## D14. JEI integration — DECIDED (maintainer, 2026-10-01)

JEI is an optional dependency. The plugin (`compat/jei/FemtoJeiPlugin.kt`) compiles against JEI's common and NeoForge
API jars (`compileOnly`) and is found by JEI's `@JeiPlugin` scan, so nothing loads it when JEI is absent. It shows
one category per machine recipe table (crushing, germination, nanite infusion, nanite extraction) and
adds the nano furnace to vanilla smelting. Nanites are not a JEI ingredient type yet, so recipes name
them in text; a custom ingredient type is the next step once there are strains other than Dumb.

Dev runs get the full JEI mod through `localRuntime`, which is not published as a dependency; `-Pjei=false` leaves it
out. JEI and its config library come from `maven.blamejared.com`. When the machine recipes move to datapack recipe
types (D12), the categories move with them.

## D15. Research, the Archive and the player as nanite host — DECIDED (maintainer, 2026-10-02)

The maintainer asked for the 1.7.10 tech tree in ItszuLib (ItszuLib DECISIONS D13), an Archive multiblock with research
progress, and to start with the player as a nanite host carrying the absolute tier 0 nanites, the Archive's own.

- **Research is per team**, through ItszuLib's team data: a solo player's team is theirs alone, and players who join
  share research. An Archive researches for the team of the player who claimed it (D17).
- **The tech tree is placeholder content.** The alpha's 58 technologies (`tools/technologies.json`, which also holds the four hive technologies of D29; the alpha listed 61
  names, three never defined, and two prerequisite links to the undefined "Quantum Robotics" are dropped) are generated
  into tree `femtocraft:archive`, costed by level (macro 20 points up to temporal and dimensional 5000) with
  placeholder icons. They refer to alpha machines that do not exist and gate nothing; they are to be replaced or
  re-pointed as v3's machines are designed. The layout is ItszuLib's automatic one; `position` fields can override it.
- **The nanite host.** Touching a crystal cluster with a bare hand is first contact ("WE ARE THE ARCHIVE", Draft 1);
  so is using an Archive the player has access to (unclaimed, or claimed by someone in their team), so players joining
  a team that already built one need not find a cluster:
  the player becomes a host for good (an attachment that survives death) and gets 10 Archive nanites, a new tier 0
  archetype and strain (`NaniteRegistry.ARCHIVE`). A fed host (food 7 or more) regrows one every 10 seconds up to 10,
  for 1.5 food points each. Machines draw from a host standing nearby: the 2016 "Back to Magic" idea of the player as
  the nanite source.
- **The Archive** is a 3x3x3 frame multiblock (27 frames, 8 crackling dust, 9 glass: placeholder costs). Every
  second it draws one Archive nanite from its team's nearest host within 8 blocks (10 points) and spends up to 5 points
  on what the team is researching. Leftover points carry over, and the team's online members are told when a
  technology is researched. (What it researches changed in D17: originally each Archive kept its own choice.)
- **Also decided in the same discussion:**
  - Wired power stays a plain conduit network (the existing `WiredPowerNetwork`); the alpha's fill-percentage
    diffusion is not used for it.
  - The alpha's Nano elements do not map onto anything in the new Femtocraft.
  - The nanite strain design (colours, palette, catalysts) stays open until it has been tried in play.
- **Open:** whether Micro/Nano/Femto become tier names, given that nanites are the "nano" scale (for example Micro for
  what is built by hand and with crystals, Nano for what nanites do, Femto for reality-bending endgame; or nanite tiers
  only); scanning as a research source (for example scanning chunks with Archive nanites); what research unlocks.

## D16. Host status, the Archive Codex, visible nanite flow — DECIDED (maintainer, 2026-10-02)

Follow-ups to D15, asked for by the maintainer:

- **Host status.** A host sees their Archive nanites against what their body keeps stocked, as a bar at the top left,
  with "Regrowing" or "Too hungry to regrow" while below it (`client/HostOverlay`). Bonuses and other host details will
  add lines to it (`HostOverlay.addLine`).
- **The Archive Codex** (book + crackling dust) opens the tech tree anywhere. (Originally read-only; since D17 it edits
  the team's research queue too.)
- **Visible nanite flow.** A machine fed by a host draws through `NaniteHost.drawTo`, which sends a stream of Archive
  nanite particles from the host to the machine; each particle's velocity is set so its drag brings it to rest on the
  target. The Archive uses it; future host-fed machines should too.
- **The 1.7.10 alpha's power particle.** The alpha's (Femtocraft-alpha-1) particle sheet holds only the power
  particle, and its eight frames are the ones v3 inherited and the port already used. What was missing was where the
  alpha emitted it: its cables gave off power particles in their tier's colour (Micro blue, Nano green, Femto orange).
  Power conduits now do (`ConduitTier.particleColor`), and the particle's brightness varies 0.6-1x again, as in the
  alpha (v3 had narrowed it).
- **Distribution moved to ItszuLib.** The power distribution algorithm (with its F3 fix) is now ItszuLib's
  resource-agnostic `DistributionAlgorithm`, and the wired power network is an ItszuLib `DistributingTileNetwork`
  (ItszuLib DECISIONS D15), so computation can reuse it. The minimal spanning tree stays here.
- **Frame requirements shown** (maintainer, after trying it): a frame structure's screen lists what its multiblock
  needs, each item with how many the frame holds (green once enough), and the frame item's tooltip and the multiblock
  selection buttons list the frames and items too. The selection itself is a scrolling list (ItszuLib's `SelectorList`),
  each button with a small 3D view of the machine (`client/MultiblockPicture`; maintainer, 2026-12-31). JEI's list no longer covers the side configuration panel (ItszuLib
  DECISIONS D12).

## D17. One research focus per team; Archives add capacity — DECIDED (maintainer, 2026-10-02)

The maintainer asked how several Archives on a team should work, and whether the Codex should show what the Archives
research. Of three directions (separate Archives with their own choices, one shared focus with Archives as capacity, a
shared queue that Archives take items from), they chose the shared focus, and that the Codex can set it.

- **One focus per team.** Teams keep an ordered research queue (ItszuLib `Research.queue`, ItszuLib DECISIONS D13
  addendum). The focus is the first queued technology of Femtocraft's tree the team can research now. Every Archive of
  the team works on it, so more Archives with more hosts research faster. It fits the fiction: one broken mind
  speaking through many nodes, so every Archive is the same Archive.
- **Choosing.** In the Archive's screen and in the Codex, clicking a technology queues it after its missing
  prerequisites; right-clicking takes it (and queued technologies that need it) off. Both edit the player's own
  team's queue (`ArchiveResearch`). The tree shows queue places as badges and the focus with a white frame; below it
  the focus with its progress, then the queue as a row of icons (maintainer, 2026-12-31): a click on one drops it, as
  in the tree, and "Clear" drops all of Femtocraft's tree. Clicks that change the queue make the button sound.
- **Claiming.** An Archive belongs to the first player to use it and researches for that player's current team, so
  it follows them between teams (`ArchiveState.owner`). Access (`ArchiveBlockEntity.canAccess`: unclaimed, or claimed
  by a teammate) decides first contact; anyone can still open its screen, which edits only their own team's queue.
- **Changing teams** (maintainer): a player's Archives go with them. Joining merges their research into the team's,
  so an Archive working on something the team already researched drops it and takes up the team's focus; leaving
  gives them a copy of the research and queue, so their Archives carry on with the same focus, for them alone, and
  leave the old team's list. Archives pick this up on their next step; ItszuLib's `TeamMembershipChangedEvent` tells
  the player how many Archives moved.
- **The team's Archives.** Every claimed Archive is recorded by home block with its owner and last status in a
  crash-safe ItszuLib store (`ArchiveRegistry`, `<world>/data/femtocraft/archives.dat`), updated only when its status
  changes and removed when it breaks. The Codex lists the team's Archives with where they are and what they are doing
  (researching, needs a host, idle), including ones in unloaded chunks (last known status).
- **Balance as it stands:** a host regrows about one nanite in 10 seconds (1 point a second) and an Archive spends up
  to 5 a second, so hosts, not Archives, limit research; a second Archive pays off with a second host.

Open: whether the Codex item is needed at all (the host could reach the Archive's mind directly, e.g. a key), Archive
tiers (more points held, longer host reach, faster spending), and per-Archive specialisation.

## D18. Dark screens in Femtocraft's own theme — DECIDED (maintainer, 2026-10-02)

The maintainer asked for a dark mode like Femtocraft's old GUIs, built as a theme system (ItszuLib DECISIONS D16), with
the old per-pixel grain as a toggle, and for slots that show where items go on generated screens.

- Femtocraft's screens default to `femtocraft:femtocraft` (`assets/femtocraft/itszulib/themes/femtocraft.json`):
  ItszuLib's dark theme (the old art's colours) with a teal output ring and cool light text. Players can force any
  theme, or turn grain off, in ItszuLib's client config.
- Buttons are ItszuLib `ThemedButton`s (ItszuLib DECISIONS D16): drawn in the theme, with the IO accent on nanite
  fill/drain and conduit chip buttons. The side configuration panel of a frame multiblock shows and configures the
  whole structure.
- `FemtoScreen` draws ItszuLib's themed panel and slots; its text, progress bars and tank wells (`inset`) take the
  theme's colours instead of fixed greys.
- Crystal slots (crystal mount, power machines) show a faded power crystal while empty; outputs
  are ringed.
- The dev showcase has two more views for checking screens: the Codex (11) and a nano furnace (12).
- **Machine colour layer** (maintainer: the coloured parts of the nano furnace and other machines were see-through).
  v3's machine base textures have holes that v3 filled with a separately drawn colour layer; the port drew only the
  base, so the holes showed through. The machine models (`tools/gen_assets.py` "machine") now put v3's colour textures
  (`blockmachineblock_*_color`) under the base as a tinted layer: the machine's own colour if it has one
  (`FemtoTints.MACHINE_DEFAULT` otherwise, black), and black for the items.


## D19. Computation: mainframes, computation conduits, FLOPS for research and logistics — DECIDED (maintainer, 2026-10-02)

The maintainer asked for computation next, after v3's unfinished `api/computation` (computers turning power into
FLOPS for jobs over a wired computation network; its tiles were stubs). Built on ItszuLib's producer/consumer
distribution (ItszuLib DECISIONS D15), as power is.

- **Network.** `ComputationConduit` (block `computation_conduit_crystal`, v3's computation conduit textures) is an
  ItszuLib `DistributingTileNetwork`; leaves expose `ComputationModules.LEAF` (`FragComputationLeaf`) and bring a
  computer (producer) or a job (consumer) each tick. FLOPS are not stored. The conduit's leaf attachment is shared
  with the power conduit (`core/LeafConduit`).
- **Mainframe** (block `mainframe`): four processor slots, a battery charged by wired or wireless power. Processors:
  the 1.7.10 alpha's Micro Logic Core (20 FLOPS/t, 0.5 DE per FLOP) and Orpheus Processor (60 FLOPS/t, 0.3 DE per
  FLOP), with the alpha's textures. A mainframe spends power only on the FLOPS jobs take, most efficient first
  (ItszuLib `Distributable.priority`).
- **Heat.** Computing heats a mainframe; each tick it loses a share of its excess over the biome's ambient temperature
  (plains 20 °C), more with ice, snow or water beside it. It slows down from 60 °C and stops at 100 °C, so four Micro
  Logic Cores settle at about two thirds of their speed uncooled and run fully with two ice blocks beside them. This
  is the processor throttling v3's `IProcessor` asked for, kept simple.
- **Jobs.** The Archive Interface (block `archive_interface`), placed against an Archive with a focus, turns every 200
  FLOPS into a research point: the Archive spends up to 20 computed points a step on top of the nanite points, keeping
  at most 80 waiting. Logistics conduits are jobs too, as v3 intended (chips count down flops): FLOPS run their active
  chips' countdowns down on top of the passive rate, at most one operation per chip per tick.
- Recipes are placeholders from existing parts; nothing is gated by research yet. Not done: v3's information conduit
  (no design survives), a mainframe model (placeholder front texture), heat sources other than the biome.

## D20. Items to hand in and rewards in the tech tree — DECIDED (maintainer, 2026-10-02)

ItszuLib's technologies can now need resources and items besides their points, and give item rewards (ItszuLib
DECISIONS D13 addendum). Femtocraft uses the items and rewards:

- **Offering items.** The Archive's and the Codex's "Offer items" button (upgrade accent) hands in, from the player's
  inventory, what the team's focus still needs (`ArchiveResearch.deliver`). An Archive whose focus has all its points
  but not its items waits (status "Waiting for items") and draws no nanites meanwhile.
- **Placeholder content** (`tools/gen_assets.py` `TECH_EXTRAS`), to try the mechanism until the tree is redesigned:
  Scientific Theory takes a book and eight paper and gives a Codex; Algorithms takes a Micro Logic Core and gives two;
  Mechanical Precision takes two pistons and gives four frames.
- Resources are not used yet; computation could become one (FLOPS for some technologies instead of points).

## D21. The alpha's cryo-endothermal generator, re-added — DECIDED (maintainer, 2026-10-02)

The maintainer asked to bring back the 1.7.10 alpha's thermal generators (Femtocraft-alpha-1) for now. Its
Cryo-Endothermal Charging Base and Coil ("Geothermal Harnessing": cold around the coil gives power) are ported with the
alpha's values and textures (`power/Cryo.kt`):

- **Coils** stack under a **base** (up to 15). Each tick a coil takes power from ice (1.25 DE/t; packed and blue ice
  too) and snow blocks (0.5 DE/t; powder snow too) on its four sides; every 1-10 seconds it freezes a random block
  within 5 for a burst: a water source to ice (100 DE), a lava source to obsidian (300 DE), a snow layer on open ground
  (10 DE). Its power goes up the stack into the base. Without a base a coil does nothing and freezes nothing (the alpha
  froze blocks and dropped the power).
- The **base** holds 25,000 DE and is a producer on the wireless and wired networks; its screen shows the coils and
  their average output.
- `CryogenRegistry` keeps the alpha's handler lists, so other blocks can be made cryogens (passive or active).
- Recipes are placeholders. The alpha's other generators (steam, magnetohydrodynamic, magnetic induction, atmospheric
  charging) were not ported at first; the atmospheric charger was the one meant (D22).

## D22. The alpha's atmospheric charging pole, with lightning — DECIDED (maintainer, 2026-10-03)

The generator the maintainer meant for D21 was the alpha's Atmospheric Charging Base. It is ported with its values and
textures (`power/Atmospheric.kt`); the cryo-endothermal generator of D21 stays.

- **The pole.** A base with up to 10 addons stacked on it: coils (0.1 DE/t each) and, on top, a capacitor that adds a
  share of the coils below it: 20%, 40% in rain, 80% in a thunderstorm. Rain and storm count only where the capacitor
  is out in the weather (the alpha checked the world's weather alone). Addons need the base or a coil below them and
  air on all four sides, and break (dropping themselves) when that stops being true; nothing stands on a capacitor;
  two bases may not stand side by side.
- **Lightning** (maintainer): during a thunderstorm a capped pole out in the weather is struck about once a minute.
  The bolt lands on the capacitor's top and is visual only, so it sets no fire, damages no block and hurts nothing; it
  gives the base 1,000 DE. The base holds 2,500 DE (the alpha's 250 could not take a strike) and is a producer on the
  wireless and wired networks; its screen shows the coils, the capacitor, power per tick and strikes taken.
- Recipes are placeholders (iron, copper, redstone, a crystal battery). Natural lightning is not drawn to the pole
  (it is not a vanilla lightning rod).
- **Arcs between poles** (maintainer's idea, 2026-12-31; details proposed). Two poles near each other sometimes have a
  Jacob's ladder between them for a few seconds, with a surge of power, so that placing them together pays. As built
  (`power/Arcing.kt`): both poles need an **Atmospheric Arcing Horn** on their capacitor, which a player can place only once
  their team has researched **Climbing Arcs** (after Potentiality Harnessing; creative players always can). Horns within 6
  blocks, with nothing solid between them, arc at random, about once a minute for a pair, twice as often in rain and four
  times in a thunderstorm. An arc lasts 4.5 seconds, climbs from the bases to the horns three times, is harmless, and
  gives each pole 15 times what it generates by itself on top, so tall poles gain most. A pole has one arc at a time:
  a third pole adds more partners, not more surge per arc. Lightning lands on the horn. Arcs are not saved: one ends when its
  chunk unloads. The pole that started an arc syncs it, and `client/ArcRenderer.kt` draws it.

## D23. Storage multiblocks: item vault, fluid reservoir, nanite vault — DECIDED (maintainer, 2026-10-03)

The maintainer asked for multiblock storage as fixed frame multiblocks (item, fluid and nanite), on indexed storage
that can be searched across storages without scanning every slot, with a paged screen that searches by several
things.

- **Shapes.** Each is a 3x3x3 frame multiblock (`FrameMultiblocks.ITEM_VAULT`, `FLUID_RESERVOIR`, `NANITE_VAULT`),
  built like the germination chamber; the shared storage is on the home block. Costs are placeholders (activated
  riftiron with circuits or nano channels; activated phasemetal with nanite beacons) until storage research exists.
- **Faces.** Every block exposes the storage on its outer faces, with a side configuration per block and automatic
  IO; faces between vault blocks expose nothing. Nanites needed a multiblock face configuration of their own
  (`MultiblockSidedNaniteStorageConfiguration`, on ItszuLib's `MultiblockFaces`).
- **Item vault.** 243 slots (nine per block) in an ItszuLib `IndexedItemStorage`, with an `ItemStorageIndex` over it
  (ItszuLib D17), so lookups and the terminal read only the slots that hold something. Its screen is ItszuLib's storage
  terminal: a search box (name; `@` mod, `#` tooltip, `$` tag, `*` id; `-` excludes; a button picks what plain terms
  search), sorting by count, name or id, five rows of nine per page, click to take a stack (right-click half,
  shift-click to the inventory), click with a carried stack to put it in, shift-click from the inventory to store.
  Five rows keep the screen 232 pixels high, inside a 720p window at GUI scale 3. Breaking any block drops the items.
- **Fluid reservoir.** Four cells of 64,000 mB (`ReservoirTanks`) behind an ItszuLib `IndexedFluidStorage` with a
  `FluidStorageIndex`. Fluids are lost when it breaks.
  - **Locking** (maintainer): a tank can be locked to one fluid; it then takes only that fluid, even while empty, so
    several flows can share a reservoir without one spilling into another's tank. A fluid fills the tanks holding it,
    then empty tanks locked to it, then free empty tanks. Locking an empty tank locks it to the fluid in the carried
    container (a bucket); a tank holding fluid locks to that fluid. Unlocking keeps the contents.
  - **Linking** (maintainer): neighbouring cells link into one tank of their combined capacity, and split again when
    unlinked. Only tanks with no two different fluids or locks link (the merged tank keeps the lock). A tank's fluid
    fills its cells in order, so after a split each part keeps its cells' share. Links run along the row of cells
    (1-2, 2-3, 3-4), so a tank is always a run of cells; in the world the cells sit in a ring around the floor so
    linked cells touch, and a linked tank draws as one body at one level.
  - Saved as the cells (the old four-tank format, so existing reservoirs load), a lock per cell and a bit per link.
  - **Screen**: one gauge per tank, as wide as its cells; "+"/"-" buttons between cells to link or split (inactive,
    with the reason in the tooltip, when the tanks cannot link); a Lock/Unlock button under each tank. A locked tank
    shows a padlock and, while empty, a faint fill of its fluid; tooltips give contents, lock and links.
- **Nanite vault.** One 10,000-nanite tank for any number of archetypes; the screen lists the largest amounts and fills
  from or drains into the player. Nanites are lost when it breaks.
- **Seeing the reservoir's tanks** (maintainer): its blocks use the fluid repository's windowed textures (cutout), and
  a renderer on the home block (`FemtoRenderers.ReservoirRenderer`) draws the inside: an opaque inner shell (floor,
  walls and ceiling facing in, in the opaque repository texture, so the world never shows through the windows) and
  the four tanks as four columns of fluid, one per quarter of the floor, each filled to its tank's level, lit with the
  light above the reservoir (glowing fluids glow). The home block syncs its tanks to clients at once for a new fluid
  or a change of 1,000 mB or more, smaller changes after a second (`FluidReservoirState.needsSync`).
- Other looks are placeholders in the repositories' textures.
- Femtocraft's own `IndexedItemStorage` (v3's `IIndexedInventory`) was replaced by ItszuLib's.

## D24. Chip filters, and pulling through indexed inventories — DECIDED (maintainer, 2026-10-03)

The maintainer asked for AE2-style allowlists on logistics chips, set by clicking with the item held, so chips pull
from the network's indexed inventories only what they are meant to; then for the filter itself to live in ItszuLib
for reuse (ItszuLib D18).

- **Filters.** Every chip carries an ItszuLib `ResourceFilter` of nine entries in its data component
  (`ChipData.filter`, over `ChipKind.filterKind`: ItszuLib's item and fluid kinds, Femtocraft's `NaniteFilterKind`).
  Allow (only listed things pass) or deny (listed things are kept out), matching data components or not; nothing
  listed lets everything through, as before. An **input** chip pulls only what passes from its block; an **output**
  chip accepts only what passes from the network (the rest waits in the input buffers or goes to other outputs).
- **Setting them.** In the conduit screen's chips tab (D25), select a chip; ItszuLib's `FilterRow` under the buttons edits its filter:
  Allow/Deny, Exact/Any data, and nine cells. Clicking a cell while holding an item lists it (one of it; the held
  stack is not used up); for fluid chips, holding a bucket or any fluid container lists its fluid; an empty hand
  clears the cell (`ConduitMenu.ACTION_FILTER` carrying an ItszuLib `FilterActions` action). Nanite chips have no
  filter controls yet (no item names a strain); their data supports one.
- **Indexed inventories.** A block may expose an ItszuLib `ItemStorageIndex` on a face through
  `LogisticsModules.ITEM_INDEX` (the item vault does, on the outer faces its item configuration exposes). An item chip
  facing one pulls through the index (`ItemStorageIndex.extract(filter, amount)`): more of its buffer's item, else
  the first item that passes, asking only for an allowlist's items and reading only the slots that hold them. Other
  blocks are pulled through their NeoForge item handler as before.
- Chips still move one item (250 mB, 5 nanites) per operation; filters change what, not how fast.

## D25. Power and conduit chips tabs; the alpha's charging models — DECIDED (maintainer, 2026-10-03)

- **Power tab.** Every screen over a block with power (a wireless node or leaf, or a wired leaf) has a power tab
  (`client/PowerTab.kt`) beside the IO tab, instead of network lines on the main page. For each kind of network the
  block can join, wireless and wired, it shows the block count (crystal mounts, conduits), producers / storage /
  consumers, last tick's produced and consumed, the storage trend and stored / capacity. `FemtoMenu` syncs it
  (`PowerNetworksView`) for any part of a multiblock, through whichever loaded part is on the network. The figures are
  ItszuLib's `DistributionStatistics` (ItszuLib D19), which wired networks now record too.
- **Conduit chips tab.** The conduit's main page only holds the chips (taking them in and out); clicking a slot no
  longer also selects it. The chips tab (`client/ConduitChipsTab.kt`) shows the chips by face, where clicking one only
  selects it, then its mode and side buttons, its settings and its filter.
- **Charging models.** The atmospheric base, coil and capacitor and the cryo coil are built as the 1.7.10 alpha's
  renderers drew them (`tools/gen_assets.py`): the base's layered cutout planes and pillar stub with all of its alpha
  textures, coils as two 8-high segments with full-block end planes, and the capacitor's 12-pixel body on its
  connector stub. Each texture shows only its own part, as in the alpha; before, whole textures were squeezed onto
  smaller faces. The frame and crystal mount items have their own models (the whole frame; the mount's plate, grip
  and crystal), since their block models leave out what the renderers draw.
- **Atmospheric pole.** At most ten coils (`MAX_COILS`); a capacitor may still cap the pole in the eleventh place, but
  an eleventh coil may not stand there.
- **Frames collect by requirement.** A frame structure has one slot per required stack (split where it is more than a
  stack), each taking only its item up to the amount needed, and nothing comes back out until the structure is
  broken (which drops it). The screen, titled with the multiblock being built, uses ItszuLib's requirement slots (the
  wanted item faded with how many are still needed in red, then the full amount in green) with each item's name
  beside its slot. Using an item on any frame puts in what the structure still needs, so the screen is optional.
  Inside the structure, at its centre, a list facing the player shows each requirement's icon, name and `have/need`,
  from counts the home frame syncs when they change; it stays within the structure's size, scrolling long names
  through their line and stepping through the lines when there are more than fit. Building starts as soon as every slot is full (it no longer waits for a 2-second
  check) and uses exactly what the slots hold.

## D26. Break behaviour and automated checks — DECIDED (maintainer, 2026-10-05)

Break behaviour is ItszuLib's (ItszuLib D20): each fragment holding contents says whether breaking its block drops them
(`DROP`), keeps them on the item (`KEEP`) or loses them (`DISCARD`). Femtocraft's machines keep what they did: items
drop (`FragDropInventory`, or `FragItemStorage`'s default), fluids and nanites (`FragNaniteTank`, which now takes a
`breakBehavior`) are lost. Which blocks should `KEEP` instead is a design call, listed as REVIEW O12.

`dev/IntegrityGameTests` runs ItszuLib's checks over everything Femtocraft registers (assets, save/load/sync, break
behaviour, ticking, menus, capabilities), with a nanite probe so nanite tanks are filled and measured too;
`ReachabilityGameTests` checks which Femtocraft items can be obtained and writes the full report to
`run/build/reports/femtocraft-reachability.txt`. Its baseline of unobtainable items is REVIEW O13.

**Addendum (maintainer, 2026-10-05).** The item, fluid and nanite repositories use `BreakBehavior.KEEP`: the dropped item
carries what they hold and its tooltip says how much is used of how much it can hold ("Items: 2 / 54 slots used (43
items)", "Water: 1,200 / 5,000 mB", "Nanites: 37 / 250"). Their block items are ItszuLib's `ContentBlockItem`
(`LogisticsContent.keepingBlock`), which builds an unplaced block entity from the item's data and asks its fragments
(`IBreakContents.describe`).

**Addendum: storage multiblocks and the wrench (maintainer, 2026-10-05).** The item vault, fluid reservoir and nanite
vault keep their contents in one item. Breaking any block of one (by hand, an explosion, a wrench) drops a single
machine item (`item_vault`, `fluid_reservoir`, `nanite_vault`; `PackedMultiblockItem`) carrying the shared state in the
`femtocraft:packed_state` component (what `IMultiblockState.serialize` writes); an empty machine drops a plain item, so
empty ones stack. Using the item where a frame would go builds the whole machine at once, if there is room, with its
contents restored (`PackedMultiblocks.restore`). The item's tooltip says what it holds, used out of capacity
(`PackedState.describe`), and its model is the whole 3x3x3 drawn at the size of one block (`gen_assets.py`
`packed_model`: 27 blocks at a third of the size, outer faces only, each face showing the texture three times across).
Not checked in a client. Other frame multiblocks (archive, chambers, mainframe) still drop their contents; they
become packable by implementing `PackedState` and giving their `FrameMultiblock` a `packedItem`.

**Addendum: turning and previewing multiblocks (maintainer's requests, 2026-12-31; details proposed).** A multiblock can
be turned while it is placed, so that its model faces the way the player wants, and a packed storage multiblock shows a
preview before it is placed, as a stack of frames does.
- A multiblock with a front faces the player, as a furnace does; a key (R by default, `key.femtocraft.turn_multiblock`)
  turns it a quarter clockwise from there and says which way it faces. The choice stays until the player changes it, dies
  or leaves (`MultiblockPlacement.TURNS`, a synced attachment that is not saved).
- The preview shows the machine itself, see-through, inside the outline, facing as it will; reddened where it does not
  fit. Frames remember the facing until the machine is built (`FrameState.facing`), and the model taking shape in them
  shows it.
- Only the germination chamber has a front so far. The storage multiblocks, the Archive and the focusing chamber look
  the same from every side; pressing the key with one says so. To give one a front, add `HorizontalFacing.FACING` to its
  block and a model per facing: placing, frames and preview follow (`FrameMultiblock.rotatable`).
- Turning changes the model and the side configuration's front, never which blocks are taken, so a multiblock that turns
  must be as wide as it is deep (`multiblocks_with_a_front_have_square_footprints`). One that is not would need a shape
  per facing.

The **wrench** (`femtocraft:wrench`, shaped from iron ingots) is in ItszuLib's `itszulib:wrenches` tag: a sneaking player
using it on any `EntityBlockCore` block (every Femtocraft machine) breaks it at once with its drops, kept contents
included, whatever the tool rules and mining time. It is a dismantler, not a configurator.

## D27. Chips shown on the conduit, each with its own screen — DECIDED (maintainer, 2026-10-05)

- **Shown in the world.** A conduit draws each chip as a small cube whose faces show the chip: its texture's chip
  (pins, body, light and the kind's coloured pads) on a dark square, `textures/block/chip_node_<kind>.png`, made from
  the chip item textures by `tools/gen_assets.py`; on the cube's sides the pins point along the arm, outwards. The
  four slots of a face are the four corners of its arm's square end, touching the neighbouring block, or touching the
  core on a face without an arm (`logistics/ChipNodes.kt`). The conduit keeps a layout of the kinds per slot (2 bits a slot, `chipLayout`), syncs it
  only when it changes (key `Chips`) and draws it with a block entity renderer (`ConduitChipRenderer`).
- **Own screen.** The cubes are part of the block's shape, so they can be aimed at; using one opens that chip's
  screen (`ChipMenu`, `ChipScreen`): its slot, which face it is in, its settings, mode and side buttons and filter,
  the same controls as the chips tab, acting on that chip only. Using the conduit anywhere else opens the conduit's
  screen as before.

## D28. Host strains: archetypes, talent trees, talents carried by nanites — DECIDED (maintainer, 2026-10-07; talents on nanites replaced 2026-12-30, see D29)

The maintainer asked for the framework for player nanite improvements: a screen showing the host's enhancements, the
nanites they carry and their strains, the "magic" part of the mod held in the player. Their direction: every player
has the same nanite archetypes; each archetype has a talent tree players unlock, which changes how the nanites act on
the world and machines; the unlocked talents are the strain, encoded in it and shipped around with the nanites, so
different players' nanites do different things. This follows the 2016 "Back to Magic" notes (the host's progression
is how far their strain is upgraded; their upgrades augment the machines they feed) and the 2020 "Nanites" notes
(archetypes and their colours, upgrade paths).

- **Archetypes** (`host/NaniteArchetypes`): Archive (tier 0, the only one bred so far, by the host's body), then the
  2020 notes' Industry, Energy, Growth, Utility, Fauna and Military. Their trees start empty. Dumb nanites have no tree.
- **Talents** are a synced datapack registry, `femtocraft:talent` (archetype, prerequisites in the same tree, cost in
  points, icon, optional name, description and position, and `effects` on stats). The rules are pure (`Talents`:
  state, refusal, unlock, spent, stat, problems), and data problems are logged at server start.
- **Stats** are code-registered (`TalentStats`), each with a base value that talents add to. `HOST` stats count every
  talent the host has unlocked and shape their body (`HostStats`); `NANITE` stats count the talents a stack carries.
- **Strains** (`HostStrains`): the talents a host has unlocked per archetype, in a synced player attachment kept on
  death. Only hosts have strains.
- **Talent points**: one per technology the host's team has researched, minus the cost of unlocked talents (a talent
  removed from data gives its points back). Decided with the maintainer: research is the source.
- **Talents travel with the nanites**: `NaniteStack.talents` (sorted, saved as `talents`; older saves load
  talentless). Bred nanites carry the breeder's current talents of that archetype at version 0.<talent count>; nanites
  with different talents do not stack. Decided with the maintainer: nanites bred before a change keep the talents they
  were bred with; only new ones follow the new strain.
- **Reset**: free, per archetype, giving its points back (decided with the maintainer). Nanites already bred keep their
  talents.
- **Consumers read the nanites**: the Archive gets `research_per_nanite` points for each nanite it draws, from that
  nanite's talents (10 without any, as before). Host draws take any Archive nanites, oldest first
  (`NaniteHost.drawStacks`), so a machine sees what each nanite carries.
- **Starter Archive tree** (first-guess numbers): Deep Reservoir (+10 stocked), then Long Tether (+4 reach) or Expanded
  Vessel (+100 tank); Quickened Breeding (+25% speed), then Frugal Metabolism (-30% hunger) or Dense Thought (+5 research
  per nanite, carried); Archival Mind joins both branches.
- **Host screen** (`HostScreen`, opened with the host key, N by default): talent points, a tab per archetype, its tree
  in ItszuLib's `NodeTreeView` (ItszuLib D22; costs as badges, unaffordable talents greyed), the selected talent's
  effects and cost with Integrate and Reset, a Nanites panel (tank fill; each kind with strain, version, amount and its
  talents on hover) and a Body panel (the body's stats). It reads synced data; actions go through `HostMenu`.
- **Networking and keys**: Femtocraft has its own payload registration (`core/FemtoNetwork`), with a general
  open-screen request (`OpenScreenPayload`, `FemtoNetwork.screen`), and its own key bindings (`client/FemtoKeys`, the
  `Femtocraft` controls category). Asked for by the maintainer.

Open: talents for the other archetypes and where their nanites come from (hives, extraction); active abilities (the
2016 notes' blink, flight, platforms), which would add an activation hook and keys beside these passive stats; whether
nanites shipped to another player's machines should behave differently from their own; and whether talent points
should also come from elsewhere.

Changed 2026-12-30 (maintainer; D29, "Talents live on cores"): talents no longer travel with the nanites. A
`NaniteStack` is an archetype and an amount, and what it does comes from the hive (or host) a machine is linked to.
This replaces the bullets "Talents travel with the nanites" and "Consumers read the nanites", and the reset bullet's
"nanites already bred keep their talents". The host stays a source of talents: machines a host feeds directly use the
host's Archive talents. The archetypes, the talent registry, stats and the host screen stay; the screen's Nanites panel
loses strain, version and talents.

Built (plan milestone M0): `NANITE` stats became `LINK` stats, read from the host feeding a machine with
`HostStrains.linkStat`, so unlocking or resetting a talent changes what an Archive makes of that host's nanites at once,
whenever they were bred. `NaniteHost.drawStacks` is gone (`draw` and `drawTo` return the count). Older saves load: a
stack's `strain`, `v` and `talents` are ignored, and tanks merge stacks of one archetype without losing any. Links to
hives come with the hives (L1).


**A bigger Archive tree** (maintainer, 2026-12-31: accepted as a placeholder). There are 61 points to earn and the seven
starter talents cost 11, so the tree grows to 21 talents in three branches (mind, body, hive), of which a host can hold at
most 60 points' worth. The either/or pairs are exclusive groups, which the host screen now draws. Resets stay free. All of
it is AI-made (mark `archive-talents`, [AI-DESIGN](AI-DESIGN.md)).

- **Built (step 1):** Deep Thought (5; +5 research per nanite, 10 fewer stocked) or Flash of Insight (5; Archives spend the
  host's points twice as fast, the new `LINK` stat `research_rate`), after Dense Thought. Fever (5; +50% breeding, +25%
  hunger) or Long Fast (5; -30% hunger, +10 stocked), after Frugal Metabolism. Far Tether (3; +8 reach), after Long Tether.
- **Step 2:** Machine Dreams (6, after Archival Mind; computed research costs 150 FLOPS a point near the host), Kept Colony
  (6, after Expanded Vessel; keep half your nanites on death), Founder's Touch (3, after Long Tether; a core shell takes 35
  nanites, still more than eating the core gives back). Final talents, one of the group (10 each): Unbroken Line (after
  Machine Dreams; Archives draw from the host anywhere in the dimension) and Mending Swarm (after Kept Colony; +25%
  breeding, and a nanite heals half a heart when hurt).
- **Step 3**, once machines other than Archives can draw from a host: Many Hands (5; two more machines at once) or Strong
  Hand (5; they work 25% faster), after Far Tether; Light Touch (6, after Far Tether; they use 20% fewer nanites); and the
  third final talent, Walking Hive (10, after Light Touch; they keep the host's talents for a minute after the host leaves).

An Archive spends at most 5 points a second from nanites (10 with Flash of Insight); the fastest steady host in this tree
makes 5.

## D29. Nanite hives: discovery, aspects, strains as builds, swarming — OPEN (proposal, maintainer, 2026-10-09)

The maintainer is not sold on talent points spent in a tree (D28) as how nanites improve, and proposed hives in the
world instead. The model below is the maintainer's (2026-10-09); items marked proposed are suggestions not yet
agreed. Nothing is built yet.

- **Hive cores** are made from Archive nanites and placed in a hive body (the placed block or structure). The core
  is the strain: its archetype, talents, lineage and what it has studied. Cores move between bodies; bodies stay.
- **Hives study their surroundings.** A hive looks around it for subjects related to its archetype (Growth: plants;
  Fauna: animals; Industry: ores and machines; Energy: power sources) and spends time researching each one. The
  study is visible: nanites stream from the hive to the subject (`NaniteHost.drawTo`-style particles) and swarm
  around it while it is studied. Sketch: the hive sweeps its radius a few positions per tick and picks a subject it
  has not studied; study time grows with how rare or complex the subject is.
- **Discovery unlocks things for the team.** The first time any of a team's hives researches a subject, it is
  unlocked for the whole team (research is per team, D15) and bursts its aspects: the team's unlocked aspects grow
  by what that subject is made of (wheat: Growth, Harvest; cactus: Arid, Thorn). Unlocked aspects are never spent.
- **Aspects are levels; strains are builds.** Talents in an archetype's tree (D28) require specific aspects to
  unlock instead of talent points. A strain's talents together may use at most the team's unlocked amount of each
  aspect, but choosing talents consumes nothing globally, so every strain can use the full budget: like a level 10
  character having 10 talent points while keeping several different talent setups. Each strain is one setup, with
  more specific resources than plain points. A route the player wants may simply need aspects not yet discovered.
- **Founding.** A fresh Archive core's first research bursts an aspect, which triggers a swarm at once; as a special
  case the Archive core upgrades directly into a specialized core of that subject's archetype, with no talents yet.
  In the base mod a player makes six cores (Industry, Energy, Growth, Utility, Fauna, Military) and places each by
  the kind of thing that founds the archetype they want. Specializations may be research-locked: proposed, an
  Archive core only studies subjects of archetypes its team has unlocked, so it does not found a locked one.
- **Swarming gains talents.** A strain gains talents only by swarming. A hive becomes ready to swarm when the team's
  unlocked aspects finally afford one of the next talents in its tree (often after a discovery). The swarm copies
  the core and the copy gains one affordable next talent; either the copy takes over and the old core is pushed out,
  or the old core stays and the copy is pushed out. Early hives swarm at a random moment within a short window once
  ready, and the talent is random among the affordable ones. Proposed: weighted by what the hive has studied and what
  is around it (a hive in a field of one thing leans towards that thing's talents; built: every subject it has studied
  counts alike), and the takeover odds favour whichever strain fits the surroundings better.
- **The pushed-out core** becomes a small hive in the immediate area, which survives for a limited time unless the
  player picks it up and places it in another hive body. Proposed: its end is a stored game time, so it expires
  correctly in unloaded chunks; a host picks it up by hand; one swarm per hive at a time.
- **Progression.** Early hives swarm at random and pick talents and takeovers by chance, and the player catches
  swarms by hand. Later talents and better hive mechanisms let the player trigger a swarm during a window or prevent
  swarming altogether; a machine collects pushed-out cores automatically; later tech shows which talent is most
  likely; more advanced hives let the player choose which core stays and which goes, and lock in the talent they
  want while the hive prepares to swarm. Talents are chosen deliberately late in progression, not from the start.
- **Subject registry** (proposed): a synced datapack registry, `femtocraft:hive_subject`. An entry matches blocks,
  block tags, entity types or entity tags (tags let other mods' content count without entries of their own, e.g.
  `#minecraft:crops`), and gives the archetypes that study it, the archetype it founds, its study time and its
  aspects. It can be limited to specific strains (`requires` talents: nether flora only studied by a heat-hardened
  strain). When several entries match, the most specific one (a block over a tag) applies. Talents gain an aspect
  requirement. Data problems are logged at server start like talents'.
- **Open to other mods** (maintainer, 2026-12-30: other mods' blocks must be able to count for industry, plants and so on).
  It is data only: `femtocraft:hive_study/<archetype>` tags for blocks and entity types, the shared `c:` tags, or a subject,
  food, aspect or talent in any namespace ([COMPAT.md](COMPAT.md)).
- **Seeing what a hive does.** The hive's screen shows what it is studying and its progress, its talents and the
  aspects they use against the team's, the next talents and what they still need, and how close it is to swarming.
  The Codex lists the team's discoveries and unlocked aspects.
- **Variety between players** (proposed). Players start among the same things, so early strains would evolve alike.
  Some convergence in the first talents is fine, with identity coming at the tree's major branches, but: each
  founding rolls a hidden temperament (small biases on which talents a swarm leans to), inherited and drifting a
  little each swarm, revealed by later tech; and a small chance of a wild pick (any affordable talent), which locking
  suppresses. Not proposed: randomizing aspects per world (opaque; at most a server option).

- **Talents come from aspects and a tree, plus a few rare direct talents** (decided by the maintainer, 2026-12-30:
  "Tree plus rare direct talents"). The aspects-and-tree model above is the one to build, not the talent library below.
  From the library it takes one thing: a few rare subjects teach a hive a special talent directly, so some finds pay
  off at once. Proposed, not yet commented on by the maintainer, for how a directly taught talent works:
  - The core that finishes studying the rare subject learns the talent there and then, without swarming, and swarm
    copies inherit it. It is not a team unlock: another hive learns it by studying the subject itself, so carrying a
    core to a rare subject stays worthwhile.
  - It does not count against aspects and needs no other talent. What limits it is that each archetype's taught talents
    share an exclusive group, so a core has at most one, the first it learns, for good.
  - Swarms never offer it, hosts cannot unlock it, and a fresh Archive core cannot study a rare subject (it would found
    a specialization and miss the talent).
  - First set, all guesses: spore blossom (Drifting Spores: link range), wither rose (Withering Bloom: faster machines,
    slower breeding), sniffer (Ancient Scent: study range and speed), axolotl (Regrowth: breeding).

- **Alternative, not chosen: a talent library and slots** (maintainer, 2026-10-09; decided against 2026-12-30, above). Researching a subject either teaches the team a talent or gives points. A strain has
  slots, a few major and more minor, and a slot can only hold a talent the team has discovered, so talents are
  learned from research and picked into a strain. Simpler to read and build than aspects and a tree (no tree layout,
  forks or aspect cap; slots bound power). Risks: strains become interchangeable if loadouts can be changed freely,
  players converge on the best loadout, and research stops mattering once every talent is found. Proposed to keep
  the hive game with it: a strain's loadout changes only when it swarms (the copy fills an empty slot or swaps one
  talent: random among discovered talents early, weighted by surroundings; later shown, then chosen); slots grow
  with research or generation (a fresh core has one minor slot); points raise talent ranks, fed by repeat studies,
  so a field of one thing still steers a hive; major talents belong to an archetype, minor ones are shared more
  widely.

- **Talents live on cores; nanites are shells** (maintainer, 2026-12-30). Talents stay on the hive core (the queen)
  and are not tracked on nanites in tanks. A `NaniteStack` is an archetype and an amount: strain, version and talents
  move to the core. The archetype stays, so a machine can still need Growth or Industry nanites as its material. A
  swarm changes the hive's machines at once, rather than once the old nanites drain out, and players trade or steal
  cores instead of programmed nanites.
- **Machines link to hives.** A machine draws its talent bonuses from a hive it is linked to, not from the nanites it
  burns. Decided with the maintainer: a machine has **one link per kind of nanite it consumes**, so a machine that
  uses Growth and Industry nanites can link to one Growth hive and one Industry hive.
- **The host is a walking hive** (decided with the maintainer). Machines a host feeds directly
  (`NaniteHost.drawTo`) use that host's Archive talents, so the host's own tree keeps a purpose.
- **No falloff, and a limit per hive** (decided with the maintainer, 2026-12-30). A link gives the hive's full bonus
  wherever the machine is in range. Each hive supports a limited number of linked machines, and talents can raise
  it: a talent that adds machines competes with talents for efficiency or other effects, a tradeoff in a build (or,
  late on, a talent sink). Several specialized hives then beat one perfect one.
- Proposed (coordinator, 2026-12-30; not yet commented on by the maintainer): a machine links to a hive in range,
  the nearest by default, and another can be chosen on its screen; links are visible connections rather than pure
  proximity (overlapping hives would otherwise stack bonuses or make builds depend on block placement); a machine
  with no link still runs on its nanites, at base stats; crystals can later extend a hive's range (a job for the D30 lattice; wireless power already
  links leaves to the nearest node in range).

Replaces from D28: talent points from researched technologies (aspects from discoveries instead), integrating
talents in the host screen (swarming instead), and talents carried by nanites (talents on cores, read through links).
D28's archetypes, talent registry and stats stay.

Built (plan milestone M1, the data hives will use; no hive block yet): aspects (`femtocraft:aspect`) and hive subjects
(`femtocraft:hive_subject`) as synced datapack registries, a team's discoveries as ItszuLib team knowledge (its
DECISIONS D24) with the aspects derived from them, talents with `aspects`, `exclusive_group` and `taught`, the rules for
what a core can gain (`Talents.affordable`, `Talents.learn`), `HIVE` stats, and first-guess trees for Growth and Fauna
with stubs for Industry and Energy. Hosts can no longer spend talent points outside the Archive tree (those trees were
empty before), and the host screen shows the other trees with the aspects they need.

Built (plan milestone M2, the hive itself; one block):

- **The core** (`HiveCore`, a data component on `femtocraft:hive_core`): id, archetype, talents, generation, what it has
  studied. Made from a crafted hive core shell: put in a hive, it draws 50 Archive nanites, one a second, from a host of the
  team within 8 blocks.
- **The hive** (`HiveBlockEntity`): claimed on first use, like an Archive, and works for that player's team. It looks around
  itself, studies the subject worth most (`Hives.interest`: discoveries, then subjects new to the core;
  nearest first), and breeds nanites of its archetype. A study uses a nanite per 100 ticks.
- **Archive nanites are only the seed** (maintainer, 2026-12-30: turning Archive nanites into Growth ones did not feel
  right). They fill the shell and pay for the study that founds the core, drawn straight from a host as they are needed:
  no button to feed the hive and none stored in it. The host is wrapped in the same swarm as a subject being studied,
  streaming to the hive, and the screen names them. A founded hive never takes them again.
- **A founded hive lives on its own kind.** It breeds nanites out of matching material (`femtocraft:hive_food`: plants for
  Growth, meat and hide for Fauna, metal for Industry; Energy hives draw power wirelessly) and studies with the nanites it
  has bred, so taking them and letting it learn compete. What the team already knows is only studied while the hive holds
  50, so there is something to take.
- **Players say what a hive leaves alone** (maintainer, 2026-12-30: a core picks the nearest thing, so one oak log could
  beat a whole iron mine). Per hive block, from the start, so nobody can be stuck before unlocking it: kinds an Archive core
  must not become, subjects to skip (Skip drops the current study; the Skipped tab allows them again), and switches for
  studying and for feeding (off: nothing from a host, its food or power).
- **No repeats** (maintainer, 2026-12-31: a hive must not burn nanites on doing nothing). A core never studies a subject
  again, unless that can still teach it a talent. What the team knows but this core has not studied it still does, once,
  as that shapes what its swarms bring. Repeats used to shape that a little; now every subject a core has studied counts
  alike. The hive says when it has studied everything nearby, and when it is saving nanites (it studies what the team
  knows only from 50).
- **Trees say what is clicked** (maintainer, 2026-12-30): a yellow frame always means a click would choose it, so only the
  host's Archive tree has them. Hive trees show what the core has and what it gains by itself, a star marks talents from
  rare subjects, and a key under each tree says so.
- **Founding is gated by research**: `NaniteArchetype.unlockedBy` names a technology (`femtocraft:growth_hives` and so on,
  in `tools/technologies.json`). An archetype whose technology a datapack removed is not locked.
- `HiveRegistry` keeps every claimed hive with its core, for machine links (L1) to read while the hive is unloaded.
- All numbers are first guesses: 50 nanites a core, 1 per 100 ticks of study, 1 bred per 200 ticks, what each food gives, 200 power a nanite, the technologies' levels.

Implementation plan (with the defaults it assumes for the open points below): [PLAN-HIVES-ARTS](PLAN-HIVES-ARTS.md).

Built (plan milestone M3, swarming; every number is a first guess, not confirmed by the maintainer):

- **When.** A hive whose team's aspects afford its core another talent grows restless (denser motes, a hum, a chat line to
  the team) and swarms 2 to 10 minutes later. Its screen lists what it may gain.
- **What.** The copy gains one affordable talent. All have a chance; those whose aspects match what the hive saw around it
  count up to 5 times as much, what the core has studied up to 2 more, bent by up to half by the core's hidden temperament.
  One swarm in 20 ignores all that. What players told the hive to skip does not count as being around it.
- **Who stays.** Even odds, shifted (10% to 90%) by whose talents fit the surroundings better. Nothing is lost for good by
  missing a swarm: the hive always keeps one of the two, and can swarm again.
- **The other core** hangs as a small hive within 4 blocks for 20 minutes of game time, unloaded chunks included. A host
  catches it by hand; its time runs on in an inventory until a hive takes it, and a core that dies there leaves its empty
  shell. Only one at a time: a hive does not swarm again while its last swarm is out there, so one left alone does not fill
  its surroundings with cores.
- **Experience** (asked for by the maintainer; amount and timing are first guesses). Catching or breaking the small hive
  drops 10 points, and 5 more per talent of its core. One that dies uncaught gives none.
- **Eating a core** (the maintainer's idea; what it gives back is a first guess). A host recycles a core by holding use for
  3 seconds, with a warning on the screen that this destroys it; letting go keeps it. It leaves the empty shell, and gives
  back only what went into that core, so breeding cores to eat them gains nothing: 25 of the 50 Archive nanites if a host
  filled its shell (none for a swarm's copy), and 3 experience for each subject it studied itself, not those it was born
  with. Feeding a core to another hive is left for a later upgrade. It sounds and looks like eating any food.
- **Seeing and choosing** (the maintainer's requests, 2026-12-31). While a hive is restless, its screen pulses around the
  rim of the talent tree and around each talent the swarm could bring. A later technology, Guided Swarms, lets the team
  click one of them (yellow then, as everywhere) so that the swarm brings that one and no other; a second click leaves it
  to chance again. Which core stays is still chance. Where the technology sits (after Growth Hives and Pattern
  Recognition), its level and its text are an AI's first guess.
- **A bigger tree** (the maintainer's request, 2026-12-31). A button in the corner of the hive screen's tree lets the tree
  fill the screen; the same button puts it back.
- **Breeding bar** (the maintainer's request, 2026-12-31). Under the hive's count of nanites a bar in their colour fills until
  the next one is bred; it stops where it is while the hive is hungry, full or not feeding.
- **Handling cores** (the maintainer's requests). A core's icon shows its version where a stack's count would be. A hive
  takes a core only while it is empty: with one inside, a click with another core opens the screen, and the two do not swap
  there either.
- Not built: triggering, preventing and collecting swarms, choosing who stays, and seeing the odds (M4).

Built (plan milestone L1, machines linked to hives; every number is a first guess, not confirmed by the maintainer):

- **What uses hive nanites** (maintainer, 2026-12-30: "Optional boost in three machines"; before this no machine used any).
  The Nano Furnace and the Demolisher take Industry nanites and the Germination Chamber Growth ones. They work without
  them as they always did. With them a job runs at 125% speed for the same power, and a nanite lasts for 60 seconds of
  the machine's usual work. The linked hive's talents multiply the speed and lower the cost.
- **One link per kind of nanite**, no falloff, and 4 machines a hive before talents, within 16 blocks. The machines that linked
  first are the ones supported: when a swarm or another core lowers the limit, the last ones go without, and get it back
  once there is room.
- **Automatic, or chosen** (first proposed by the coordinator, not yet confirmed by the maintainer). A machine that holds nanites links to
  the nearest hive of its team with room, keeps that link while it works, and looks for another when it does not. A
  machine without nanites takes no place. Its Hive tab lists the hives in range to pick one, or none, and a choice is never undone
  by the machine. The hive's screen lists its machines.
- **Whose machine.** It links for the team of whoever placed it, or first opened its screen for a machine placed before
  this or built from frames. Only that team's hives count.
- **Seeing it.** As a job starts, a few motes fly from the hive to the machine.
- Not built: crystals extending range (A4), and uses for Fauna and Energy nanites.

Open: whether a full tree costs more than every aspect a team can discover, so a strain can never take everything
(or whether this-or-that forks alone keep builds distinct); whether trees are direct or this-or-that, and whether a
choice opens a different set of further talents (branches) or only decides that level (rows), proposed both, a few
major branches with rows inside, as one mechanism in data (an exclusive group of talents); whether the host's own
Archive tree works the same way or keeps D28's integrating; whether hives are only player-seeded or also generated
in the world (and whether an uncaught swarm could go feral); whether swarm windows are visible (proposed: an
agitated cloud and sound, and a line on the hive's screen); whether hives also act on their surroundings (a Growth
hive speeding up the crops it knows); whether a pushed-out core's timer runs in the inventory (proposed: yes, with a
vessel item that pauses it); who may catch another team's swarm; whether cores record their generation and parent
(the core could keep D5's `major.minor` version for this, now that stacks no longer carry it); whether a machine may
link to another team's hive (L1: no), and what a core holding talents beyond its team's aspects gives linked machines; what founds Utility and Military (their subjects are less obvious than plants or animals); which technologies
unlock which specializations; and what a study costs and how long it takes.

## D30. Nanite arts: conversion, the lattice, dissolution, vessels, constructs, integration — first loop IMPLEMENTED, the rest OPEN (proposal, maintainer, 2026-10-09)

The maintainer wants nanites to stay a magical analogue, and asked what Femtocraft could borrow from Thaumcraft:
integration (infusion), breaking items down by dropping them in, storage in the world with golems pulling from it,
and turning existing blocks into something new that joins a network the player only discovers later. The pieces
below form one loop: convert blocks, dissolve items into microstructures, store them in the world, move them, integrate.
Items marked proposed are suggestions not yet agreed. Built: see the end of this decision.

- **Conversion.** A host releases nanites into a vanilla block with a bare hand (as at first contact; no wand) and
  they rebuild it from inside, shown by motes crawling over it. Proposed set: crafting table to integration table,
  glass bottles to vessels, armor stand to construct husk, bookshelf to an Archive reading node. Some need the
  structure completed first (a crafting table with an amethyst cluster on top).
- **The lattice** (proposed). Crystal clusters are nodes of the Archive (first contact is touching one). Converted
  blocks near a crystal link to it without the player knowing, and blocks linked to the same node share microstructures
  and stability with no pipes. Later research or a host talent shows the links, and the Codex explains them. Moving and
  growing crystals (budding amethyst) extends it.
- **Microstructures** (working name; maintainer's idea, replacing "patterns" for the material). Dissolving keeps
  something fundamental to what was broken down that can be reused: a microscopic structure that is easier to
  extract than for the nanites to build themselves. Plants give capillaries; proposed others: wood a fibre scaffold,
  leather a collagen weave, bone a mineral mesh, silk protein strands, slime a gel matrix, glowstone luminous cells,
  redstone conductive filaments, iron crystal grains, ender pearls folded geometry. Integrations then read as what
  they build from (an item that moves fluids needs capillaries). Not "components": that is Minecraft's name for item
  data. Discovering a subject (D29) shows which microstructures it holds, and a pool only extracts discovered ones.
- **Dissolution in a nanite pool.** No furnace or machine: microstructures are extracted by throwing things into
  a pool of nanites in the world, which break apart whatever lands in it. Items sink and come apart in a fizz of
  motes, and the pool takes on the colours of what it holds; each item's microstructures come from the registry
  (the hive subject registry, D29, extended to items). Overloading or mixing leaves residue.
- **Vessels.** Nanites carrying microstructures settle in vessels placed in the world, visible as a cloud of the
  microstructure's
  colour whose density shows the amount; vessels at a pool's edge fill from it, and an attached item labels one.
- **Constructs.** A construct husk with a core carries items and vessels between places, like Thaumcraft's golems.
  Proposed: directed by markers placed on blocks (take from here, bring here); the strain in its core decides what it
  is good at.
- **Integration, in phases.** An item on the integration table, catalysts around it and microstructures streamed in (from
  vessels, or through the lattice) are rebuilt by nanites over time. An integration runs in phases (for example break
  down, bind, seat), and the table shows them. Early integrations are set up, then fire and forget. They use power,
  nanites and microstructures. Instability rises with mismatched microstructures, missing catalysts or a weak link; proposed
  stabilizers are nearby hives whose strains have steadying talents.
- **Time and space.** Later integrations need time slowed or sped up, or space folded, in some phases (the alpha's
  tech tree already ends at temporal and dimensional). These come from large multiblocks added to the integration
  setup, which idle and then draw power and materials hard during the phases that need them, so an integration tests
  the base's buffers and distribution at a moment the player chooses (the charging pole's lightning suits the
  bursts). Space phases need specific catalysts placed at specific places on the space multiblock, places known only
  once it opens up during the phase and different every time (the recipe decides which catalysts, the fold where), so a space phase is played rather than fired and forgotten. Time phases ask
  for something similar and/or for time to be toggled between fast and slow, fast costing extra resources for as
  long as it is held. An open fold is unstable and collapses quickly in normal time, so a space
  phase needs fast time to give the player room to place its catalysts. Phases combine: a complex recipe might have the player switch time to fast, open the space
  fold and place its catalysts, then turn time back once the space phase is done; a slow player spends longer in
  fast time and pays more for it. Late-game constructs can fill a space phase's places automatically, the automation
  reward for space as the swarm collector is for hives (D29). Proposed failures match the effect: a time slip ages or rewinds the item or wastes a phase; a space slip
  displaces the item or catalysts, or swaps nearby blocks. Proposed uses outside integration: speeding crops or
  hives, slowing a pushed-out core's expiry (D29), folded vessels that hold more, and folding linking distant
  crystal nodes.

Implementation plan: [PLAN-HIVES-ARTS](PLAN-HIVES-ARTS.md).

Decided (maintainer, 2026-12-31):

- The pool is a basin block (a plate since D38). It does not affect things it does not know about.
- Creatures count too: a discovered one that falls in dissolves, never players or tamed pets.
- A failed integration uses up the catalysts; a monumental failure destroys the item being upgraded.
- Results are magical items: armour, tools, and easier ways to make some other things (such as nanite cores).

Built (plan milestones A1 to A3; numbers, names and items are placeholders, AI-DESIGN `arts-*`):

- **Touch**: a host who has researched Nanite Arts sneak-clicks a block with an empty hand, or a glass bottle in hand
  (`Conversions`). Nanites are drawn as it goes on, and the change is given up if the host leaves.
- **Basin** (since D38 the Dismantling Plate, `DismantlingPlateBlockEntity`): takes apart what floats in it one at a time, using nanites of its own or a host's or
  hive's nearby, and pours into vessels within 3 blocks.
- **Vessels** hold one kind and keep it when broken; an item clicked onto an empty one labels it.
- **Integration table**: takes catalysts from stands within 3 blocks, microstructures from vessels within 4, wireless power, and
  nanites from hosts and hives. Risk = the recipe's own, plus useless catalysts on stands and weaves the item already
  has, minus steadying blocks and founded hives (`Integrations.instability`); it is spread over the phases so that the whole run
  has exactly the risk shown.
- **Results**: Capillary Bucket (16 buckets), Wary Lantern (lights and signals near monsters), a half-filled hive core
  shell, and three weaves: self-mending, wall grip, luminous eyes.

Rework under way (maintainer, 2026-12-31): the table is "too on-the-nose for thaumcraft and isn't quite femto-crafty". Decided:

- Integrating becomes a puzzle of opening an item, modifying it and closing it, with nodes inside like a tech tree.
- Going too fast, or closing it unfinished, is what fails; the item then comes out damaged or with side effects rather than
  being destroyed. Traps are not bad in themselves.
- The same item always has the same tree, so that a computer can later repeat how a player went through it. Computing is a second tier.
- Later the open item shows in the world, only to hosts who let the nanites change their eyes, and players can turn such
  indicators off. An empty-hand click is not how the first blocks should have to be found.

- The table stays as the place where items are opened, as a 3x3x1 multiblock; its theme needs more work.

- Vessels are too close to Thaumcraft's jars. Storage becomes blocks like drawers, with several slots, a front and a visible fill level,
  showing what each slot holds on a small screen. Blocks that touch merge into one store, and only a port block in it has to be in
  range of the basin or table: it takes in from the one and gives to the other.

Built for that (`arts/Drawers.kt`): Microstructure Drawers (two by two slots of 64) and the Drawer Port; `MicrostructureStore` is what
basins and tables see. Merging goes by touch, whichever way blocks face (`DrawerWalls`); only the look needs the same front.
Microstructures an integration has no use for never add to its risk, in drawers or vessels (maintainer, 2026-12-31). Vessels stay until the drawers have been played.

- The integration step needs raw nanites too, from a tank or port, besides those the basin uses.

Built for that (`arts/Supplies.kt`): every node costs microstructures and nanites (`LatticeNode.cost`), drawn from vessels, drawer ports and
Nanite Ports within 4 blocks of the bench (`Supply`). A nanite port reaches the nanite tanks and hives that touch it. What hosts carry does not
count, but each node also takes one Archive nanite of the player who adds it. Free in creative mode.

- The puzzle shows in the world, not only on a screen; for now to every nanite host, later to those with changed eyes.

Built for that (`client/WorldLattice`, `arts/BenchHands`): the open item's nodes float over the bench on a pane that turns to each viewer. Looking at
a node tells about it, using it adds it; using the item opens it, sneaking closes and takes it. The server checks each click again. The client setting
`inWorldIndicators` turns it off, and the screen stays: using the bench itself while the item is open shows it.

- Adding a node must not be click and done: its materials are drawn over time, visibly come over, and only then does it lock in.

Built for that (`Infusion`, `Lattice.infuse`): one thing every 8 ticks, all kinds evenly. If something runs out the node waits. This replaces the
three seconds each node took to settle: haste is now picking a node while others are still being drawn in, which leaves heat, and a fourth at
once shatters the item. Closing loses what is only partly in and leaves its heat. Taking the open item off keeps it, but heats it up (below).

- Next: an item must not stay open for free. Looking is fine, but holding it open drains something (power, heat); progress and
  additions to the table let weaker items be held open, while later items have a time limit.

Built for that (`Holding`, `Lattice.upkeep`, `Lattice.hold`): from the first node picked, every 10 s the bench takes one nanite of the most plentiful
kind from the ports, and one more for every three nodes. Without them the item gains a heat each time and closes itself as it is after the fifth in a row.
Every two blocks of `femtocraft:steadies_integration` near the bench spare one nanite, down to none. Taking it off unfinished leaves one heat, or it
would be a free pause. OPEN: nanites or power (`Supply.hold` is the one place to change), and the time limit of later items, which have no trees yet.

First draft built (`Lattices`, AI-DESIGN `arts-lattice`): one hand-placed tree for every pickaxe, on the screen of the
integration bench (`IntegrationBench.kt`, nine frames; anyone can put an item on it or take it off, also while it is open). Abilities add heat and
tension, supports hold them, seven nodes fit and none come out. Each takes 3 s to settle: adding sooner leaves heat for good,
and adding while three settle shatters the item. Unheld heat burns the digger, unheld tension damages the item and wears
it faster; a closed item can be opened again. The one-block table, stands and vessels stay until
everything they make has a tree, and have crafting recipes.
The pit (maintainer, 2027-01-01): picking a path through a tree "just doesn't feel right", and heat and tension were placeholders, so the tree is not built on.

- Instead a grid to place pieces in, with nodes in it that wake by connecting to them, so that one grid can be solved in different ways. Larger
  things have smaller grids in them: solve one, then plug it in as a node of the larger.
- It lies in an open pit in the world. Pieces come out of and go into the floor or slide to their next place, with piston sounds. The pit keeps
  its size and the grid is drawn smaller, up to 9x9; 3x3 is only for the most basic crafts.
- A piece always does the same: no better versions of the basics. Composites of two carry both side effects, or one is removed by how they are
  made, and keep the benefits of both.
- Arranging comes first, without hurry. Then a run that has to be kept alive by hand, as pieces go wrong in their own ways.
- The first crafts only arrange microstructures. Nanites are the first addition, then FLOPS and others; saved patterns are a later tier, a payoff for automation.
- Next: nodes need an amount of something even when connected, one quantity to begin with (Flow, proposed), which is what makes composites needed.

- Pieces are items in the hand from the beginning, not picked from a row, which also gives those knocked out a use. They are structural, crafted
  empty, and have to be filled with microstructures, which stay in the drawers (something like 8 each).
- Looking at a node says what it adds and what more it costs (nanites, FLOPS), which has to be worked on too.
- Pressure, so that there is a reason to use each piece other than matching it to a node. Patterns also have locked spots to deal with and plan around.
- A slot in the grid in which an item has to be placed as a catalyst.
- What one looks at is described at the spot by default; a client setting moves that to the screen or over the pit.
- A block over the middle of the pit, two or three blocks up, from which particles and beams (power, logistics) go to what is being filled, with
  further blocks on it, for example to serve more at once. It may become a multiblock of its own, and is what in the end automates the pit.

First draft built (`Grid`, `LatticePit`, AI-DESIGN `arts-grid`): one 7x7 grid, the Cutting Edge. Nodes wake by the pressure that reaches them (numbers below); the last also takes four Industry nanites. Branches do not share pressure. Pieces (`PieceItem`) have crafting recipes, go in from the hand and come
back out whole:

| Piece | Good for | Goes wrong |
| --- | --- | --- |
| Lattice link | Carries pressure, and leaks 1 for each open side beyond its way in and out (branches are open sides too) | A loose end knocks a neighbour out |
| Lattice brace | Closes the sides it touches, takes 1 off the core | Never |
| Gel cell | Links touching it do not leak | Creeps into an empty spot |
| Lattice channel | Carries without leaking | Bursts without a brace beside it |
| Crystal seed | Adds 1 to each node touching it | Without an empty spot beside it, pushes a neighbour out |

Locked spots are inclusions, which only close sides, and cracks, which count as two open sides. The catalyst slot takes a flint, and nothing
can be run before it is awake. The run fills pieces from the core outward, a unit every half second from drawers and nanite ports in reach. An empty
piece is a cage with some of its material in it; the material rises in it and then it locks down into the floor. Trouble warns for 2.5 s in which pressing it stops it. What is knocked out hovers over its spot until it is pressed back in. A gap holds the run up and goes on losing
material. FLOPS are not taken yet.

The pit starts from an iron pickaxe "or something similar" (Chris, 2027-01-01), not from iron: whatever is in the tag `femtocraft:takes_cutting_edge`. A
finished run makes an item of its own of it, the Cutting Edge, rather than only adding to the pickaxe (Chris, same day, "for now"). It is a pickaxe as good as an iron one
and keeps the name, enchantments and wear, with a weave for each node that was awake: it lasts twice as long, digs half as fast again, mines what diamond does.
One that lacks some can go back in. Parts that plug into larger grids are still the plan for larger things.

First version of the block above (`PitHead`, AI-DESIGN `arts-pit-head`): a run needs a Lattice Head over the pit. What comes from ports flies to it, and it sends it down: microstructures as a beam in their colour, nanites as motes. Each
head fills a piece of its own, and a tower of Lattice Pumps on one (three at most) makes that head faster (Chris, 2027-01-01: more heads rather than
a taller tower, which is for speed). What is worked on hovers over the core and turns, like something in the world rather than facing whoever looks (Chris, 2027-01-01). Proposed next, not decided: one that places a saved
pattern.

Pressure as the gamble (2027-01-01). The maintainer was "not a fan" of how "preventing failures is just a matter of materials, versus risk/reward and/or heftier
investments". So, built as a first version (numbers and details proposed, AI-DESIGN `arts-grid`):

- The core's pressure is set by hand, 4 to 14, before a run and during it. A pit holds 6 safely, and up to there only pieces with a reason to go wrong do.
- Past that is strain. Every piece but a brace can go wrong, also a fused one, which comes loose and has to be filled again; the more strain, the more often and
  with the less warning. A piece beside a brace goes wrong half as often as others, but each brace takes 1 pressure off the core.
- What a failure under strain costs (decided): "Materials first, losing a locked effect if worse, pickaxe if lost all locked effects and another failure occurs".
  How often it is worse grows with the strain: always from 8 on. Effects the item came with count as locked in, after those of this run.
- A last chance (maintainer): "the player has like one (or two) last seconds to push down the parts needed to reactivate a node" before the item goes, and the same before a run
  completes, "to activate more nodes"; the whole board flashes for both. Proposed: two seconds, for the item half a second less each time down to one; up to three parts rise; all of them
  down brings a lost node back, locked in. At the end, nodes within 2 pressure of waking rise with what leads to them, and take the nanites they always do. With nothing to wake the board
  only pulses for a second. Nothing else can be done meanwhile, also not taking the item out.
- A run locks the layout (maintainer): nothing is placed or removed while it runs. What came out or crept off goes back with one press, for nothing. The pressure can still be set.
- Text during a run is only what to press down, what is waited for, and at the core how to end it (maintainer).
- During a run, what came out shows as a small piece floating over a red spot, what waits to be filled stands empty in its place, and an orange edge means there is nothing to fill it with. Flashing is for trouble.
- Nodes lock in after 8 seconds of enough pressure. Using the core ends a run early and keeps what is locked in, which is the other half of the gamble.
- Too much pressure is a problem too (decided), depending on the node: the first wakes at 5 to 6 and the slot at 4 to 7, so a design for the strong nodes (10 and 12)
  has to lose pressure on the way to these. Seeds add 1, not 3. All of it can be awake at 11 with nothing loose.
- The large investment is a Pressure Clamp on each corner of the gantry: 2 more pressure held for 100 power a second, while that is needed. Four hold all there is.
- A head that presses trouble down by itself is not wanted until it shows that players need the help (decided).

The topper (decided): heads that "just hang in the world" are out; it "should build upwards from the 4 corners and then provide a place to mount the upgrades". That is the
Lattice Gantry (`Gantry`, AI-DESIGN `arts-pit-head`): one item used on the pit raises it layer by layer from the rim. Heads hang under its five mounts, pumps
stand over their head, clamps on the corners; using any of them on the pit or the gantry puts it in the nearest free place, and they fall with it. This replaces the
heads placed anywhere above.

Open: whether trees are generated from one shared pool of nodes, microstructures carried by the host's swarm as the cost, and trees for things that are not tools.

Open: the final name for microstructures and the set of them; whether markers are the right way to direct constructs; whether the
lattice is the only way microstructures move between blocks, with constructs moving items; what becomes of the existing
nanite tanks, nanite vault and host-fed machines (a later tier, or retired); whether time and space could later come
from strains (Temporal and Dimensional archetypes) instead of power; how harsh slips are (proposed: early ones cost
only materials, displacement and worse for high tiers); and whether failures can release runaway swarms (grey goo,
the counterpart of Thaumcraft's flux and taint).

## D31. Autocrafter and computation cable — IMPLEMENTED, numbers OPEN (maintainer's spec, 2026-11-26; details proposed)

The maintainer asked for an autocrafter that runs on power and FLOPS, and for a thin cable joining mainframes to the
machines that need FLOPS. The spec is the maintainer's; the numbers and the details marked proposed are
suggestions to confirm or change.

- **Autocrafter** (block `autocrafter`). It is given one crafting recipe and crafts it whenever it can. It has a 3x3
  grid of holder slots: each slot shows a ghost of the item the recipe needs there and holds up to N x M of it, where
  N is how many of that item one craft takes from the slot and M is the block's buffer multiplier, how many crafts it
  can hold. Vanilla crafting takes one item per slot (N = 1), but N stays per slot so other recipe kinds can take
  more. M belongs to the block type, so tiers can raise it later; the basic autocrafter has M = 4 (maintainer, 2026-11-26).
- **Holder slots** (proposed) take anything the recipe's ingredient accepts in that place (any planks for a recipe
  that takes planks), with the example item as the ghost. A slot holds at most a stack of its item, so recipes with
  unstackable ingredients buffer fewer crafts (open: hold more than a stack).
- **Setting the recipe** (maintainer: no items needed; details proposed). The recipe lives on a crafting template
  (`crafting_template`, pattern in the `femtocraft:crafting_pattern` component) in the autocrafter's template slot, an
  extra cost per recipe; the autocrafter crafts only while an encoded template is there. With a blank template in the
  slot, the player sets ghosts in the grid by clicking a holder slot with an item (nothing is taken; an empty hand
  clears it) or through JEI's recipe transfer, sees the result, and presses Set recipe, which writes the pattern onto
  the template. Shorthand: if the grid already holds real items, Set recipe takes the pattern from them and they stay
  as the first buffered craft. An encoded template moves the recipe between autocrafters; Clear recipe blanks it and
  hands buffered items back. Recipes are vanilla `crafting` recipes looked up by the pattern; remainders (empty
  buckets) go to the output.
- **Cost** (proposed). Each craft takes 100 FLOPS and 40 power, at most one craft a tick. The autocrafter is a
  computation job (`FragComputationLeaf`, consumer) only while a craft could go (inputs buffered, room in the output,
  power), so idle autocrafters take no FLOPS. Power comes from wired or wireless power like the mainframe.
- **Sides** (proposed). Items go in to the holder slots and out of a nine-slot output buffer through ItszuLib sided
  configuration and item auto IO, as the processing machines do.
- **Cabling is the computation conduit** (maintainer, 2026-11-26). The existing crystal computation conduit (D19,
  `computation_conduit_crystal`: quarter-block `wire_thin` model, circuit-pattern texture) is the cable the maintainer
  wants; no new block. It joins mainframes, jobs (autocrafters, Archive Interfaces, logistics conduits) and other
  conduits into one `ComputationNetwork`.
- **Conduit colour** (proposed). Client side, a conduit's tinted circuit layer takes the average colour of the blocks
  it attaches to (`Modules.COLORABLE`, so a mainframe's crystal colour); a conduit attached to nothing takes the
  average of its neighbouring conduits, so colours spread along a line and blend where they meet. Until now every
  conduit has had one fixed colour; this is the first to blend.

**As built** (2026-11-26; `industry/Autocrafter.kt`, `computation/ConduitBlend.kt`, tests in
`dev/AutocrafterGameTests.kt`). Everything above, with these choices:

- Holder slots take an item when the encoded recipe still matches with it in place of the example and makes the same
  result item (`AutocrafterBlockEntity.accepts`), so tags and shapeless recipes work without mapping ingredients to
  slots. Capacity is `min(N x M, the item's stack size)`; M = 4.
- While no encoded template is in, a plain click on a grid slot with an item sets its ghost (nothing taken) and a click
  with an empty hand on an empty slot clears it. Real items get into the grid by shift-click or drag (or are left over),
  and Set recipe reads them before ghosts. Automation puts nothing in while editing.
- The template slot holds one template. Clear recipe keeps the old pattern as ghosts, to edit.
- The FLOPS job holds at most one craft's FLOPS and asks for them only while a craft could go; the craft itself happens
  in the block's tick once the FLOPS are there. Gathered FLOPS are saved.
- The conduit's blend counts conduit hops back to a coloured block and gives up past 32, so a line cut off from every
  coloured block loses its colour instead of keeping it forever. Only a block with a colour counts (a mainframe without a
  wireless parent has none), and the colour shows within half a second through the existing tint watch.
- Not done yet: JEI recipe transfer into the grid, recipe kinds other than vanilla `crafting`, tech tree gating, and
  textures beyond the generated front and template placeholder.

Later: the conduit's crystal texture may be too busy (maintainer, 2026-11-26; revisit the art). Whether item and fluid chips on logistics conduits can reach this network.

## D32. Machine lights: the colour tab — DECIDED (maintainer's request, 2026-12-02; details proposed)

Machines whose colour came from a crystal (their own, or their wireless parent's) now take it from a player-set colour
effect, ItszuLib's colour tab (ItszuLib DECISIONS D23): solid, a pulse from black or a fade between two colours, with an
adjustable cycle, each colour picked or "From crystal". `crystalColorEffect { crystal }` (`core/Frags.kt`) is the
fragment; it starts on the crystal's colour, steady, as before. `FemtoMenu` adds the tab for any block whose colour is
an effect.

- On the tab: the nano furnace, demolisher, the autocrafter, the crystal
  charging and storage arrays and heat exchanger, the nanite extractor and infuser, and the mainframe.
- Left as they were: the crystal mount (its colour is its crystal, which the beams and the machines' "From crystal"
  read), the germination chamber (its colour belongs to the whole structure; a tab would need to set it on the home
  block), the atmospheric and cryo bases (no tinted model), and conduits (blended or fixed).
- Without a crystal the lights give `FragDerivedColor.NONE` (opaque black, "no colour") as before, so tints and the
  conduit blend fall back to their defaults. A pulse's black moment is that colour too, which changes nothing for
  machines (their default tint is black); a conduit beside one leaves it out of its blend for that moment.
- The effect is not kept on a broken machine's item.
- Conduits beside a machine blend its effect's colour as it changes (within half a second).

**Lights drawn by a renderer** (maintainer, 2026-12-02). Re-tinting rebuilt a chunk section ten times a second per
animated machine, so the lit machines' colour layer is now drawn by `FemtoRenderers.MachineLightsRenderer` instead:

- `tools/gen_assets.py` `LIT_MACHINES` lists them. Their block models keep the base cube and front only (still baked);
  the colour cube is `part/machine_lights_<facing>` (a hair inside the block, so it never fights the base), drawn every
  frame in the effect's colour at the partial tick, full bright, so it reads as a light. Their items use
  `<name>_item`, the whole v3 model with its constant tint, as before.
- The lights fragment no longer ticks to re-tint (`addFragment`, not ItszuLib's `addColorEffect`), and the lit machines
  have no tint source; only the Archive Interface keeps the baked, tinted machine model.
- The side configuration panel's 3D view draws block models only, so the lit machines add their colour layer to it
  through ItszuLib's `BlockSceneBlock.registerExtra` (the colour of the moment it opens).

## D33. Power tiers, wired storage and the gates between wired and wireless power — DECIDED (maintainer, 2026-12-31; numbers and costs proposed)

**Power tiers** (maintainer): tier 0 is crystal mounts with raw crystals, tier 1 manufactured crystals, tier 2 wired
power, and tier 3 Femtocraft's own replacement for the crystal mount, a drop-in with the crystal included. The 2020 v3
notes opened instead with crystals carried between machines by hand, then wired, then wireless; that was dropped because
"pulling crystals in and out of machines is a bit...much, to begin with". Crystal mounts never interface with wired power.

**Wired storage** (`power/PowerCubes.kt`) is the 1.7.10 alpha's two cubes. A conduit network fills them with its surplus
and draws on them when it runs short (`PowerStorageNodeType.STORAGE`); storage never refills storage.

- **Micro Cube**: one block. It keeps its power on its item when broken; an empty one drops a plain item, which stacks
  and is what a Nano Cube's frames take (a charged one is refused, so its power is never lost to a build).
- **Nano Cube**: a 3x3x3 frame multiblock (maintainer), built around Micro Cubes. The battery is shared state on the home
  block; a network counts the cube once however many conduits touch it. Broken, it packs into one item that keeps its
  power, like the vaults (D23).
- **No input or output sides** (maintainer): the alpha's port settings are gone, and every outer face connects. Choosing
  input, output or none (or just connected or not) per side in the screen, as for items, is a later nice-to-have.
- **Colour** (maintainer): the alpha's blue and green are now lights with the colour tab (D32), starting blue and green.
  The Nano Cube has one colour for all its blocks, kept on the home block (`FragHomeColor`), so any block's screen sets it.
  As for machines, the colour does not stay on a broken cube's item.
- **Textures** are the alpha's, split by `gen_assets.py` (`power_cube_textures`) into a base with holes and a grey light
  layer that keeps the alpha's animation; the originals are in `art/power_cubes`. The Nano Cube's picture spans each side,
  so each block's state says which of the 27 it is (`FrameMultiblock.CELL`).
- **Placeholders**: capacities (50,000 and 5,000,000; the alpha's were 10,000 and 2,000,000, but a charging array alone
  holds 10,000 now), transfer rates (200 and 5,000 a tick), the Nano Cube's materials, and the recipes, including the
  crystal power conduit's, which had none. Neither cube is behind research.

**Gates between wired and wireless power** (`power/PowerGates.kt`): two separate one-way blocks (maintainer). The **Power
Pedestal** sends wired power into the wireless network, and the **Power Sink** draws wireless power into the wired one. Each is
a consumer on one network and a producer on the other, with one small battery (2,000, passing up to 200 a tick) between.

- **Full wireless nodes** (maintainer): they link with crystal mounts and each other within 8 blocks, draw beams, and
  machines attach to them and take their colour (they have the colour tab). Power may only move one way through them, but like
  any node they join the networks around them. Crystal mounts still never touch wired power.
- **They go last** (`priority` on the power nodes, ItszuLib's `Distributable.priority`): machines fill before a gate takes
  any, and generators are emptied before a gate gives any. They do draw on storage: a sink empties crystals and storage
  arrays into the wires, a pedestal empties power cubes into the wireless network.
- A pedestal and a sink between the same two networks pass power round without making or losing any. That is wasteful to
  look at but harmless; the Orbital Equalizer below is the answer to wanting both ways.
- **Conduits attach to their plates** only: the pedestal's top and bottom, the sink's bottom. An arm to an open side would
  end in the air.
- **Models** are v3's `power_pedestal` and `power_sink`, made for other blocks it never finished: placeholders, to be
  replaced (maintainer). The sink's texture still had the
  guide lines of its UV map: `gen_obj.py` fills those of its cage from the texels beside them, and turns its light layer grey.
  The moving parts of both are now square rings (D34). Which model is which gate, and the numbers and recipes, are proposed.

**Orbital Equalizer** (`power/OrbitalEqualizer.kt`): one much more expensive block that evens out the two networks,
kept at about half charge (maintainer). The name and texture are those of the 1.7.10 alpha's Orbital Equalizer, which did
the same between its Micro and Nano power levels (`art/power_cubes/BlockOrbitalEqualizer.png`, split into base and light
like the cubes').

- **To the wireless network** it is a full node, like the gates, and a storage (maintainer): it gives when machines run
  short and takes the surplus.
- **To the wires** it is a consumer for what it lacks to half, and a producer for what it holds over half
  (`BalancedBattery`). So a wireless shortage is paid by wired generators and cubes, and a wireless surplus goes to wired
  machines and cubes. At half it neither gives nor takes, so unlike a pedestal and a sink it never passes power round.
- **When the wires run short** it also draws on wireless storage, which as a storage it could not (storage never fills
  storage): up to what wired machines lack and the wireless network can spare once its own machines have theirs
  (`IWirelessPowerStorageNode.draw`). The maintainer's "acts as a balancer between the networks" is read as covering this.
- **It goes last** on both sides, as the gates do, so each network uses its own generators and storage first. Gates and
  equalizers are not counted when a network's shortage is measured (`PowerBalance`), so they never answer each other.
- Without a machine in need nothing moves: full cubes do not fill empty crystals, nor the reverse. Surplus is not quite
  symmetric, which follows from being a storage: wireless generators' surplus fills cubes, but wired generators' surplus
  does not fill crystals (a Power Pedestal does that).
- Conduits attach to every side, and it has the colour tab. A new one is empty, and the wires fill it to half first. Its
  power is lost when it is broken, as the gates' is.
- **Placeholders**: it holds 20,000 and passes up to 1,000 a tick (a gate: 2,000 and 200). The recipe takes both gates, two
  Micro Cubes, a Micro Logic Core and four Phasemetal ingots. No research is needed.

## D34. Blocks stay blocky — DECIDED (maintainer, 2027-01-01)

"Things should stay blocky, keep right angles and stuff. Roundedness is kept to a minimum." Later the same day: "45 degree angles work too", "if used sparingly".

For a new block model or renderer:

- Build it from boxes whose faces are at right angles to the block's axes. No spheres, rings or cylinders.
- A 45 degree side is fine here and there, as an accent. No other slants, and not so many that a shape reads as round.
- Show shape with texture, steps and gaps between boxes, not with more polygons.
- Reuse the original textures where a model is rebuilt.

**Nanite hive** (the maintainer's pick of three drafts): v3's ball is replaced by eight cells around a light that shows between them in the core's colour
(`hive_core` in `tools/gen_obj.py`), inside v3's frame and in v3's textures. The swarm it pushes out is the same at half size.

**Germination chamber** (maintainer: "definitely" breaks the rule): v3's six sides are squared off (`chamber` in
`tools/gen_obj.py`): a square base, bed and roof with a post at each corner around the glass (the maintainer's pick of three drafts). Its pictures are cut from v3's
texture (`square_chamber`). The sprinklers slide over the soil; v3's swung, which would put them at an angle.

**Crystal mount** (maintainer: "sort of" breaks it): a stepped claw on each side instead of the slanted grips (the
maintainer's pick of three drafts), and the crystal a stepped box (`crystal_mount` in `tools/gen_obj.py`, in v3's texture). Nothing in it
spins any more, v3's did ("if it's blocky, it probably shouldn't rotate"); the crystal floats up and down.

**Power Sink and Power Pedestal** (the maintainer's pick of three drafts each): the sink's sphere and round rings are square rings that
fall through its cage, shrinking, into the floor; the pedestal's circling rods are square rings that climb its waist. Each moves the way its
power goes: into the wires, or out of them (`power_sink` and `power_pedestal` in `tools/gen_obj.py`, drawn by `PowerGateRenderer`). v3's cage and
plates stay; the plates' 45 degree sides are allowed.

**Crystal Cluster** (the maintainer's pick of three drafts): its ten crystals hang where v3's did, but upright and square with stepped tips
(`crystal_cluster` in `tools/gen_obj.py`, in v3's texture). Each still bobs; the big one no longer turns.

Every block model and renderer was checked on 2027-01-01, and no older block breaks this any more.

## D35. Light on the server, the network and the frame — DECIDED (maintainer, 2027-01-02; how is proposed)

"We should also make sure all of this is TPS and network efficient. We don't want to overload clients with data on login, and we don't
want to slow the server down." "similarly, visual effects should be FPS performant as well."

`tools/bench.sh` measures it (`dev/DevBenchmark.kt`): on a dedicated server, a base of 2,300 conduits, 300 machines, 16 hives, pits and
multiblocks with a pretend player who counts every packet; with `client`, one scene of effects after another, timed on the render
thread. Numbers depend on the machine, so compare runs of the same one. The first round (2027-01-02, on a slow cloud machine) found:

| | before | after |
|---|---|---|
| Tick, whole base | 5.95 ms | 3.1 to 3.4 ms |
| 200 lit machines in sight, added to a frame | 37 ms | 3 ms |

- Conduits remember the arms they last synced (`ConduitArms.Sync`) and logistics conduits their chips' connections, until either
  changes; networks skip conduits without leaves or chips.
- Saving a machine's progress no longer asks its neighbours to look for a comparator output (ItszuLib DECISIONS D25).
- Renderer parts all go through one render type (`FemtoRenderers.draw`). A part whose textures hold both solid and cutout
  pixels made the two types take turns, and every turn was a draw call: several for every machine, every frame.
- Login sends little of ours (pits nearby are most of it). A running lattice pit is the chattiest block: it syncs its whole state every beat.

## D36. Crystal-slot machines retired — DECIDED (maintainer, 2027-01-02, "for now")

The Crystal Furnace, Crystal Crusher and Crystal Liquifier are removed. They ran on a power crystal put into them by hand, which the
power tiers moved away from (D33). The furnace and crusher otherwise repeated the Nano Furnace and Demolisher, the liquifier's gritty slurry had no use,
and none of the three had a crafting recipe. Placed ones disappear from older worlds.

- Crystals still go by hand into the crystal mount, charging and storage arrays, heat exchanger and focusing chamber, which are about power.
- Gritty slurry stays registered, so tanks that hold some keep it, but nothing makes it.
- v3's picture for the liquifier is kept in `art/retired`.

## D37. Industry and magic make each other's parts — PROOF OF CONCEPT (maintainer, 2027-01-02: "let's start Proof of concepting the industry/magic progression")

The first slice of the progression plan: two machines that each need something only the other side makes. Decided by the maintainer:
activated riftiron takes Industry nanites and mineral mesh, activated phasemetal Energy nanites and conductive filaments; ore beyond 2x is a
longer chain of materials, not a better machine (ore, 3 crystals, 3 dust, 3 ingots). Everything else here is proposed.

| Step | Side | Needs |
|---|---|---|
| Dismantling Plate makes mineral mesh and filaments, Industry and Energy hives breed nanites | magic | iron, gold, ores to study, power for the Energy hive |
| Nanite Infuser activates metal (1 nanite, 2 microstructures) | both | the two above, power |
| Crystallizer grows 3 crystals from an ore (1 Industry nanite, 250 mB water) | industry | activated riftiron to build, nanites to run |
| Demolisher, then furnace: 3 ingots | industry | power |
| The crystallizer leaves 1 mineral mesh in a vessel nearby | back to magic | |

- Machines take microstructures from vessels and drawer ports within 3 blocks (`arts/NearbyStores.kt`), as the plate fills them. They
  look when a job starts, and once a second while there is too little.
- The infuser's tank holds 16 of each kind some infusion uses, so a hive of one kind cannot fill it up. The crystallizer uses the same
  Industry tank as the other machines: seeds first, and the rest makes it faster (D29).
- Both say on screen what they wait for. An infuser needs Molecular Manipulation to be put down, a crystallizer Advanced Chemistry
  (`ResearchBlockItem`, as the arcing horn did); what stands keeps working.
- Other mods' ores join with the tag `femtocraft:ore_crystals/<name>` (docs/COMPAT.md).
- Raw ore goes in too, at two thirds of an ore block's yield, as in Mekanism, because Fortune multiplies it (maintainer, 2027-01-02): 2 crystals, or
  1 dust and a 1 in 3 chance of another.
- Cores made in the lattice pit: D39. Open: the 4x chain with slurry.

## D38. Basin and vessels redrawn — DECIDED (maintainer, 2027-01-02; details proposed)

"if we're relying on microstructures more, I really want to revisit the look of the nanite cauldron and the jars", and "The cauldron might need a
different name/approach/way of interaciton". From drafts seen moving in game, the maintainer picked the Dismantling Plate (over a swarm held
between claws, and a well) and the lattice for vessels.

- **Dismantling Plate** (`arts/DismantlingPlate.kt`), instead of the Nanite Basin: a low plate. A thing put on it by hand, dropped there or piped in
  hovers over it while nanites eat it from below. It holds "only a single item at a time, so you can't queue a whole bunch", and using it
  "shouldn't remove its contents, since it's actively being destroyed" (maintainer, 2027-01-02): neither do pipes, and breaking the plate loses what
  was begun on. What is dropped on a busy plate slides off. It takes only what the team has discovered.
  Creatures that step on it are taken apart, or are put there on a lead; players and anyone's animals are safe, as before.
- What is drawn (`client/Dismantling.kt`) is the real thing: a block as 8 x 8 x 8 cubes with their bits of its texture, an item as the pixels of its
  picture. Things with a model of another shape show as a cube of their texture; nothing that can be taken apart has one yet. All of it follows
  from the job's progress, which clients count themselves, so it costs the server one sync per thing. Sides that face away are left out, and from
  16 blocks on the cubes are larger. On the slow cloud machine of D35, without a graphics card, 100 plates at work add 7 ms to a frame, 200
  half-full vessels 5 ms (8 ms before those two), and 100 plates 0.02 ms to a tick.
- **Microstructure Vessel**: an open frame with one cube for each microstructure in it (`client/NaniteCubes.kt`), still with its screens.
- **Microstructure Drawers**: each slot is a shelf with a cube for each one on it, over the screen that names them, like the vessel, instead of a
  liquid behind the text. A wall holds thousands, so whole rows are one piece with a picture of cubes (`NaniteCubes.shelf`): a wall of 200 close by
  costs what the liquid did (17 ms on that machine, nearly all of it icons and numbers, which now show from 14 blocks instead of 24); single
  cubes cost twice that.
- Basins in older worlds become plates (registry aliases). The recipe no longer takes a cauldron; the touch conversion still does.
- Kept for later: the cartridge draft, a sealed vessel that stacks, as what logistics conduits could plug into (proposed).

## D39. The best machines need a core made in the lattice pit — PROOF OF CONCEPT (maintainer, 2027-01-02; details proposed)

Decided: the best machines need a core that a host made by hand, "made in the nanite art stuffw e just made, yea". The rest is proposed.

- Industry builds a **Machine Core Housing** (activated riftiron, nanoweave, amethyst); the pit makes a **Machine Core** of it on a grid of its own
  (`Grids.MACHINE_CORE`: 7x7, the core at the left edge instead of in the middle, a slot that takes a basic circuit).
- Any core runs a machine. A housing with the slot and one node woken is enough, and can be laid out at a pressure every pit holds. The other nodes make it
  better, and need more pressure or nanites:

| Node | Wakes at | What the machine gains |
|---|---|---|
| Thrifty | 4 to 7 | jobs take half the power |
| Quick | 9 and more | jobs run 1.5 times as fast |
| Fertile | 11 and more, 6 Industry nanites | one nanite seeds two jobs |

- A core that lacks a node goes back into the pit for it, as the Cutting Edge does.
- The core sits in a slot of the machine, not in its recipe: it can be seen, swapped for a better one and moved to another machine, and it does
  not wear out. So each machine costs a player one run in the pit, and nothing after that stops a factory.
- The Crystallizer is the first. One that stands already stops until it gets a core, and says so on its screen.
- One kind of core for every machine, for now. Pipes don't put cores in or take them out.
- To see it: `-Pshowcase=91` (the grid laid out), 110 and on to 112 (the slot).

## D40. Microstructures travel by cartridge and by conduit — PROOF OF CONCEPT (maintainer, 2027-01-02; details proposed)

The maintainer noticed that microstructures could not really be moved, not even by hand: only by breaking a full vessel or drawers and setting them down
elsewhere. Two ways now, by hand first and by pipe after, as the plan has it for everything both sides share:

- The **Microstructure Cartridge**: one kind, up to 36. Use an empty one on a vessel, a drawer's slot, a drawer port or a machine's tank to fill it, a filled one
  to pour. From a mixed tank it takes the kind there is most of. Sneaking sets it down as a small block, which plates, tables and conduits
  use like a vessel. Empty ones stack to 16.
- The **Basic Microstructure Chip**: conduits move them like nanites, 4 an operation, with the same channels and filters. A filter entry is set by clicking
  with a cartridge that holds the kind. A drawer port stands for its whole wall.
- The Dismantling Plate gives to both and takes from neither. The Nanite Infuser keeps 16 of each kind some infusion uses, and uses those before it
  reaches for a vessel; the Crystallizer keeps up to 16 of its leftover mineral mesh for a conduit when there is no vessel. What a machine keeps is lost with it.
- Networks ask every output for room each tick, so a port's wall is looked up every one to two seconds, and keeps which tank had room for a kind, or that
  none had: 20 chips trying to fill a full wall of 200 drawers cost 6 ms a tick before, 0.16 ms now (`tools/bench.sh`). Chips notice within two seconds
  that a full wall has room again.
- To see it: `-Pshowcase=115` (a vessel into drawers and a cartridge), 116 (a chip's screen with its filter).

## D41. A mining rig takes the ores and leaves the rock — PROOF OF CONCEPT (maintainer, 2027-01-02: only ores by default, strip mining optional; details proposed)

The Mining Rig is a 3x3x3 frame multiblock ("an autominer should be a multiblock, just to be more impressive", maintainer) that needs 16 activated riftiron ingots, 4
basic circuits and 2 energy regulators. Broken, it becomes one item that keeps what it holds. Industry nanites seep down, bring up one ore after another and leave
stone, deepslate or netherrack in its place, so the land above stays as it was.

- **Its zone** is centred on it: 17x17 blocks, 25x25 with a wide head, from its foot to the bottom of the world. It is marked as the maintainer described: a glow stick
  comes up just outside each corner, with v3's logistics beam between them and to the rig, purple for ores and red for strip mining. A button hides it for everybody.
  The placement preview shows the zone too.
- **What it takes** puts itself together over the rig out of nanites, and a square on the ground closes in over it. Looking at the rig from up to 16 blocks away
  shows the zone, the layer and the block through the rock.
- **From the bottom**: a button in its "What to dig" tab starts with the deepest layer, once the technology Deep Boring is researched (maintainer: "a research or specific head").
- **List**: nine entries that it takes only, or leaves. Raw iron or any iron ore stands for every iron ore; a plain block for itself.
- **Strip mining** is a switch on the rig's screen: it takes every block below and leaves a pit. The maintainer asked for it as an option, off by default, that server
  owners can turn off. So the switch starts at "Ores only", and only works where the server config `stripMining` (`femtocraft-server.toml`) is on, which it is not at
  first. Turning it off there sends every rig back to ores. Blocks with a block entity (chests, machines), fluids, unbreakable blocks and spared ones stay. Ground as
  hard as stone takes half a second and a tenth of an ore's power and nanites.

- Both sides meet in its **Mining Head**: industry makes the blank, the Lattice Pit makes the head of it on a grid of its own, with a diamond in its slot. The rig does
  nothing without one; the head does not wear out and can go back into the pit for a node it lacks.

| Node | Pressure to wake | What it does |
|---|---|---|
| Wide | 4 to 7 | reaches 12 blocks out instead of 8 |
| Quick | 8 and more | half as fast again |
| Whole | 11 and more, 6 Industry nanites | ores come up whole, which the Crystallizer makes more of than of raw ore |

- 5 seconds and 1000 power for an ore as hard as iron's, longer for harder ones. It goes layer by layer from the top, down to the bottom of the world.
- What comes up is what a netherite pickaxe would get, without its experience. It posts a block break event first, so that mods that protect land can refuse. Ores in the tag
  `femtocraft:mining_rig_spares`, unbreakable ones and ones with a block entity stay.
- Light on the server: a rig looks at 64 blocks a tick and only between two ores, passes over chunk sections without ores, never loads a chunk, and rests ten minutes
  after a pass that found nothing (or until it gets a wider head).
- Rigs whose areas overlap don't know of each other yet: now and then two work on the same block, and the slower one's power and nanites are lost.
- 27 blocks cost little more than one: only the home block ticks, and every 20 ticks lets the others move things in and out (50 rigs: 0.5 to 0.7 ms a tick while all ticked, 0.25 ms now).
  Clients hear of a block once, when it begins (plain ground at most twice a second), and work out the rest. 50 rigs in sight with all their zones cost 6 ms a frame on a software renderer.
- To see it: `-Pshowcase=117`, 118 (its screen), 119 (strip mining, sped up), 120 (all of the zone), 121 (looking at it).

## D42. A field tender plants, tends and harvests — PROOF OF CONCEPT (maintainer, 2027-01-02: automated planting and harvesting as the next step; details proposed)

The Field Tender is a mast of three blocks, a 1x3x1 frame multiblock built from 6 activated riftiron ingots, 2 basic circuits and a diamond hoe, behind the technology
Machining. Growth nanites do the work, so a Growth hive, which eats plants, can be fed from the field it keeps going. Broken, it becomes one item that keeps what it holds.

- **Its field** is centred on the mast, 9x9 plots or 15x15 (a button), at the height of its foot or a block above or below. It is marked as a rig's zone is (D41), in
  the Growth nanites' green, which a button hides for everybody; the placement preview shows it too.
- **The seed slots are a map of the field**, 3 by 3 with north at the top: each plants its ninth. An empty one leaves that part as it is, where whatever
  a player planted is still harvested and replanted. Pipes top up a seed that is there, and never choose one.
- **Three jobs**, a second each, for 200 power and some nanites: a harvest (one seed of the plant's own drops goes back into the ground), planting (dirt and grass are
  tilled as it goes), and tending, which gives a growing plant and the four beside it one of vanilla's random ticks, so light, soil and neighbours still count. Harvests
  and planting come first; tending can be turned off and stops while it has few nanites. A small field gains more from it than a large one.
- **What it knows**: every crop and stem with its fruit, nether wart, cocoa, sweet berries, sugar cane, cactus, bamboo and torchflowers, and other mods' through tags
  (docs/COMPAT.md). Stems go into every other column, so that their fruit has room.
- The field stays wet without water while the tender has nanites and power.
- It posts a block break and a block place event before it changes anything, so that mods that protect land can refuse.
- **How it looks**: an arm of two straight rails slides out to each plot, lets its head down, and folds up when there is nothing to do; nanites work around the plot,
  and a harvest comes back to the mast as a nanite trail.
- Light on the server: it looks at 16 plots a tick and only between two jobs, never loads a chunk, and rests ten seconds after a pass that found nothing. Only the foot
  ticks. Clients get one block event a job and work out the arm by themselves. 20 tenders at
  work cost 0.02 to 0.03 ms a tick, and in sight with all their zones 4.7 ms a frame on a software renderer (about 0.24 ms each, as a mining rig).
- The benchmark (D35) measured some sections at rest: taking the first one away stopped the supplies of all, the client run supplied nothing, and the outer plots were
  too far from the player to tick. Fixed here, so its numbers from before are not comparable with new ones.
- Not built: trees, crops taller than a block that do not grow as a stalk (pitcher plants), and anything done with the food. Food management on the magic side can build on it.
- To see it: `-Pshowcase=122`, 123 (its screen), 124 (a large field), 125 (planting an empty one).
