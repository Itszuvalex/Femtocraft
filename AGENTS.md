# AGENTS.md

Guidance for coding agents (Claude Code, Codex, etc.) and humans working in this repository.

## What this is

Femtocraft is a tech mod by Itszuvalex: crystal power networks, processing machines, frame multiblocks, nanites,
logistics and cybermaterial "rifts" in the world. It is built on the ItszuLib library mod (`../ItszuLib`).

- **Minecraft 26.1.2 / NeoForge 26.1.2.112 / Java 25**, ModDevGradle (`net.neoforged.moddev` 2.0.148), Gradle 9.2.1.
- Written in **Kotlin 2.4.0**, loaded through **Kotlin for Forge 6.3.0** (`thedarkcolour:kotlinforforge-neoforge`,
  `modLoader="kotlinforforge"`). KFF is a required runtime mod: it provides the language loader and the Kotlin stdlib,
  reflect, coroutines and serialization. Do not add a second copy of the stdlib (`kotlin.stdlib.default.dependency=false`).
- Mod id `femtocraft`, package `com.itszuvalex.femtocraft`, GPL-2.0-or-later (from source headers; the repo has no
  LICENSE file).
- Ported on branch `neoforge-26.1` (merged into `main`, the default branch) from GitLab `develop-1.12.2-v3` (Minecraft 1.12.2, Scala). Every v3 area is ported
  (power, industry, nanite, logistics, cyber, worldgen); what was deliberately left out, the bugs fixed on the way and
  the follow-up rendering work are in [docs/PORTING.md](docs/PORTING.md). Decisions: [docs/DECISIONS.md](docs/DECISIONS.md).
  Review findings: [docs/REVIEW.md](docs/REVIEW.md). The 1.7.10-based attempt is kept as `neoforge-26.1-from-2016`.

## Build and run

```bash
tools/dev.sh [-b <branch>] [gradle args]  # clone ItszuLib if missing, switch both repos (without -b: ItszuLib to
                                # this checkout's branch, if it has it, and updated), enter the dev shell if needed, run the client
                                # or the given tasks (Windows: tools\dev.ps1)
./gradlew build                 # compile ItszuLib + Femtocraft, unit tests, jar (build/libs/femtocraft-<version>.jar)
./gradlew test                  # JUnit unit tests only
./gradlew runGameTestServer     # in-game tests; exits non-zero if a required test fails
./gradlew runClient             # dev client
./gradlew runServer             # dev dedicated server (run/eula.txt must say eula=true)
python3 tools/gen_obj.py        # convert art/obj_models into normalized OBJ models + textures (run before gen_assets)
tools/itszulib-ref.sh <ref> runClient  # build/run against an ItszuLib branch, tag or commit (see Dependencies)
tools/bench.sh [client]         # what a large base costs: tick time and traffic, or frame time of the effects (DECISIONS D35)
python3 tools/gen_assets.py     # regenerate models, blockstates, loot tables, tags, lang, recipes, worldgen JSON
./gradlew runClient -Pshowcase  # dev client in run/saves/showcase with every OBJ block on display (dev/DevShowcase.kt);
                                # -Pshowcase=<n> starts at view n
```

`runGameTestServer` runs Femtocraft's tests, ItszuLib's dev tests (its dev content loads in Femtocraft's dev runs) and
one built-in vanilla test, so "All N required tests passed" counts all three. `runServer` does not forward stdin; stop
it with SIGINT (the shutdown hook saves the world) and use game tests for in-world checks.

The build targets a JDK 25 toolchain, and NeoForge's tooling also uses JDK 21. Gradle auto-detects installed JDKs and
downloads missing ones through the foojay resolver (`settings.gradle`). `gradlew` itself needs Java 17+ on `PATH` or
`JAVA_HOME` to start.

## Dependencies

- **ItszuLib** (required, mod id `itszulib`), as a **Gradle composite build** of a sibling checkout (DECISIONS D7).
  `settings.gradle` runs `includeBuild` on `../ItszuLib` and `build.gradle` depends on
  `com.itszuvalex.itszulib:itszulib:${itszulib_version}`, which Gradle substitutes with that project. Clone ItszuLib's
  `main` branch next to this repo, or point elsewhere with `itszulib_dir=/path/to/ItszuLib` in
  `~/.gradle/gradle.properties` (or `-Pitszulib_dir=...`). The build stops with a clear error if the checkout is
  missing. ItszuLib changes are picked up by the next Femtocraft build without publishing. `neoforge.mods.toml` declares
  `itszulib` as a required dependency ordered `AFTER`.

  To build or run against another ItszuLib branch, tag or commit without switching your checkout, use
  `tools/itszulib-ref.sh <ref> [gradle args]` (Windows: `tools\itszulib-ref.ps1`), e.g.
  `tools/itszulib-ref.sh some-branch runClient` or `tools/itszulib-ref.sh v0.2.0 build`. It fetches ItszuLib's remote,
  resolves `<ref>` as a remote branch, then a tag, then any local ref or commit, keeps a detached worktree of your
  ItszuLib checkout under `.itszulib/<ref>` (git-ignored; reused and updated on later runs, left alone if it has local
  changes), and runs Gradle with `-Pitszulib_dir` pointing at it. `--list` shows the worktrees, `--clean` removes them;
  `ITSZULIB_DIR` names the checkout (default `../ItszuLib`), `ITSZULIB_NO_FETCH=1` works offline.
- **Kotlin for Forge** (required, `thedarkcolour:kotlinforforge-neoforge:${kff_version}`), see above.
- **JEI** (optional, `mezz.jei`, version `jei_version`; DECISIONS D14). The plugin compiles against the API jars only;
  dev runs (`runClient`, `runServer`, `runGameTestServer`) include the full mod through `localRuntime`. Pass
  `-Pjei=false` to run without it.

Mod metadata is generated from `src/main/templates/META-INF/neoforge.mods.toml` using the `mod_*`, `kff_version` and
`itszulib_version` properties in `gradle.properties`.

## Machine notes

Machine-specific JDK settings go in the user-level `~/.gradle/gradle.properties` (or `$GRADLE_USER_HOME/gradle.properties`),
never in the project's `gradle.properties`. NixOS can't run the generic-Linux JDKs Gradle downloads; there the dev shell below provides both JDKs, so nothing is needed in that file.

On the maintainer's Windows machine `GRADLE_USER_HOME` is under scoop (`~/scoop/apps/gradle/current/.gradle`), not `~/.gradle`.

On NixOS, or any x86-64 Linux with Nix and no Java, run Gradle inside the repo's dev shell (`flake.nix`): `nix develop`, or direnv, whose committed `.envrc` loads it once you `direnv allow` (it does nothing where Nix is missing). It puts JDK 25 on `PATH`/`JAVA_HOME`, Python 3 for `tools/`, and the native libraries the dev client loads on `LD_LIBRARY_PATH`, and names JDK 25 and 21 in `JDK_25`/`JDK_21`, where Gradle finds them (`org.gradle.java.installations.fromEnv` in `gradle.properties`; unset elsewhere, and then ignored). Without it, `runClient` fails on NixOS with `GLX: Failed to load GLX`, because NixOS keeps the GPU drivers in `/run/opengl-driver/lib` with no GL dispatcher on the loader path. Other platforms ignore the flake.

## Documentation

NeoForge's API changes a lot between versions and many online examples are stale. Prefer these sources, in order:

1. **Decompiled, NeoForge-patched Minecraft sources**: `build/moddev/artifacts/minecraft-patched-<version>-sources.jar`
   (created by any Gradle build). NeoForge classes: `neoforge-<version>-universal.jar` under
   `$GRADLE_USER_HOME/caches/modules-2/files-2.1/net.neoforged/neoforge/`; use `javap` to check signatures.
2. **NeoForge docs**: https://docs.neoforged.net/docs/ (unversioned pages are 26.1): capabilities, transactions, Value
   I/O, block entities, menus, networking, game tests, worldgen and biome modifiers.
3. **Porting primers**: https://docs.neoforged.net/primer/docs/ (per-version change lists).
4. **ModDevGradle docs**: https://docs.neoforged.net/toolchain/docs/plugins/mdg/.
5. **Kotlin for Forge**: https://github.com/thedarkcolour/KotlinForForge (branch `6.x` for 1.21.9–26.2).
6. **v3 sources** (GitLab `develop-1.12.2-v3`, or this branch's history before each area's port commit) for the
   original intent.

Library: `../ItszuLib` (its `AGENTS.md` and `docs/`).

## Source layout

```
src/main/kotlin/com/itszuvalex/femtocraft/
├── Femtocraft.kt          @Mod object: initializes each area's content object, registers FemtoRegistries, clears
│                          the wireless power manager on server stop, client and dev (non-production) init
├── FemtoRegistries.kt     DeferredRegisters (blocks, items, block entities, menus, data components, sounds, entities,
│                          attachments, features, creative tab); blockEntity() (also registers the type's ItszuLib
│                          modules/capabilities) and blockMenu() helpers
├── FemtoSounds.kt         v3's three sounds
├── core/                  FemtoBlockEntity (serverTick/clientTick/onUse/onPlaced), FemtoEntityBlock and
│                          FemtoHorizontalEntityBlock, FemtoMenu (ItszuLib side configuration with the
│                          configurator's modes), FragData, FragExpose,
│                          FragDerivedColor, Loc4 helpers; FemtoNetwork (Femtocraft's payloads, screen requests)
├── power/                 Power API (modules, node interfaces), wireless network + manager (distribution, spanning
│                          tree), wired network on ItszuLib FragNetworkedWire, power fragments, power crystal item
│                          (data component), crystal mount, charging/storage arrays, heat exchanger, conduit, glow stick
├── industry/              Recipes (code tables), single-block machines (ProcessingMachineBlockEntity on ItszuLib sided
│                          storage/auto IO), frames and frame multiblocks (germination chamber, focusing chamber),
│                          configurator, shift device, gritty slurry fluid; the autocrafter and crafting template
│                          (Autocrafter.kt, DECISIONS D31)
├── nanite/                Nanite API (stack, tank, registry, sided configuration, auto IO), extractor/infuser,
│                          player nanites (synced data attachment), nano lash
├── archive/               The Archive (3x3x3 frame multiblock researching the team's focus in Femtocraft's tech tree),
│                          ArchiveRegistry (every claimed Archive and its status), Codex, NaniteHost (the player as host
│                          of tier 0 Archive nanites: first contact, regeneration, drawing)
├── host/                  The host framework (DECISIONS D28): NaniteArchetypes, talents (datapack registry
│                          femtocraft:talent, TalentStats, pure Talents rules), HostStrains (each host's strains,
│                          talent points), HostStats, HostMenu/HostContent
├── hive/                  Nanite hives (DECISIONS D29): the hive (Hive.kt: block, menu), its core (HiveCore), the rules for what
│                          to study (Hives) and for swarming (Swarms; both pure), pushed-out cores (SwarmCluster), what hives eat (HiveFoods), every claimed hive (HiveRegistry), machines linked to hives (HiveLinks) and their optional nanites (NaniteBoost, MachineHives); their data: Aspects, HiveSubjects,
│                          Discoveries (a team's discovered subjects and the aspects they give)
├── arts/                  Nanite arts (DECISIONS D30): microstructures and their tanks, dissolution and the plate, vessels and
│                          catalyst stands, touch conversions, the integration table (Integrations: pure rules), weaves, items
├── computation/           Computation (DECISIONS D19): ComputationConduit network (ItszuLib distribution), leaves
│                          (FragComputationLeaf), mainframe + processors + heat, Archive Interface (FLOPS to research)
├── logistics/             Item/fluid/nanite repositories, logistics conduit network + item/fluid/nanite chips, nano pack;
│                          distributed task/worker manager, job interfaces and ProviderManager (Jobs.kt); frame-built
│                          storage multiblocks (Vaults.kt: item vault, fluid reservoir, nanite vault; DECISIONS D23)
├── cyber/                 Cybermaterial blocks/items, the replacement table (Cybermaterials), dumb dust
├── worldgen/              Crystal cluster block/block entity, rift feature
├── compat/jei/            JEI plugin: a category per machine recipe table, furnaces as smelting catalysts (D14)
├── client/                FemtoScreen (functional screens on ItszuLib's ComponentScreen in Femtocraft's theme,
│                          `femtocraft:femtocraft` from assets/femtocraft/itszulib/themes: power gauges, the 3D
│                          side configuration panel behind the "IO" tab) and each area's screens; fluid model and
│                          entity renderer registration; FemtoKeys (key bindings), HostScreen. Client only.
└── dev/                   Game tests (one object per area), registered only outside production
src/test/kotlin/...        JUnit 5 tests (distribution algorithm, spanning tree, distributed task manager)
src/main/resources/        assets (v3 textures under 26.1 paths, generated models/lang) and data (generated), plus
                           data/femtocraft/structure/test_area.nbt (empty 9x5x9 game test structure)
tools/gen_assets.py        Generates models, blockstates, item model definitions, loot tables, tags, lang, recipes,
                           worldgen JSON, technologies and placeholder textures from tables; validates texture references
tools/technologies.json    The tech tree's placeholder technologies (from the 1.7.10 alpha), read by gen_assets.py
tools/ai_art.py            Lists, marks and unmarks AI-generated textures (docs/AI-ART.md)
tools/dev.sh/.ps1          One-command setup and run: ItszuLib checkout, matching branches, dev shell, Gradle
tools/itszulib-ref.sh/.ps1 Builds or runs Femtocraft against an ItszuLib branch, tag or commit (worktrees in .itszulib/)
tools/gen_obj.py           Converts art/obj_models into models/block/obj/*.obj (blocks, origin at the block's lowest
                           corner; shared femtocraft.mtl) and textures/block/obj/*.png
art/                       Source art and OBJ models (not packaged; art/obj_models feeds gen_obj.py)
```

Each area has a `*Content` object (registrations, `init()` called from `Femtocraft`) and, where it has menus, a
`*Menus.kt` and `client/*Screens.kt`.

## Architecture

Femtocraft block entities are ItszuLib `BlockEntityCore`s composed of fragments; read `../ItszuLib/AGENTS.md` first.
v3's ItszuLib "modules" map one-to-one onto fragments, and its capabilities onto ItszuLib `IModule`s.

- **Power** (internal, no Forge Energy; DECISIONS D10). Wireless: `FragWirelessPowerNode` (crystal mounts) join
  `WirelessPowerNetwork`s by range through `WirelessPowerManager`; leaf fragments (arrays, heat exchanger, machines)
  attach to the nearest node. Each tick a network distributes power over its minimal spanning tree (ItszuLib's
  `DistributionAlgorithm`, ItszuLib DECISIONS D15). Wired: `WiredPowerNetwork` is an ItszuLib
  `DistributingTileNetwork` and `WiredPowerConduit` an ItszuLib `FragNetworkedWire` and `IDistributionNode`, whose
  participants are the `FragWiredPowerLeafNode` machines on its faces (keyed by block or multiblock, so each counts
  once). Conduits give off power particles in their tier's colour (the 1.7.10 alpha's Micro/Nano/Femto colours).
  The alpha's cryo-endothermal generator (`power/Cryo.kt`, DECISIONS D21): coils stacked under a charging base draw
  power from ice and snow beside them and freeze water, lava and air nearby for bursts (`CryogenRegistry` handlers).
  The alpha's atmospheric charging pole (`power/Atmospheric.kt`, D22): coils and a capacitor stacked on a base, more
  in rain and storms, and harmless (visual-only) lightning strikes on the capacitor during thunderstorms for bursts. Two poles topped with arcing horns
  (`power/Arcing.kt`; placing one needs the technology `Arcing.TECHNOLOGY`) have arcs between them now and then, a surge for both. Batteries are ItszuLib `IBattery`s; power crystals keep their battery in the
  `femtocraft:power_crystal` component. Wired storage is the Micro Cube and the 3x3x3 Nano Cube (`power/PowerCubes.kt`,
  DECISIONS D33): `STORAGE` leaves on every face. `power/PowerGates.kt` joins wired and wireless power one way each (Power
  Pedestal: wired to wireless; Power Sink: the reverse): full wireless nodes at `priority` -1, so machines and generators go first. `power/OrbitalEqualizer.kt` evens out both, kept at half charge: wireless
  `STORAGE`, and on the wires a consumer below half and a producer above it. A multiblock with one colour exposes `FragHomeColor`, and one whose
  picture spans its blocks has `FrameMultiblock.CELL` in its block state.
- **Machines**: `ProcessingMachineBlockEntity` holds an `ItemStorageArray` behind ItszuLib sided configuration, item
  auto IO, a battery and a `Task`; subclasses supply the recipe and the start cost (power, crystal power, nanites).
  Recipes are Kotlin tables (DECISIONS D12); ore dictionary lookups are `c:ores/*`/`c:dusts/*` tags.
- **Infusion and crystallizing** (DECISIONS D37): the Nanite Infuser takes trained nanites and microstructures (`NaniteInfusionRecipes`), the
  Crystallizer (`industry/Crystallizer.kt`, `OreCrystals`) turns an ore into three crystals with water and Industry nanites, which the demolisher
  grinds. Machines reach vessels and drawers through `arts/NearbyStores` (at the start or end of a job, never every tick) and name what they
  lack in `waitingFor()`. Lock a block behind a technology with `core/ResearchBlockItem`.
- **Machine cores** (DECISIONS D39): the best machines hold an `arts/MachineCores` core in a slot of their own and do nothing without one
  (`CrystallizerBlockEntity.CORE`); the lattice pit makes it on `Grids.MACHINE_CORE`. What a run makes is the item with its grid's id (`Grid.item`), and
  each node that woke is a `Weave` on it, read with `MachineCores.power`, `speed` and `isFertile`.
- **Mining rig** (DECISIONS D41, `industry/MiningRig.kt`): takes `c:ores` below it and puts their rock back (`Mining`; tag `femtocraft:mining_rig_spares` keeps ores
  from it), looking at 64 blocks a tick and resting after a pass that found nothing. Strip mining (every block, leaves a pit) is a switch on the rig that only works where
  the server config allows it (`core/FemtoServerConfig`, `stripMining`, off by default; put other owner settings there). Its head (`MiningHeads`, a weave per node) comes from the pit (`Grids.MINING_HEAD`).
  Rigs reach past a test area, so their tests step them by hand and clear up within one tick.
  It is a 3x3x3 frame multiblock: `MiningRigState` does the work, and only the home block has a ticker (`MiningRigBlock.getTicker`), which ticks the others every 20 ticks; do the same for
  other machines of many blocks. `client/RigRenderer` draws it; `client/ZoneMarkers` with `core/Zones` marks any machine's zone with glow sticks and beams. `FrameMultiblock.technology` locks a multiblock.
- **Field tender** (DECISIONS D42, `industry/FieldTender.kt`): plants, tends and harvests a 9x9 or 15x15 field. `Farming` holds the rules for plants (what is ripe, what stays, where a seed
  goes; tags `femtocraft:tender_*`, docs/COMPAT.md); `FieldTenderState.tick` looks at a few plots a tick and does one `FieldJob` at a time. A mast: `FrameMultiblock.STOREY` in its block state says which
  block of it this is. It tells clients of a job with a block event (`show`), and `TenderArm` with `client/FieldTenderRenderer` works out the rest. Its tests step it by hand, as a rig's.
- **Frames**: the frame item places frame blocks; when the frame's inventory holds a multiblock's materials it
  builds the multiblock (`FrameMultiblocks`). Each `FrameMultiblock` registers two ItszuLib multiblock shapes (ItszuLib
  DECISIONS D11): `frame_<id>` for the frames and `<id>` for the machine, both 2-3 block boxes anchored at the lowest
  corner, formed explicitly (`autoForm = false`: `FrameItem.place`, `FrameMultiblock.formAt`, which disbands the frames
  first) and `DESTROY_ALL` on break. Shared state (`FrameState`, `GerminationState`, `FocusingState`) is an
  `IMultiblockState` on the home block (the anchor), reached from every block through `FragMultiblockPart.sharedState()`;
  its `onBreak` drops the contents at the anchor. `FragMultiblockTickable` runs each structure once per tick; the home
  block is the chamber's wireless power consumer. `MultiblockPlacement` decides where a multiblock goes and which way it
  faces, for the items and the preview (`client/Previews`, `client/MultiblockGhost`) alike; `client/MultiblockPicture` draws one small in a screen (the frame's selection); a multiblock whose block has
  `HorizontalFacing.FACING` can be turned while it is placed and must have a square footprint.
- **Nanites**: one API (DECISIONS D5): `NaniteStack(archetype, amount)` in `NaniteTank`s, plain shells that
  carry no strain, version or talents (D28, D29; older saves load merged by archetype), exposed by
  `FragNaniteTank` and moved by `FragNaniteAutoIO`; the player's tank is a synced data attachment (`PlayerNanites`).
- **Archive and research** (DECISIONS D15): Femtocraft's tech tree is ItszuLib technologies in tree
  `femtocraft:archive` (`data/femtocraft/itszulib/technology`, generated from `tools/technologies.json`), researched per
  team (ItszuLib DECISIONS D13). Touching a crystal cluster bare-handed, or using an Archive they have access to
  (`ArchiveBlockEntity.canAccess`), makes the player a nanite host
  (`NaniteHost.contact`: a synced, death-surviving attachment plus 10 Archive nanites); a fed host regrows Archive
  nanites to 10, costing hunger. The Archive (`ArchiveContent.MULTIBLOCK`, a frame multiblock) belongs to the first
  player to use it and researches its team's focus (DECISIONS D17: the first available technology of the tree in the
  team's ItszuLib research queue): once a second it draws an Archive nanite from that team's nearest host within 8
  blocks for 10 points and spends up to 5 points (`ArchiveState.step`). Its screen and the Codex edit the team's queue
  (`ArchiveResearch`: click queues with prerequisites, right-click removes; the row of queued icons drops one or all) and hand in the items a focus needs
  ("Offer items", `ArchiveResearch.deliver`; DECISIONS D20); claimed Archives and their last status are
  kept in `ArchiveRegistry` (a crash-safe store) for the Codex's list. Machines fed by a host take nanites
  with `NaniteHost.drawTo(player, amount, level, target)`, which shows them flowing to the target
  (`FemtoParticles.naniteFlow`: a `NaniteTrail`, whose motes appear in place one after another; never give nanites a velocity
  to make them travel, the maintainer finds that looks wrong). The Archive Codex item (`CodexItem`, `CodexItem.open`) opens the tree, queue and the team's Archives anywhere. Hosts see
  their status at the top left (`client/HostOverlay`; other systems add lines with `HostOverlay.addLine`). Gate content
  with `TechTree.isResearched(player, id)`.
- **Host strains and talents** (DECISIONS D28): every host has the same archetypes (`NaniteArchetypes`: Archive, then
  Industry, Energy, Growth, Utility, Fauna, Military), each with a talent tree (`femtocraft:talent` datapack entries,
  `data/femtocraft/femtocraft/talent/<archetype>/<id>.json`, generated from `TALENTS` and `HIVE_TALENTS` in `tools/gen_assets.py`). Hosts unlock
  only the Archive tree (`HostStrains.isHostTree`); the other trees are for hive cores (below). What a host unlocks is
  their strain (`HostStrains`, a synced attachment kept on death); talent points are one per technology the team has researched, minus what is spent, and a reset gives a tree's points back. Talents add to
  `TalentStats`: `HOST` stats shape the host's body (`HostStats`: stocked Archive nanites, breeding speed and hunger,
  reach for machines, tank capacity; `NaniteHost` and `PlayerNanites` read them), `LINK` stats shape what a
  machine makes of its nanites: the host is a walking hive, so a machine they feed (`NaniteHost.drawTo`) reads
  `HostStrains.linkStat(player, stat, archetype)` (the Archive: research per nanite). Nanites carry no talents; other
  machines read them through links to hives (below). Add a stat with `TalentStats.register`; add talents in data.
  The host screen (`HostScreen`, key N, `FemtoKeys.HOST`) shows the trees, the nanites carried and the body's stats.
- **Hive data** (DECISIONS D29, docs/PLAN-HIVES-ARTS.md): two synced
  datapack registries on ItszuLib's `DataRegistry`, `femtocraft:aspect` (`Aspects`) and `femtocraft:hive_subject`
  (`HiveSubjects`: what blocks, entities or items it matches, which archetypes study it, which it founds, its aspects, a talent
  it `teaches`), generated from `ASPECTS` and `HIVE_SUBJECTS` in `tools/gen_assets.py`. A team's discoveries are ItszuLib team
  knowledge in category `femtocraft:subject`; its aspects are always derived from them (`Discoveries.aspects`), never
  stored. A core can gain a talent when the team's aspects cover all its talents together (`Talents.affordable`; aspects
  are not spent), one per `exclusive_group`; `taught` talents come only from rare subjects (`Talents.learn`). `HIVE`
  stats describe the hive. Try it with `/itszulib knowledge learn <player> femtocraft:subject femtocraft:growth/wheat` and the
  host screen's Growth tab. Yellow node frames are only for what a click chooses (`TalentTrees.key`). `HiveSubjects.problems` also reports talents no set of subjects could afford.
- **Other mods' content in hives** ([docs/COMPAT.md](docs/COMPAT.md)): data only, through the `femtocraft:hive_study/<archetype>` block and
  entity type tags, `c:` tags, or entries in another namespace. Prefer shared tags to lists of ids in the tables, and keep
  COMPAT.md true when the formats change.
- **Hives** (DECISIONS D29): a `HiveBlockEntity` holds a hive core (`HiveCore`, data component `femtocraft:hive_core`; a hive
  core shell put in a hive becomes one) and belongs to the first player to use it. Every 5 ticks (`step`) it sweeps its
  surroundings (`AreaSweep`), studies the subject `Hives.interest` ranks best, and breeds its archetype's nanites from
  what they eat (`HiveFoods`, datapack registry `femtocraft:hive_food`, from `HIVE_FOODS` in gen_assets; Energy: wireless
  power). Archive nanites, drawn from a team host nearby, only fill the shell and pay for the founding study; later studies
  use bred nanites. `Hives.studied` is what a study makes of the core: an
  Archive core is founded, a rare subject teaches its talent. Archetypes are locked behind a technology
  (`NaniteArchetype.unlockedBy`, `tools/technologies.json`). `HiveTank` only gives bred nanites.
  Players restrict a hive through its menu (`skip`, `toggleKind`, `toggleStudies`, `toggleFeeds`; `HiveBlocks` feeds
  `Hives.interest`). Clients
  draw the study from the synced `view`. Read a core's stats with `core.stat(stat, talents)`, and other hives through
  `HiveRegistry.forTeam`.
- **Swarming** (DECISIONS D29): when `Swarms.choices` has a talent for the core, the hive sets `swarm` (when it will happen),
  and at that time a copy of the core gains one (`Swarms.weights`, `pick`, `copy`), `Swarms.takeover` decides which stays,
  and the other hangs in a `SwarmClusterBlock` nearby (`loose`; no next swarm until it is gone). `HiveCore.expiresAt` is a
  game time: compare it, never count ticks; a hive clears it (`settle`). `hastenSwarm` makes a restless hive swarm at once
  (tests, showcase); in play, `/tick sprint 10m` skips the wait. Eating a core (`HiveCoreItem`, warning in
  `client/CoreEatingOverlay`) may only give back what went into that very core (`eatenNanites`, `eatenExperience`), so that
  free swarm copies are no farm. `HiveBlockEntity.choose` sets what the coming swarm brings (technology `Swarms.GUIDED`); the
  hive screen pulses what it could bring (`NodeLook.glow`, `TalentTrees.SWARM`).
- **Hive links** (DECISIONS D29): `HiveLinks` (store `hive_links.dat`, pure rules in `LinkBook`) holds at most one hive per machine
  and archetype. A hive supports `LINK_CAPACITY` machines within `LINK_RANGE`, those that linked first; it is read from
  `HiveRegistry`, so links work while its chunk is unloaded and follow its core at once. A machine carries `FragHiveLinks` (owner, looks
  for the nearest hive once it holds nanites, `stat(stat, archetype)` for `LINK` stats) and, where nanites are optional, a
  `NaniteBoost` (a tank of one archetype; `start` pays for a job and gives its speed). To add a machine, implement `HiveMachine`
  and set its menu's `hives` to a `MachineHives`: the "Hive" tab (`client/HiveTab`) follows. Nano Furnace and Demolisher use Industry
  nanites, the Germination Chamber Growth ones.
- **Nanite arts** (DECISIONS D30, docs/COMPAT.md): four synced datapack registries, generated from `MICROSTRUCTURES`, `DISSOLUTIONS`,
  `CONVERSIONS` and `INTEGRATIONS` in gen_assets. `Conversions` turns blocks and held items into others by a host's
  sneaking touch. The plate dissolves what `Dissolutions` matches and the team has discovered (`Dissolution.isKnown`), never what
  `Dissolutions.isSpared`; keep that check for anything that takes creatures. `client/Dismantling` draws what is on it from the job's progress alone (D38). `IntegrationTableBlockEntity.look` finds stands,
  vessels and the risk (`Integrations.instability`), `step` runs a tick and `roll` is its luck (set it in tests). Plates and tables reach microstructures through `MicrostructureStore`: a vessel, a cartridge, or a drawer port with every drawer of its wall (`DrawerWalls`). Hands and conduits reach them, and machines' own tanks, through `MicrostructureAccess` (DECISIONS D40): expose a `MicrostructureTank` with `FragMicrostructureTank`, `givesOnly` if nothing may be put in. Catalysts go
  at the end or on a slip. Lasting abilities on items are `Weave`s (`Weaves.register`, component `femtocraft:weaves`), ticked
  on the player. `Lattices` is the first draft of the integration table's replacement: a host opens a pickaxe on an integration bench
  (`IntegrationBenchBlockEntity`, a 3x3x1 frame multiblock), adds nodes and closes it, in `LatticeScreen` or by looking and clicking in the world (`client/WorldLattice` draws and picks, `BenchHands` checks and acts on the server; setting `FemtoClientConfig`). A picked node is an `Infusion`: the bench draws its microstructures and nanites one by one from ports nearby (`Supply`, every `Lattice.INFUSE_TICKS`) and locks it in once all are there. From then on the item is held open (`Holding`): nanites every `Lattice.HOLD_TICKS` (`Supply.hold`), else heat, and in the end it closes itself. `Lattice` holds the pure rules (strain, holds, room, infusing, haste); the item keeps a `LatticeState`
  (component `femtocraft:lattice`, nodes in the order they went in). Nanites come from `NaniteSources` (hosts of the team, then hives). Try it: `/itszulib research unlock <player>
  femtocraft:nanite_arts`, or `-Pshowcase=80` (the bench with an open pickaxe is view 84, its screen 85, a wall of drawers 86, the inside of a pickaxe in the world 87).
  The lattice pit (`LatticePit.kt`, a 5x5x1 frame multiblock, views 88 to 90) is the draft that is to replace that tree: what goes into a tool (`Grids.of`, tag `femtocraft:takes_cutting_edge`; a `Weave` for each node, put in with `Weaves.added`) is laid out on a `Grid`
  (pure rules, any size drawn to fit the floor) with empty `PieceItem`s from the hand, which a run then fills from ports nearby, beat by beat (`Grid.beat`), while pieces with a reason to (`Grid.canMisbehave`) go wrong and players press them
  down or back in (`Grid.press`); nothing is placed or removed during a run. The core's pressure is set by scrolling (`Grid.push`, also during a run), and nodes wake between two pressures. What is set past what
  the pit holds (`Grid.strain`, `LatticePitBlockEntity.holds`) makes any piece go wrong, and a failure then costs materials, a locked-in effect or in the end the item (`Grid.beat`, `RunEvent.Lost`, `Shattered`); use on the core stops with what is locked in.
  Before the item goes, and before a run is done, there is a `Chance`: pieces and nodes that rose can be pressed down for two seconds while all else stands still.
  Over the pit stands a `Gantry` (`LatticeGantry.kt`: one item, 33 blocks by `GantryBlock.PART`, the same list in gen_assets' `GANTRY`), which carries heads, pumps and powered pressure clamps (`Gantry.mount`). A run needs a head (`PitHead.find`: every head and the pumps over it, looked up on both sides in the same order); each works on its own step (`Run.heads`, `Run.assign`, `Run.next`). `PitHands` acts on the server; `client/WorldPit` draws, picks and animates by piece id (texts: `PitOverlay` or in the world, setting `pitTexts`). Inside `buildList`, `size` is the list's.
- **Machine lights** (DECISIONS D32): machines with a crystal colour use `crystalColorEffect { ... }`
  (`fragList.addColorEffect`), ItszuLib's colour effect with "From crystal" as its source, so their screens get the
  "Col" colour tab (solid, pulse, fade, cycle length, picker). Test "no colour" with `FragDerivedColor.isNone`. Their
  colour layer is drawn every frame by `FemtoRenderers.MachineLightsRenderer` (part models `machine_lights_<facing>`),
  not baked: add a new lit machine to `litMachines()` and gen_assets' `LIT_MACHINES`.
- **Networking and keys**: declare payloads with `FemtoNetwork.toServer`/`toClient` during mod construction; let
  clients open a screen with `FemtoNetwork.screen(id) { player -> ... }` and bind a key to it with
  `FemtoKeys.screenKey(name, key, id)` (or any action with `FemtoKeys.key`). Menus use ItszuLib's menu syncs and actions.
- **Autocrafter** (DECISIONS D31): crafts the vanilla crafting recipe on the crafting template in its template slot
  (`femtocraft:crafting_pattern`, a `CraftingPattern`), taking 100 FLOPS and 40 power a craft (a computation consumer
  only while a craft could go). Holder slots (0-8) take whatever the recipe still matches with and hold N x M (M =
  `Autocrafter.BUFFERED_CRAFTS`); outputs are 9-17, the template 18. Without an encoded template the grid is a recipe
  editor: menu clicks set ghosts, and Set recipe (`setRecipe`) encodes a blank template from real items first, then ghosts.
- **Computation** (DECISIONS D19): computation conduits (`ComputationConduit`, on `core/LeafConduit` like the power
  conduit) form an ItszuLib `DistributingTileNetwork` over `ComputationModules.LEAF` leaves: mainframes are producers
  (`MainframeComputer`: processors' FLOPS at the mainframe's speed, power spent per FLOP taken, most efficient first),
  jobs are consumers (`ArchiveJob` behind the Archive Interface: 200 FLOPS per research point; logistics conduits'
  active chips). Mainframes heat up and slow down from 60 °C (`MainframeHeat`); cold blocks beside them cool them.
  Each conduit's circuit layer blends the colours of the blocks it attaches to, spreading along unattached conduits
  (`ConduitBlend`, client side).
- **Logistics**: conduits form a `LogisticsNetwork` (ItszuLib `TileNetwork`). Chips in a conduit face keep their state
  in a `femtocraft:<kind>_connection` component (`ChipData`: shared `ConnectionSettings` plus a buffer) and run one
  operation per 5000 flops; a `ChipKind` (`ItemChipKind`, `FluidChipKind`, `NaniteChipKind`, `MicrostructureChipKind`) says what moves and how
  much (1 item, 250 mB, 5 nanites, 4 microstructures), and the network routes each kind separately by channel. A chip's countdown lives in the
  conduit's `ChipSlots` while it is inserted and is written back to the chip whenever the slot is read from outside
  (`get`); the conduit itself uses `chip(index)`, which does not write. Add a kind by
  subclassing `ChipKind` and listing it in `Chips.KINDS`. Chips carry an ItszuLib `ResourceFilter` (`ChipData.filter`, nine entries, allow
  or deny; edited with ItszuLib's `FilterRow` in the conduit screen's chips tab, DECISIONS D24, D25); the conduit shows
  its chips as cubes on its arms, faced with the chip (`chip_node_<kind>` textures from `gen_assets.py`) (`ChipNodes`: a base-6 digit per slot, so a sixth kind needs more room, synced as `chipLayout`), and using one opens that chip's
  `ChipMenu` (D27);
  item chips pull through a block's `LogisticsModules.ITEM_INDEX` (an ItszuLib `ItemStorageIndex`, e.g. the item
  vault's) when it has one. `DistributedManager` matches
  idle `IWorker`s with open `ITask`s in range (providers add themselves when loaded and remove themselves when unloaded
  or broken); it has no block using it yet (DECISIONS D4). Indexed storage is ItszuLib's (`IndexedItemStorage`,
  `ItemStorageIndex`: writes through the wrapper keep it current); `IItemLogisticsNetwork` hands out an
  `ItemStorageIndex` per key.
- **Storage multiblocks** (DECISIONS D23): 3x3x3 frame multiblocks in `logistics/Vaults.kt`, each block exposing the
  shared storage on its outer faces (`MultiblockSided*StorageConfiguration`, and
  `MultiblockSidedNaniteStorageConfiguration` for nanites) with auto IO. The item vault's 243 slots are an ItszuLib
  `IndexedItemStorage` with an `ItemStorageIndex`; its menu is an ItszuLib storage terminal (`enableStorageTerminal`,
  `StorageTerminalView`: search by name, `@mod`, `#tooltip`, `$tag`, `*id`, `-` to exclude; sort; pages). The fluid
  reservoir's tanks are `ReservoirTanks` (cells that link into tanks, each lockable to a fluid; menu actions
  `ACTION_LOCK`/`ACTION_LINK`), and its windows show them: the home block syncs them (`clientTanks`) and `FemtoRenderers.ReservoirRenderer`
  draws an inner shell and four fluid columns (`FemtoRenderers.Boxes` draws tiled boxes).
- **Cyber/worldgen**: `Cybermaterials.replacement(state)` drives both dumb dust and the rift feature, which converts a
  cylinder of terrain (radius capped to the feature region, DECISIONS D13) and drops crystal clusters on it.
- **Menus**: ItszuLib `MenuCore`s with vanilla slots (DECISIONS D6); non-slot values use `MenuSync`s; buttons send
  ItszuLib `MenuActionPayload` actions that only reach the sender's open menu (D11).
- **OBJ models** (crystal mount, conduits, frame, germination chamber, crystal cluster): `tools/gen_obj.py` normalizes
  v3's OBJs so no model or renderer needs scaling; model JSONs use `neoforge:obj` with `flip_v` and `visibility`;
  tinted materials take tint index 0 from `client/FemtoTints.kt`; moving parts are single-group part models (`models/block/part`, `client/ObjParts.kt`) drawn by `client/FemtoRenderers.kt`. Conduit arms are block state (`core/ConduitArms.kt`,
  synced from the block entity's server tick). Check models in a client: `runClient -Pshowcase` (PORTING, Follow-up
  rendering work).
- **Content data** (models, loot, tags, recipes, worldgen, lang) is generated: edit the tables in `tools/gen_assets.py`,
  run it, commit the outputs. Hand-written JSON under those paths is overwritten.
- **AI-made design** (content, numbers and names an AI chose: talents, aspects, costs, most hive numbers) is all placeholder
  for the maintainer to replace. Put a comment `AI-DESIGN: <mark>` on it and list the mark in
  [docs/AI-DESIGN.md](docs/AI-DESIGN.md) (`AiDesignTest` compares them); what the maintainer chose gets no mark.
- **Blocks stay blocky** (maintainer, DECISIONS D34): build block models and renderers from boxes at right angles to the axes; a 45 degree
  side is fine if used sparingly, other slants, spheres and rings are not. D34 has the looks picked for v3's rounder blocks.
- **AI-generated art** is all to be replaced before full release, so it must be marked: list every texture, model or
  sound an AI makes in [docs/AI-ART.md](docs/AI-ART.md), and mark PNGs with `tools/ai_art.py --mark` (`gen_assets.py`
  marks what it draws; `derived=True` is only for textures made mechanically from original art). `AiArtTest` compares the
  list with the marks.

- **Performance** (maintainer, DECISIONS D35): light on the server tick, the network, login and the client's frames. Run
  `tools/bench.sh` (`dev/DevBenchmark.kt`) before and after anything that ticks, syncs or draws, and give a new machine or effect
  a place in its sections or scenes. Work out what a tick needs once and keep it until what it came from changes; sync changes, not
  state; draw moving parts with `FemtoRenderers.draw`, which keeps them in one draw call.

## Kotlin conventions

- `@Mod` classes are Kotlin `object`s; use `thedarkcolour.kotlinforforge.neoforge.forge.MOD_BUS` for the mod event bus
  and `NeoForge.EVENT_BUS` for game events.
- Registries: `DeferredRegister`s in `FemtoRegistries`; each area's content object registers into them and is
  initialized from `Femtocraft`'s `init` before `FemtoRegistries.register`.
- Use `@JvmField`/`@JvmStatic` on things Java code or reflection needs to see as plain fields/statics.
- Nullability: Kotlin types carry it; prefer non-null returns and `?` only where NeoForge expects a nullable. When
  overriding a Java method whose parameter vanilla passes as null at runtime, keep the Kotlin parameter nullable.

## Game tests

`dev/DevGameTests.kt` registers every test on `femtocraft:test_area` (empty 9x5x9). Tests are grouped by area:
`PowerGameTests`, `PowerCubeGameTests`, `PowerGateGameTests`, `OrbitalEqualizerGameTests`, `IndustryGameTests`, `FarmingGameTests` (the field tender), `NaniteGameTests`, `LogisticsGameTests`, `CyberGameTests`, `ArchiveGameTests`,
`ComputationGameTests`, `AutocrafterGameTests` (autocrafter and conduit colour), `VaultGameTests`, `HiveGameTests` (hive data, discoveries, the hive stepped by hand), `HiveLinkGameTests` (machines linked to hives), `ArtsGameTests` (nanite arts, stepped by hand), `IntegrityGameTests` (ItszuLib's checks over everything registered: assets, save/load/sync, break behaviour, ticking, menus, capabilities; technologies and machine recipe tables are sound), `ReachabilityGameTests` (which items can be obtained; baseline in REVIEW O13), `InfrastructureGameTests` (frame requirement slots, chip data codecs). Add one with
`DevGameTests.test("name", maxTicks, ::body)` from the group's `register()`; use `succeedWhen` for anything that needs
ticks. Level-wide APIs need `helper.absolutePos(...)`. `GameTestHelper#assertValueEqual(value, expected, name)` takes
the actual value first. `makeMockServerPlayerInLevel` gives a creative-mode player at (0, 0, 0): set the game mode
and `snapTo` the test area when that matters.

## Testing conventions

- Unit tests: `src/test/kotlin`, JUnit 5, names like `Method_ExpectedBehavior`. ModDevGradle puts Minecraft classes on
  the test classpath, but anything needing registries or a level belongs in a game test.
- Add a game test for anything that crosses into vanilla/NeoForge (registries, block entities, capabilities,
  serialization with real items, networking, data files). A bug fix gets a test that fails on the old behaviour.
- Verify with `./gradlew build` **and** `./gradlew runGameTestServer`.
- Client screens and models can only be checked in `./gradlew runClient`; resource loading errors show up in its log.
  Worldgen can be checked with `runServer` on a fresh `run/world` (raise the rarity in
  `data/femtocraft/worldgen/placed_feature/rift.json` temporarily, then regenerate it with `gen_assets.py`).
